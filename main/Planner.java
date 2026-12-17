package local.anvilplanner;

import java.util.*;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.AnvilMenu;
import net.minecraft.world.item.*;
import net.minecraft.world.item.enchantment.*;

/** Pure subset search after reading the real enchantments. Replay the winner with the game. */
public final class Planner {
    public static final int INPUTS = 8;
    static String levels(int n) { return n + (n == 1 ? " level" : " levels"); }
    private static final int TYPES = 16, MAX_PAIRS = 120_000, MAX_FRONT = 64;
    public record Quote(ItemStack output, int total, List<String> steps, int direct, String error) {
        public boolean valid() { return error == null; }
    }
    private record Node(int mask, long levels, int prior, int total, int cost, Node left, Node right) {}
    private static final class Refused extends RuntimeException {
        Refused(String reason) { super(reason, null, false, false); }
    }
    private final List<Holder<Enchantment>> keys = new ArrayList<>();
    private final int[] price = new int[TYPES], max = new int[TYPES];
    private int pairs, gearMask = 1;
    private int[] damage;
    private static void require(boolean ok, String why) {
        if (!ok) throw new Refused(why);
    }
    public static Quote plan(ServerPlayer player, List<ItemStack> inputs) {
        try {
            return new Planner().solve(player, inputs);
        } catch (Refused bad) {
            return new Quote(ItemStack.EMPTY, 0, List.of(), -1, bad.getMessage());
        }
    }
    private static int prior(ItemStack s) { return s.getOrDefault(DataComponents.REPAIR_COST, 0); }
    private static int level(long packed, int i) { return (int)(packed >>> (4*i)) & 15; }
    private long pack(ItemStack s) {
        var ench = EnchantmentHelper.getEnchantmentsForCrafting(s);
        long result = 0;
        for (int i = 0; i < keys.size(); i++) result |= (long)ench.getLevel(keys.get(i)) << (4*i);
        return result;
    }
    private Quote solve(ServerPlayer player, List<ItemStack> inputs) {
        require(inputs.size() >= 2 && inputs.size() <= INPUTS + 1, "Choose 1–8 books or matching items.");
        var item = inputs.getFirst();
        require(!item.is(Items.ENCHANTED_BOOK) && EnchantmentHelper.canStoreEnchantments(item), "Choose gear as the target.");
        for (int i = 0; i < inputs.size(); i++) {
            ItemStack stack = inputs.get(i);
            require(stack.getCount() == 1 && prior(stack) >= 0, "Use single items with valid history.");
            require(prior(stack) < 39, "Too Expensive: prior work.");
            var ench = EnchantmentHelper.getEnchantmentsForCrafting(stack);
            if (i > 0) {
                if (stack.is(Items.ENCHANTED_BOOK)) require(ench.size() > 0, "Choose enchanted books.");
                else {
                    require(stack.is(item.getItem()) && item.isDamageableItem() && stack.isDamageableItem()
                            && stack.getMaxDamage() == item.getMaxDamage(), "Choose matching damageable gear.");
                    gearMask |= 1 << i;
                }
                require(!item.isValidRepairItem(stack), "Custom repair material not supported.");
            }
            require(ench.size() <= TYPES, "Too many enchantments.");
            for (var key : ench.keySet()) {
                var e = key.value();
                require(e.getMaxLevel() <= 15 && ench.getLevel(key) >= 1 && ench.getLevel(key) <= e.getMaxLevel(), "Unsupported enchantment level.");
                if (i > 0) require(e.canEnchant(item), "Input " + i + ": " + e.description().getString() + " does not fit this item.");
                if (!keys.contains(key)) {
                    require(keys.size() < TYPES, "Too many enchantments.");
                    for (var previous : keys) require(Enchantment.areCompatible(key, previous), e.description().getString() + " conflicts with " + previous.value().description().getString() + ".");
                    price[keys.size()] = e.getAnvilCost();
                    max[keys.size()] = e.getMaxLevel();
                    keys.add(key);
                }
            }
        }
        int full = (1 << inputs.size()) - 1;
        // Each gear merge adds both remaining durabilities and a 12% bonus,
        // capped at full. With equal maxima, damage depends only on the subset.
        damage = new int[full+1];
        for (int mask = 1; mask <= full; mask++) {
            int gear = mask & gearMask;
            if (gear == 0) continue;
            int rest = gear & (gear-1);
            var first = inputs.get(Integer.numberOfTrailingZeros(gear));
            int limit = first.getMaxDamage();
            damage[mask] = rest == 0 ? first.getDamageValue() : Math.max(0,
                    first.getDamageValue() - (limit - damage[rest]) - limit*12/100);
        }
        var dp = new ArrayList<List<Node>>(full+1);
        for (int i = 0; i <= full; i++) dp.add(new ArrayList<>());
        long[] leaves = new long[inputs.size()];
        for (int i = 0; i < inputs.size(); i++) {
            var s = inputs.get(i);
            leaves[i] = pack(s);
            dp.get(1<<i).add(new Node(1<<i, leaves[i], prior(s), 0, 0, null, null));
        }
        long goal = potential(leaves, -1);
        for (int i = 1; i < inputs.size(); i++) require(potential(leaves, i) != goal
                || damage[full ^ (1<<i)] > damage[full], "Input " + i + " is redundant. Remove it.");
        // Enumerate every ordered bipartition; bit zero (gear) must never be on the right.
        for (int mask = 3; mask <= full; mask++) {
            if (Integer.bitCount(mask) == 1) continue;
            for (int r = (mask-1)&mask; r > 0; r = (r-1)&mask) {
                if ((r&1) != 0) continue;
                // A book can never receive a piece of gear.
                if ((r & gearMask) != 0 && ((mask^r) & gearMask) == 0) continue;
                for (var a : dp.get(mask^r)) for (var b : dp.get(r)) merge(dp.get(mask), a, b);
            }
        }
        Node best = dp.get(full).stream().filter(n -> n.levels == goal)
                .min(Comparator.comparingInt(Node::total).thenComparingInt(Node::prior))
                .orElseThrow(() -> new Refused("No full plan under 40 per step."));
        var steps = new ArrayList<String>();
        var output = replay(player, inputs, best, steps).stack;
        return new Quote(output, best.total, List.copyOf(steps), direct(player,inputs,output), null);
    }
    // Compare only to a legal direct sequence producing the same enchantments
    // and item. Prior work may differ; no estimate if any step is blocked.
    private int direct(ServerPlayer player, List<ItemStack> inputs, ItemStack output) {
        ItemStack current=inputs.getFirst().copy();
        int sum=0;
        for (int i=1;i<inputs.size();i++) {
            var m=new AnvilMenu(-1,player.getInventory());
            m.getSlot(0).set(current);
            if (current.has(DataComponents.CUSTOM_NAME)) m.setItemName(current.getHoverName().getString());
            m.getSlot(1).set(inputs.get(i).copy());
            current=m.getSlot(2).getItem().copy();
            if (current.isEmpty() || m.getCost()<=0 || m.getCost()>=40) return -1;
            sum+=m.getCost();
        }
        current.set(DataComponents.REPAIR_COST,prior(output));
        return ItemStack.matches(current,output) ? sum : -1;
    }
    // Equal-level merges are carries in binary. Require the maximum level of every
    // enchantment simultaneously; never choose a cheaper tree by losing an upgrade.
    private long potential(long[] leaves, int skip) {
        long goal = 0;
        for (int i = 0; i < keys.size(); i++) {
            int units = 0;
            for (int j = 0; j < leaves.length; j++) {
                int l = level(leaves[j], i);
                if (j != skip && l > 0) units += 1 << (l-1);
            }
            goal |= (long)Math.min(max[i], 32 - Integer.numberOfLeadingZeros(units)) << (4*i);
        }
        return goal;
    }
    private void merge(List<Node> front, Node a, Node b) {
        require(++pairs <= MAX_PAIRS, "Complex plan. Try fewer inputs.");
        boolean book = (b.mask & gearMask) == 0;
        int repair = damage[a.mask|b.mask] < damage[a.mask] ? 2 : 0;
        if (repair == 0 && b.levels == 0) return;
        long combined = a.levels;
        long cost = a.prior + b.prior + repair;
        if (cost >= 40) return;
        for (int i = 0; i < keys.size(); i++) {
            int r = level(b.levels, i);
            if (r == 0) continue;
            int l = level(a.levels, i);
            int out = l == r ? Math.min(l+1,max[i]) : Math.max(l,r);
            combined += (long)(out-l) << (4*i);
            cost += (long)(book ? Math.max(1,price[i]/2) : price[i]) * out;
            if (cost >= 40) return;
        }
        int work = AnvilMenu.calculateIncreasedRepairCost(Math.max(a.prior,b.prior));
        int total = a.total+b.total+(int)cost;
        // Only states with identical enchantments are comparable. Lower work and
        // lower cost can never worsen a future merge on either side of the anvil.
        for (int i = front.size()-1; i >= 0; i--) {
            Node prev = front.get(i);
            if (prev.levels != combined) continue;
            if (prev.total <= total && prev.prior <= work) return;
            if (total <= prev.total && work <= prev.prior) front.remove(i);
        }
        require(front.size() < MAX_FRONT, "Complex plan. Try fewer inputs.");
        front.add(new Node(a.mask|b.mask, combined, work, total, (int)cost, a, b));
    }
    private record Result(ItemStack stack, String label) {}
    private Result replay(ServerPlayer p, List<ItemStack> inputs, Node n, List<String> steps) {
        if (n.left == null) {
            int i = Integer.numberOfTrailingZeros(n.mask);
            return new Result(inputs.get(i).copy(), i == 0 ? "Item" : (inputs.get(i).is(Items.ENCHANTED_BOOK) ? "Book " : "Gear ") + i);
        }
        Result a = replay(p, inputs, n.left, steps), b = replay(p, inputs, n.right, steps);
        var menu = new AnvilMenu(-1, p.getInventory());
        menu.getSlot(0).set(a.stack);
        if (a.stack.has(DataComponents.CUSTOM_NAME)) menu.setItemName(a.stack.getHoverName().getString());
        menu.getSlot(1).set(b.stack);
        var out = menu.getSlot(2).getItem().copy();
        ItemStack expected = a.stack.copy();
        EnchantmentHelper.setEnchantments(expected, EnchantmentHelper.getEnchantmentsForCrafting(out));
        if (expected.getDamageValue() != damage[n.mask]) expected.setDamageValue(damage[n.mask]);
        expected.set(DataComponents.REPAIR_COST, n.prior);
        require(!out.isEmpty() && ItemStack.matches(expected, out) && menu.getCost() == n.cost
                && pack(out) == n.levels && EnchantmentHelper.getEnchantmentsForCrafting(out).keySet().stream().allMatch(keys::contains),
                "Vanilla result differs. Use a normal anvil.");
        String label = "#" + (steps.size()+1);
        steps.add(label + "  " + a.label + " + " + b.label + "  ·  " + levels(n.cost));
        return new Result(out, label);
    }
}
