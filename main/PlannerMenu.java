package local.anvilplanner;

import java.util.*;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ServerboundContainerClickPacket;
import net.minecraft.server.level.*;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.*;
import net.minecraft.world.item.*;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import static net.minecraft.ChatFormatting.*;

/** Vanilla client chest layout. No real item is moved into this screen. */
public final class PlannerMenu extends ChestMenu {
    private static final int TOP = 27, ITEM = 10, PREVIEW = 14, APPLY = 16, RESET = 26;
    private final ServerPlayer owner;
    private final ServerLevel world;
    private final BlockPos pos;
    private final BlockState block;
    private record Pick(int slot, ItemStack identity, ItemStack original) {}
    private static final int[] ROWS={18,19,20,21,23}, TABS={11,13,15};
    private int filter, page;
    private Library library;
    private boolean changed;
    private Pick target;
    private final List<Library.Copy> selected = new ArrayList<>();
    private Planner.Quote quote;
    private int shownLevels;
    private boolean done;

    public PlannerMenu(int id, ServerPlayer p, BlockPos pos, BlockState state) {
        super(MenuType.GENERIC_9x3, id, p.getInventory(), new SimpleContainer(TOP), 3);
        this.owner = p;
        this.world = p.level();
        this.pos = pos.immutable();
        this.block = state;
        library=new Library(p,pos,filter);
        render();
    }
    public static boolean eligible(ServerPlayer p) {
        return p.isAlive() && !p.isRemoved() && !p.isSpectator() && !p.hasInfiniteMaterials()
                && p.connection != null && p.connection.isAcceptingMessages();
    }
    @Override public boolean stillValid(Player p) {
        return !done && p == owner && eligible(owner) && owner.level() == world
            && world.mayInteract(p,pos) && owner.isWithinBlockInteractionRange(pos, 4.0) && world.getBlockState(pos) == block
            && block.getBlock() instanceof AnvilBlock;
    }
    @Override public ItemStack quickMoveStack(Player p, int i) { return ItemStack.EMPTY; }
    @Override public void clicked(int i, int button, ContainerInput type, Player p) { /* never move icons */ }
    @Override public void broadcastChanges() {
        if (!done && owner!=null && stillValid(owner)) {
            if (!checkSnapshot()) sendAllDataToRemote();
            else if (owner.experienceLevel!=shownLevels) render();
        }
        super.broadcastChanges();
    }
    // An identical replacement stack is not the same reservation. Do not
    // substitute any copy, even one with identical components or a better cost.
    private boolean checkSnapshot() {
        var fresh=new Library(owner,pos,filter);
        boolean donorsMatch=selected.stream().filter(PlannerMenu::gear).allMatch(c ->
                c.bank().getItem(c.slot())==c.identity() && ItemStack.matches(c.original(),c.identity()));
        if (donorsMatch && fresh.same(library) && (target==null || (target.identity==owner.getInventory().getItem(target.slot)
                && ItemStack.matches(target.original,target.identity)))) return true;
        library=fresh;
        reset(); changed=true; render(); return false;
    }
    private List<ItemStack> inputs() {
        var all = new ArrayList<ItemStack>();
        all.add(target.original);
        for (var b : selected) all.add(b.original());
        return all;
    }
    private void reset() { target=null; selected.clear(); quote=null; page=0; }
    private int pages() { return Math.max(1,(library.groups.size()+ROWS.length-1)/ROWS.length); }
    public void receive(ServerPlayer p, ServerboundContainerClickPacket packet) {
        if (owner != p || p.containerMenu != this || containerId != packet.containerId() || done) return;
        if (!stillValid(p) || !getCarried().isEmpty()) { p.closeContainer(); return; }
        int i=packet.slotNum();
        if (checkSnapshot() && packet.stateId()==getStateId() && i>=0 && i<slots.size()
                && (packet.containerInput()==ContainerInput.PICKUP || packet.containerInput()==ContainerInput.QUICK_MOVE)) {
            boolean left=packet.buttonNum()==0;
            if (i==22 && left) { done=true; Station.open(p,pos); return; }
            if (i==APPLY) {
                if (left && packet.containerInput()==ContainerInput.PICKUP) apply();
            } else if (left || packet.buttonNum()==1) {
                if (select(i,!left)) {
                    changed=false;
                    quote=target!=null && !selected.isEmpty() ? Planner.plan(p,inputs()) : null;
                    render();
                }
            }
        }
        if(p.containerMenu==this)sendAllDataToRemote();
    }
    private boolean choose(List<Library.Copy> group,boolean remove) {
        if (group==null) return false;
        if(remove) {
            for(int i=selected.size()-1;i>=0;i--) if(group.contains(selected.get(i))) { selected.remove(i);return true; }
        } else if(selected.size()<Planner.INPUTS) {
            for(var b:group) if(!selected.contains(b)){selected.add(b);return true;}
        }
        return false;
    }
    private static boolean gear(Library.Copy c) { return !c.original().is(Items.ENCHANTED_BOOK); }
    private void setTarget(Pick next) {
        selected.removeIf(PlannerMenu::gear);
        target=next;
    }
    private boolean toggleDonor(int slot, ItemStack s) {
        if(target==null || slot==target.slot || !s.is(target.original.getItem())
                || !s.isDamageableItem() || !target.original.isDamageableItem())return false;
        if(selected.removeIf(c -> gear(c) && c.slot()==slot))return true;
        if(selected.size()>=Planner.INPUTS)return false;
        selected.add(new Library.Copy(owner.getInventory(),null,slot,s,s.copy(),"Inventory"));
        return true;
    }
    private boolean select(int i,boolean remove) {
        for(int j=0;j<ROWS.length;j++)if(i==ROWS[j]) {
            int id=page*ROWS.length+j;
            return id<library.groups.size() && choose(library.groups.get(id),remove);
        }
        if(i>=TOP) {
            int slot=getSlot(i).getContainerSlot();
            if(slot<0 || slot>=36)return false;
            var s=owner.getInventory().getItem(slot);
            if(s.getCount()!=1)return false;
            if(s.is(Items.ENCHANTED_BOOK)) {
                if(filter==Library.NEARBY)return false;
                return choose(library.byKey.get(EnchantmentHelper.getEnchantmentsForCrafting(s)),remove);
            }
            if(!EnchantmentHelper.canStoreEnchantments(s) || s.getMaxStackSize()!=1)return false;
            if(remove)return toggleDonor(slot,s);
            setTarget(target!=null && target.slot==slot ? null : new Pick(slot,s,s.copy()));return true;
        }
        if(remove)return false;
        for(int j=0;j<TABS.length;j++)if(i==TABS[j]) {
            if(j==filter)return false;
            filter=j; page=0; selected.removeIf(c -> !gear(c)); library=new Library(owner,pos,filter);return true;
        }
        if(i==9 || i==17) {
            page=Math.clamp(page+(i==9?-1:1),0,pages()-1);render();return false;
        }
        if(i==RESET) reset();
        else if(i==ITEM) setTarget(null);
        else if(i<selected.size()) selected.remove(i);
        else return false;
        return true;
    }
    private void apply() {
        if (quote == null || !quote.valid() || owner.experienceLevel < quote.total() || shownLevels < quote.total()) {
            render(); return;
        }
        // Recheck game rules, histories, output and price before the first mutation.
        var now = Planner.plan(owner, inputs());
        if (!now.valid() || now.total() != quote.total() || !ItemStack.matches(now.output(), quote.output())
                || !now.steps().equals(quote.steps()) || !stillValid(owner) || !checkSnapshot()
                || owner.experienceLevel < now.total()) {
            reset(); render(); return;
        }
        // One server-thread transaction. Fixed, distinct inventory slots; no simulated
        // intermediate item ever enters the inventory, cursor, or world.
        done = true;
        var inventory = owner.getInventory();
        var result=now.output().copy();
        Library.take(selected);
        inventory.setItem(target.slot,result);
        owner.giveExperienceLevels(-now.total());
        inventory.setChanged();
        Library.notifyStorage(selected);
        sendAllDataToRemote();
        owner.closeContainer();
        owner.inventoryMenu.sendAllDataToRemote();
        wear(selected.size());
        owner.sendSystemMessage(Component.literal("Applied " + selected.size() + (selected.size() == 1 ? " input" : " inputs")
                + " for " + Planner.levels(now.total()) + ". " + owner.experienceLevel + " left.").withStyle(GREEN));
    }
    private void wear(int operations) {
        var state = block;
        if (world.getBlockState(pos) != block) return;
        for (int i=0; i<operations && state != null; i++) {
            if (owner.getRandom().nextFloat() < 0.12F) state = AnvilBlock.damage(state);
        }
        if (state == null) world.removeBlock(pos, false);
        else if (state != block) world.setBlock(pos, state, Block.UPDATE_CLIENTS);
        world.levelEvent(state == null ? 1029 : 1030, pos, 0);
    }
    private void icon(int slot, Item item, String name, ChatFormatting color, String... lines) {
        var stack = new ItemStack(item);
        stack.set(DataComponents.ITEM_NAME, Component.literal(name).withStyle(color));
        if (lines.length > 0) stack.set(DataComponents.LORE, new ItemLore(Arrays.stream(lines)
                .<Component>map(s -> Component.literal(s).withStyle(GRAY)).toList()));
        getContainer().setItem(slot, stack);
    }
    private ItemStack displayBook(Library.Copy c) {
        var icon=new ItemStack(Items.ENCHANTED_BOOK);
        EnchantmentHelper.setEnchantments(icon,c.key());
        return icon;
    }
    private void showGroup(int row,List<Library.Copy> group) {
        var counts=new LinkedHashMap<String,Integer>();
        int bag=0,picked=0; Library.Copy next=null;
        var lines=new ArrayList<Component>(); var selections=new ArrayList<String>();
        for(var copy:group) {
            counts.merge(copy.source(),1,Integer::sum);
            if(copy.bank()==owner.getInventory())bag++;
            int index=selected.indexOf(copy);
            if(index>=0) { picked++; selections.add("#"+(index+1)+"  "+copy.location()+" · work "+copy.prior()); }
            else if(next==null)next=copy;
        }
        int total=group.size();
        var stack=displayBook(group.getFirst());
        String source=bag==0 ? (counts.size()==1?counts.keySet().iterator().next():"Nearby Storage") :
                bag==total?"Inventory":"Inventory "+bag+" + Nearby "+(total-bag);
        stack.set(DataComponents.ITEM_NAME,Component.literal(picked+" selected / "+total+" available").withStyle(picked>0?GREEN:AQUA));
        counts.forEach((name,count)->lines.add(Component.literal(name+" ×"+count).withStyle(GRAY)));
        for(String line:selections)lines.add(Component.literal(line).withStyle(GREEN));
        if(next!=null)lines.add(Component.literal("Next: "+next.location()+" · work "+next.prior()).withStyle(YELLOW));
        lines.add(Component.literal("Left-click adds one. Right-click removes one.").withStyle(AQUA));
        stack.set(DataComponents.LORE,new ItemLore(lines));
        stack.set(DataComponents.CUSTOM_MODEL_DATA,new net.minecraft.world.item.component.CustomModelData(
                List.of((float)total,(float)picked),List.of(),List.of(source),List.of()));
        getContainer().setItem(row,stack);
    }
    private void render() {
        shownLevels = owner.experienceLevel;
        for (int i=0; i<TOP; i++) getContainer().setItem(i, ItemStack.EMPTY);
        for (int i=0; i<Planner.INPUTS; i++) {
            if (i < selected.size()) {
                var c=selected.get(i); var book=gear(c) ? c.original().copy() : displayBook(c);
                book.set(DataComponents.ITEM_NAME,Component.literal((gear(c)?"Gear ":"Book ")+(i+1)+": "+c.location()));
                book.set(DataComponents.LORE,new ItemLore(List.of(Component.literal("Prior work: "+c.prior()+" · Click to remove"))));
                getContainer().setItem(i,book);
            }
            else icon(i, Items.STAINED_GLASS_PANE.lightBlue(), "Input " + (i+1), AQUA, "Right-click matching gear or pick a book.");
        }
        icon(8, Items.WRITABLE_BOOK, "How to Plan", AQUA, "Click gear in your inventory.",
                "Right-click matching gear to add/remove it.", "Pick books in the bottom row.",
                "Left adds the least-work copy. Right removes one.", "Hover the anvil for the order and cost.",
                "Check the result, then click green to apply.", "Esc cancels without spending anything.");
        icon(22,Items.GRINDSTONE,"Repair & Rename",AQUA,"Return to the normal anvil. No levels spent.");
        for(int i=0;i<ROWS.length;i++) {
            int index=page*ROWS.length+i;
            if(index<library.groups.size())showGroup(ROWS[i],library.groups.get(index));
        }
        Item[] tabs={Items.BOOKSHELF, Items.BUNDLE, Items.BARREL};
        for(int j=0;j<3;j++)icon(TABS[j],tabs[j],(filter==j?"Selected: ":"")+Library.SOURCES[j],filter==j?GREEN:AQUA,
                "Changing source clears selected books, not gear.");
        if(page>0)icon(9,Items.ARROW,"Previous Books",AQUA);
        if(page+1<pages())icon(17,Items.ARROW,"More Books",AQUA);
        icon(24,Items.PAPER,Library.SOURCES[filter]+" · "+(page+1)+" / "+pages(),GOLD,library.copies.size()+" available");
        // Versioned vanilla menu metadata, not a custom protocol. Slot indices
        // distinguish identical inputs. The optional client only displays quotes.
        List<Float> data=new ArrayList<>();
        data.add(target==null ? -1f : (float)target.slot);
        data.add((float)shownLevels);
        data.add(quote==null || !quote.valid() ? -1f : (float)quote.total());
        data.add(quote==null ? -1f : (float)quote.direct());
        data.add((float)selected.size()); data.add((float)filter); data.add((float)page); data.add((float)pages());
        data.add(changed?1f:0f);
        for(var c:selected)data.add(gear(c)?(float)c.slot():-1f);
        getContainer().getItem(8).set(DataComponents.CUSTOM_MODEL_DATA,
                new net.minecraft.world.item.component.CustomModelData(data,List.of(),
                    quote==null ? List.of() : quote.steps(),List.of()));
        if (target == null) icon(ITEM, Items.ITEM_FRAME, "Choose Gear", GOLD, "Click an item in your inventory.");
        else getContainer().setItem(ITEM, target.original.copy());
        icon(RESET, Items.BARRIER, "Clear Selection", RED);
        icon(25, Items.EXPERIENCE_BOTTLE, "Available: " + Planner.levels(shownLevels), GREEN);
        if (quote == null || !quote.valid()) {
            icon(12, Items.ANVIL, changed?"Inputs changed. Select again.":quote == null ? "Choose gear and a book or matching item" : quote.error(), quote == null ? GOLD : RED);
            icon(PREVIEW, Items.STAINED_GLASS_PANE.gray(), "Result Preview", GRAY);
            icon(APPLY, Items.CONCRETE.gray(), "Apply Unavailable", GRAY, "Hover the anvil for details.");
            return;
        }
        String price = Planner.levels(quote.total()) + " • " + shownLevels + " available";
        var lines=new ArrayList<>(quote.steps());
        if (quote.direct()>=quote.total()) lines.add("Save " + Planner.levels(quote.direct()-quote.total()) + " vs. applying in selection order.");
        icon(12, Items.ANVIL, price, GOLD, lines.toArray(String[]::new));
        getContainer().setItem(PREVIEW, quote.output().copy());
        if (shownLevels >= quote.total()) {
            icon(APPLY, Items.CONCRETE.lime(), "Apply • " + price, GREEN, "Consumes selected gear, books and levels.",
                    "Replaces the item in its original slot.", "Anvil may wear or break. All steps finish.");
        } else icon(APPLY, Items.CONCRETE.red(), "Missing: " + Planner.levels(quote.total()-shownLevels), RED, price);
    }
}
