package local.anvilplanner.test;
import local.anvilplanner.*;
import java.util.*;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import net.minecraft.core.*;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.HashedStack;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ServerboundContainerClickPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.inventory.*;
import net.minecraft.world.item.*;
import net.minecraft.world.item.enchantment.*;
import static net.minecraft.world.item.enchantment.Enchantments.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.phys.*;

import com.mojang.authlib.GameProfile;
import java.nio.file.Path;
import net.fabricmc.loader.api.entrypoint.PreLaunchEntrypoint;
import net.minecraft.SharedConstants;
import net.minecraft.gametest.framework.GameTestServer;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.server.packs.repository.ServerPacksSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.storage.LevelStorageSource;

// Separate test-only Fabric jar. Never starts a listening network server.
public final class Checks implements PreLaunchEntrypoint {
    public void onPreLaunch() {
        try {
            SharedConstants.tryDetectVersion();
            Bootstrap.bootStrap();
            var access = LevelStorageSource.createDefault(Path.of("saves")).createAccess("fixture");
            try (var server = GameTestServer.create(Thread.currentThread(), access,
                    ServerPacksSource.createPackRepository(access), Optional.empty(), false, 1)) {
                var init = GameTestServer.class.getDeclaredMethod("initServer");
                init.setAccessible(true);
                if (!Boolean.TRUE.equals(init.invoke(server))) throw new AssertionError("setup");
                run(server.overworld());
            }
            System.out.println("ANVIL PLANNER: ALL CHECKS PASSED");
            System.exit(0);
        } catch (Throwable ex) {
            ex.printStackTrace();
            System.exit(1);
        }
    }

    private static class FixturePlayer extends ServerPlayer {
        GameType mode = GameType.SURVIVAL;
        boolean online = true;
        FixturePlayer(ServerLevel level, String name) {
            super(level.getServer(), level, new GameProfile(UUID.randomUUID(), name), ClientInformation.createDefault());
            var socket = new net.minecraft.network.Connection(PacketFlow.SERVERBOUND);
            connection = new ServerGamePacketListenerImpl(level.getServer(), socket, this,
                    CommonListenerCookie.createInitial(getGameProfile(), false)) {
                public boolean isAcceptingMessages() { return online; }
            };
            setPos(0, 70, 0);
            getAbilities().instabuild = false;
        }
        public GameType gameMode() { return mode == null ? GameType.SURVIVAL : mode; }
    }

    private static void expect(String label, boolean ok) {
        if (!ok) throw new AssertionError(label);
        System.out.println("PASS: " + label);
    }

    static FixturePlayer p;
    static ServerLevel world;
    static final BlockPos POS = new BlockPos(1,70,1);
    static Holder<Enchantment> key(ResourceKey<Enchantment> k) {
        return world.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(k);
    }
    static ItemStack book(ResourceKey<Enchantment> k, int level) {
        return EnchantmentHelper.createBook(new EnchantmentInstance(key(k), level));
    }
    static ItemStack history(ItemStack s, int cost) { s.set(DataComponents.REPAIR_COST,cost); return s; }
    static void open(boolean sneak) {
        p.setShiftKeyDown(sneak);
        p.gameMode.useItemOn(p, world, p.getMainHandItem(), InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(POS), Direction.UP, POS, false));
        p.setShiftKeyDown(false);
    }
    static ServerboundContainerClickPacket packet(int i, ContainerInput action) {
        var menu = p.containerMenu;
        return new ServerboundContainerClickPacket(menu.containerId, menu.getStateId(), (short)i, (byte)0,
                action, new Int2ObjectOpenHashMap<>(), HashedStack.EMPTY);
    }
    static void click(int i) { p.connection.handleContainerClick(packet(i, ContainerInput.PICKUP)); }
    static ItemStack gui(int i) { return p.containerMenu.getSlot(i).getItem(); }
    static void tab() {
        var m=p.containerMenu;
        p.connection.handleContainerClick(new ServerboundContainerClickPacket(m.containerId,m.getStateId(),(short)2,(byte)1,
                ContainerInput.PICKUP,new Int2ObjectOpenHashMap<>(),HashedStack.EMPTY));
    }
    static void enter() { open(false); tab(); }
    static void choose() { click(27); click(28); click(29); click(30); click(31); }
    static void run(ServerLevel level) {
        world = level;
        level.setChunkForced(0,0,true);
        level.getChunk(0,0);
        level.setBlockAndUpdate(POS.below(), Blocks.OBSIDIAN.defaultBlockState());
        level.setBlockAndUpdate(POS, Blocks.ANVIL.defaultBlockState());
        p = new FixturePlayer(level, "Smith");
        var inv = p.getInventory();
        var pick = new ItemStack(Items.DIAMOND_PICKAXE);
        pick.setDamageValue(123);
        pick.set(DataComponents.CUSTOM_NAME, Component.literal("Prospector"));
        var set = List.of(pick, book(EFFICIENCY,5), book(MENDING,1), book(UNBREAKING,3), book(FORTUNE,3));
        var plan = Planner.plan(p, set);
        System.out.println("Quote: " + plan);
        expect("named damaged item; four books and valid result", plan.valid() && plan.output().getDamageValue()==123
                && plan.output().getHoverName().getString().equals("Prospector") && plan.steps().size()==4);
        for (int i=0; i<set.size(); i++) inv.setItem(9+i, set.get(i).copy());
        expect("direct legal 27 vs optimized 23",plan.direct()==27 && plan.total()==23);
        open(true);
        expect("empty sneak keeps vanilla",p.containerMenu instanceof AnvilMenu && !(p.containerMenu instanceof Station));
        p.closeContainer();
        inv.setItem(0,new ItemStack(Items.TORCH));inv.setItem(40,new ItemStack(Items.SHIELD));
        open(false);
        expect("normal use with full hands opens repair", p.containerMenu instanceof Station);
        p.containerMenu.getSlot(0).set(new ItemStack(Items.DIAMOND_AXE));
        tab();
        expect("no switching with anvil input",p.containerMenu instanceof Station && gui(0).is(Items.DIAMOND_AXE));
        p.closeContainer();
        expect("vanilla returns input once",inv.countItem(Items.DIAMOND_AXE)==1);
        enter();click(27);click(28);click(22);
        expect("return to repair from planner is lossless",p.containerMenu instanceof Station && inv.countItem(Items.ENCHANTED_BOOK)==4 && ItemStack.matches(pick,inv.getItem(9)));
        p.closeContainer();
        p.experienceLevel = plan.total()-1;
        enter();
        expect("right-click empty result opens planner with full hands", p.containerMenu instanceof PlannerMenu);
        choose();
        System.out.println("UI: " + gui(12).getHoverName().getString()+" | "+gui(16).getHoverName().getString());
        expect("exact preview, red cost", ItemStack.matches(gui(14),plan.output()) && gui(16).is(Items.CONCRETE.red()));
        click(16);
        expect("insufficient funds, no charge or movement", p.experienceLevel==plan.total()-1 && inv.countItem(Items.ENCHANTED_BOOK)==4 && ItemStack.matches(inv.getItem(9),pick));
        p.experienceLevel = plan.total(); p.containerMenu.broadcastChanges();
        expect("XP changes update preview",gui(16).is(Items.CONCRETE.lime()));
        var stale = packet(16,ContainerInput.PICKUP);
        click(0);
        p.connection.handleContainerClick(stale);
        expect("stale Apply cannot execute new selection", inv.countItem(Items.ENCHANTED_BOOK)==4 && p.experienceLevel==plan.total() && p.containerMenu instanceof PlannerMenu);
        click(28);
        for (var type:ContainerInput.values()) p.connection.handleContainerClick(packet(14,type));
        expect("preview cannot be taken by any click type", p.containerMenu.getCarried().isEmpty() && inv.countItem(Items.DIAMOND_PICKAXE)==1 && inv.countItem(Items.ENCHANTED_BOOK)==4);
        inv.getItem(9).setDamageValue(124);
        click(16);
        expect("changed stack resets choices",gui(16).is(Items.CONCRETE.gray()) && inv.getItem(9).getDamageValue()==124 && p.experienceLevel==plan.total());
        inv.setItem(9,pick.copy());
        choose(); p.closeContainer();
        expect("cancel leaves everything in place", inv.countItem(Items.ENCHANTED_BOOK)==4 && ItemStack.matches(inv.getItem(9),pick));
        enter(); choose();
        level.setBlockAndUpdate(POS, Blocks.DAMAGED_ANVIL.defaultBlockState());
        click(16);
        expect("changed anvil cancels without payment", inv.countItem(Items.ENCHANTED_BOOK)==4 && p.experienceLevel==plan.total() && p.containerMenu==p.inventoryMenu);
        enter(); choose();
        var apply = packet(16,ContainerInput.PICKUP);
        // Pick an RNG seed whose first vanilla wear roll breaks the damaged anvil.
        long seed = 0;
        while (net.minecraft.util.RandomSource.create(seed).nextFloat() >= .12F) seed++;
        p.getRandom().setSeed(seed);
        p.connection.handleContainerClick(apply);
        p.connection.handleContainerClick(apply);
        expect("exact XP, all books, one output, double packet safe", p.experienceLevel==0 && inv.countItem(Items.ENCHANTED_BOOK)==0 && inv.countItem(Items.DIAMOND_PICKAXE)==1 && ItemStack.matches(inv.getItem(9),plan.output()));
        expect("anvil breaks after complete batch", level.getBlockState(POS).isAir());
        verifyCosts();
        gearChecks();
        storageChecks();
    }
    static void donor(int i) {
        var m=p.containerMenu;
        p.connection.handleContainerClick(new ServerboundContainerClickPacket(m.containerId,m.getStateId(),(short)i,(byte)1,
                ContainerInput.PICKUP,new Int2ObjectOpenHashMap<>(),HashedStack.EMPTY));
    }
    static void gearChecks() {
        var base=new ItemStack(Items.DIAMOND_SHOVEL);
        base.setDamageValue(1400);
        var spare=base.copy();
        var repair=Planner.plan(p,List.of(base,spare));
        expect("repair-only shovels match vanilla",repair.valid() && repair.total()==2 && repair.output().getDamageValue()==1052);
        expect("reject wrong material",!Planner.plan(p,List.of(base,new ItemStack(Items.IRON_SHOVEL))).valid());
        var fresh=new ItemStack(Items.DIAMOND_SHOVEL);
        expect("reject wasteful sacrifice",!Planner.plan(p,List.of(fresh,spare)).valid());
        spare.enchant(key(FORTUNE),2);
        var transfer=Planner.plan(p,List.of(fresh,spare));
        expect("gear enchantment costs full price",transfer.valid() && transfer.total()==8);
        var second=history(spare.copy(),1);
        var mixed=List.of(base,spare,second,book(MENDING,1));
        var plan=Planner.plan(p,mixed);
        expect("three shovels and book: vanilla minimum and upgrades",plan.valid() && plan.steps().size()==3
                && plan.output().getDamageValue()==704 && plan.output().getEnchantments().getLevel(key(FORTUNE))==3
                && plan.output().getEnchantments().getLevel(key(MENDING))==1
                && plan.total()==brute(mixed,plan.output().getEnchantments()));
        world.setBlockAndUpdate(POS,Blocks.ANVIL.defaultBlockState());
        var inv=p.getInventory();
        for(int i=0;i<mixed.size();i++)inv.setItem(9+i,mixed.get(i).copy());
        p.experienceLevel=plan.total();
        enter();click(27);donor(27);donor(28);donor(28);
        expect("target cannot donate; right-click toggles spare",gui(14).is(Items.STAINED_GLASS_PANE.gray()));
        donor(28);donor(29);click(30);
        expect("mixed preview leaves inventory untouched",ItemStack.matches(gui(14),plan.output()) && inv.countItem(Items.DIAMOND_SHOVEL)==3);
        inv.setItem(10,spare.copy());click(16);
        expect("identical replacement donor invalidates quote",gui(16).is(Items.CONCRETE.gray())
                && inv.countItem(Items.DIAMOND_SHOVEL)==3 && p.experienceLevel==plan.total());
        click(27);donor(28);donor(29);click(30);click(16);
        expect("consume exactly two donors, one book and quoted levels",ItemStack.matches(inv.getItem(9),plan.output())
                && inv.getItem(10).isEmpty() && inv.getItem(11).isEmpty() && inv.getItem(12).isEmpty() && p.experienceLevel==0);
    }
    // Independent oracle: play every next pair on vanilla menus, not the model.
    // Keep the target at index zero. No pruning or memoization.
    static int explored;
    static int brute(List<ItemStack> slots, ItemEnchantments goal) {
        if (slots.size()==1) {
            explored++;
            return EnchantmentHelper.getEnchantmentsForCrafting(slots.getFirst()).equals(goal) ? 0 : 9999;
        }
        int best = 9999;
        for (int a=0;a<slots.size();a++) for (int b=1;b<slots.size();b++) {
            if (a==b) continue;
            var m = new AnvilMenu(-1, p.getInventory());
            m.getSlot(0).set(slots.get(a).copy());
            m.getSlot(1).set(slots.get(b).copy());
            if (m.getSlot(2).hasItem()) {
                var next = new ArrayList<>(slots);
                next.set(a, m.getSlot(2).getItem().copy());
                next.remove(b);
                best = Math.min(best, m.getCost()+brute(next,goal));
            }
        }
        return best;
    }
    static void verifyCosts() {
        var item = new ItemStack(Items.DIAMOND_PICKAXE);
        var efficiency = book(EFFICIENCY,5);
        var fortune = book(FORTUNE,3);
        var unbreaking = book(UNBREAKING,3);
        var mending = book(MENDING,1);
        var multi = mending.copy(); multi.enchant(key(EFFICIENCY),5);
        var bad = multi.copy(); bad.enchant(key(PROTECTION),4);
        expect("partial-fit book refused", !Planner.plan(p,List.of(item,bad)).valid());
        expect("fortune and silk touch refused", !Planner.plan(p,List.of(item,fortune,book(SILK_TOUCH,1))).valid());
        expect("redundant book refused", !Planner.plan(p,List.of(item,efficiency,book(EFFICIENCY,4))).valid());
        var edge = history(item.copy(),31);
        var ok39 = Planner.plan(p,List.of(edge,history(efficiency.copy(),3)));
        expect("39 allowed, 40 Too Expensive", ok39.valid() && ok39.total()==39 && !Planner.plan(p,List.of(edge,history(fortune.copy(),3))).valid());
        var sets = new ArrayList<List<ItemStack>>();
        sets.add(List.of(item,efficiency,mending,unbreaking,fortune));
        sets.add(List.of(item,multi,unbreaking,fortune));
        sets.add(List.of(item,book(EFFICIENCY,3),book(EFFICIENCY,3),book(EFFICIENCY,4),mending));
        var used = history(item.copy(),3); used.enchant(key(EFFICIENCY),4);
        sets.add(List.of(used,book(EFFICIENCY,4),unbreaking,mending));
        sets.add(List.of(edge,efficiency,mending,unbreaking));
        var rng = new Random(906);
        for (int i=0; i<15; i++) {
            var set = new ArrayList<ItemStack>();
            for (var s:List.of(item,efficiency,mending,unbreaking,fortune)) set.add(history(s.copy(),(1<<rng.nextInt(5))-1));
            sets.add(set);
        }
        for (int j=0; j<sets.size(); j++) {
            var set=sets.get(j);
            var desired=item.copy();
            desired.enchant(key(EFFICIENCY),5); desired.enchant(key(MENDING),1);
            if (j!=2) desired.enchant(key(UNBREAKING),3);
            if (set.contains(fortune) || j>=5) desired.enchant(key(FORTUNE),3);
            int best=brute(set,EnchantmentHelper.getEnchantmentsForCrafting(desired));
            var q=Planner.plan(p,set);
            if (best!=(q.valid()?q.total():9999)) throw new AssertionError("oracle case "+j+": "+best+" vs "+q);
        }
        expect("vanilla exhaustive oracle: "+sets.size()+" cases, "+explored+" complete orders; fresh, prior work, multi, equal upgrades and blocked", explored>1000);
        var large = List.of(new ItemStack(Items.DIAMOND_BOOTS),book(PROTECTION,4),book(FEATHER_FALLING,4),
                book(THORNS,3),book(SOUL_SPEED,3),book(DEPTH_STRIDER,3),mending,unbreaking,book(VANISHING_CURSE,1));
        var q = Planner.plan(p, large);
        System.out.println("8-book quote: "+q);
        expect("eight books: total over 39, all steps legal", q.valid() && q.total()>39 && q.steps().size()==8);
        expect("invalid direct sequence: no false savings",q.direct()==-1);
        var nine = new ArrayList<>(large); nine.add(mending);
        expect("ninth book rejected", !Planner.plan(p,nine).valid());
        world.setBlockAndUpdate(POS, Blocks.ANVIL.defaultBlockState());
        var inv = p.getInventory();
        inv.clearContent();
        for (int i=0; i<large.size(); i++) inv.setItem(9+i,large.get(i).copy());
        p.experienceLevel = q.total()+2;
        enter();
        for (int i=27;i<=35;i++) click(i);
        expect("eight selected, correct final preview", ItemStack.matches(gui(14),q.output()));
        p.experienceLevel = q.total()-1;
        click(16);
        expect("XP lost after quote blocks Apply", inv.countItem(Items.ENCHANTED_BOOK)==8 && p.experienceLevel==q.total()-1);
        p.experienceLevel = q.total()+2;
        p.containerMenu.broadcastChanges();
        click(16);
        expect("over-39 batch applied: exactly two levels remain", p.experienceLevel==2 && inv.countItem(Items.ENCHANTED_BOOK)==0 && ItemStack.matches(inv.getItem(9),q.output()));
        var times=new long[100];
        for (int n=-20; n<times.length; n++) {
            long start=System.nanoTime();
            if (Planner.plan(p,large).total()!=q.total()) throw new AssertionError("unstable quote");
            if(n>=0) times[n]=System.nanoTime()-start;
        }
        Arrays.sort(times);
        System.out.printf(Locale.ROOT,"8-book planning incl vanilla replay (100 warm samples): median %.3f ms; p95 %.3f ms%n", times[49]/1e6,times[94]/1e6);
    }
    static int quantity(int row) {
        var d=gui(row).get(DataComponents.CUSTOM_MODEL_DATA);
        return d==null ? 0 : d.floats().getFirst().intValue();
    }
    static void back() { if(p.containerMenu!=p.inventoryMenu)p.closeContainer(); }
    static void fresh() {
        back();p.getInventory().clearContent();p.setPos(1.5,70,-1.4);p.experienceLevel=60;
        p.getInventory().setItem(9,new ItemStack(Items.DIAMOND_PICKAXE));
        for(int dx=-1;dx<=2;dx++)for(int y=-1;y<=2;y++)for(int z=-1;z<=1;z++) {
            var at=POS.offset(dx,y,z);
            if(world.getBlockEntity(at) instanceof net.minecraft.world.Container c)c.clearContent();
            world.setBlockAndUpdate(at,Blocks.AIR.defaultBlockState());
        }
        world.setBlockAndUpdate(POS.below(),Blocks.STONE.defaultBlockState());
        world.setBlockAndUpdate(POS,Blocks.ANVIL.defaultBlockState());
    }
    static net.minecraft.world.Container place(BlockPos pos,Block block) {
        world.setBlockAndUpdate(pos,block.defaultBlockState());return (net.minecraft.world.Container)world.getBlockEntity(pos);
    }
    static void lock(net.minecraft.world.Container container) {
        var carrier=new ItemStack(Items.BARREL);
        carrier.set(DataComponents.LOCK,new net.minecraft.world.LockCode(net.minecraft.advancements.predicates.ItemPredicate.Builder.item()
                .of(world.registryAccess().lookupOrThrow(Registries.ITEM),Items.DIAMOND).build()));
        ((net.minecraft.world.level.block.entity.BlockEntity)container).applyComponentsFromItemStack(carrier);
    }
    static void minus(int i){
        var m=p.containerMenu;
        p.connection.handleContainerClick(new ServerboundContainerClickPacket(m.containerId,m.getStateId(),(short)i,(byte)1,
                ContainerInput.PICKUP,new Int2ObjectOpenHashMap<>(),HashedStack.EMPTY));
    }
    static void storageChecks() {
        var inv=p.getInventory();world.getChunk(0,-1);
        fresh();
        var barrel=place(POS.below(),Blocks.BARREL);
        var chest=place(POS.east(),Blocks.CHEST);
        var box=place(POS.west(),Blocks.SHULKER_BOX);
        inv.setItem(10,history(book(EFFICIENCY,4),7));
        barrel.setItem(6,book(EFFICIENCY,4));chest.setItem(2,book(EFFICIENCY,4));
        var multi=book(EFFICIENCY,4);multi.enchant(key(MENDING),1);
        var reverse=book(MENDING,1);reverse.enchant(key(EFFICIENCY),4);
        box.setItem(0,book(EFFICIENCY,3));box.setItem(1,multi);box.setItem(2,reverse);
        barrel.setItem(0,new ItemStack(Items.DIAMOND_BOOTS));
        enter();click(27);
        System.out.println("Catalog: "+gui(24).getHoverName().getString()+" "+quantity(18)+"/"+quantity(19)+"/"+quantity(20));
        expect("group by full enchantments and levels, order independent, chest + below barrel + shulker",quantity(18)==3 && quantity(19)==1 && quantity(20)==2 && quantity(21)==0);
        click(18);expect("All Books picks fresh storage over worked inventory",gui(0).getHoverName().getString().contains("Barrel") && inv.getItem(10).is(Items.ENCHANTED_BOOK) && barrel.getItem(6).is(Items.ENCHANTED_BOOK));
        click(13);expect("Inventory filter clears book reservations only",quantity(18)==1 && gui(10).is(Items.DIAMOND_PICKAXE) && !gui(0).is(Items.ENCHANTED_BOOK));
        click(18);expect("only inventory can be selected under Inventory",gui(0).getHoverName().getString().contains("Inventory"));
        click(15);click(28);expect("Nearby Storage filter refuses direct bag clicks", quantity(18)==2 && !gui(0).is(Items.ENCHANTED_BOOK));
        click(18);click(18);minus(18);expect("right click removes one copy",gui(0).is(Items.ENCHANTED_BOOK) && !gui(1).is(Items.ENCHANTED_BOOK));
        click(18); var preview=gui(14).copy();
        expect("two IV copies yield V with no early consumption", EnchantmentHelper.getEnchantmentsForCrafting(preview).getLevel(key(EFFICIENCY))==5 && chest.getItem(2).is(Items.ENCHANTED_BOOK) && barrel.getItem(6).is(Items.ENCHANTED_BOOK) && p.experienceLevel==60);
        click(16);expect("exact two storage books consumed, worked copy and stored gear preserved",chest.getItem(2).isEmpty() && barrel.getItem(6).isEmpty() && barrel.getItem(0).is(Items.DIAMOND_BOOTS) && inv.getItem(10).is(Items.ENCHANTED_BOOK) && ItemStack.matches(inv.getItem(9),preview) && p.experienceLevel==50);
        fresh();barrel=place(POS.east(),Blocks.BARREL);barrel.setItem(1,book(MENDING,1));
        lock(barrel);barrel.setItem(1,book(MENDING,1));enter();expect("locked barrel hidden",quantity(18)==0);back();inv.setItem(0,new ItemStack(Items.DIAMOND));enter();expect("vanilla key unlocks barrel",quantity(18)==1);
        click(27);click(18);inv.setItem(0,ItemStack.EMPTY);click(16);
        expect("key lost: hidden again, no charge or extraction",quantity(18)==0 && p.experienceLevel==60 && !barrel.getItem(1).isEmpty());
        fresh();chest=place(POS.east(),Blocks.CHEST);chest.setItem(3,book(MENDING,1));
        enter();click(27);click(18);world.setBlockAndUpdate(POS.east().above(),Blocks.STONE.defaultBlockState());click(16);
        expect("chest blocked after preview never charged",quantity(18)==0 && p.experienceLevel==60 && !chest.getItem(3).isEmpty());
        fresh();box=place(POS.west(),Blocks.SHULKER_BOX);box.setItem(0,book(MENDING,1));
        world.setBlockAndUpdate(POS.west().above(),Blocks.STONE.defaultBlockState());enter();expect("obstructed shulker hidden",quantity(18)==0);
        back();world.setBlockAndUpdate(POS.west().above(),Blocks.AIR.defaultBlockState());enter();click(27);click(18);click(16);
        expect("unblocked placed shulker consumed",box.getItem(0).isEmpty() && p.experienceLevel==58);
        fresh(); var shelf=(net.minecraft.world.level.block.entity.ChiseledBookShelfBlockEntity)place(POS.east(),Blocks.CHISELED_BOOKSHELF);
        for(int n=0;n<6;n++)shelf.setItem(n,book(MENDING,1));enter();
        expect("all six shelf positions ray-hit the correct vanilla slots",quantity(18)==6);back();
        for(int n=0;n<6;n++)if(n!=4)shelf.removeItem(n,1);
        enter();click(27);click(18);click(16);
        expect("chiseled shelf clears occupied state and comparator slot",shelf.getItem(4).isEmpty() && shelf.getLastInteractedSlot()==4 && !world.getBlockState(POS.east()).getValue(ChiseledBookShelfBlock.SLOT_4_OCCUPIED) && p.experienceLevel==58);
        fresh();shelf=(net.minecraft.world.level.block.entity.ChiseledBookShelfBlockEntity)place(POS.east(),Blocks.CHISELED_BOOKSHELF);
        shelf.setItem(1,book(MENDING,1));world.setBlockAndUpdate(POS.east().north(),Blocks.STONE.defaultBlockState());enter();expect("covered shelf front hidden",quantity(18)==0);
        fresh();var a=POS.east();var b=a.east();
        world.setBlock(a,Blocks.CHEST.defaultBlockState().setValue(ChestBlock.TYPE,net.minecraft.world.level.block.state.properties.ChestType.LEFT),2);
        world.setBlock(b,Blocks.CHEST.defaultBlockState().setValue(ChestBlock.TYPE,net.minecraft.world.level.block.state.properties.ChestType.RIGHT),2);
        var near=(net.minecraft.world.Container)world.getBlockEntity(a);var far=(net.minecraft.world.Container)world.getBlockEntity(b);
        near.setItem(1,book(MENDING,1));far.setItem(7,book(UNBREAKING,3));enter();
        expect("double chest reads both halves exactly once",quantity(18)==1 && quantity(19)==1 && quantity(20)==0);
        click(27);click(19);click(16);expect("exact remote half consumed",!near.getItem(1).isEmpty() && far.getItem(7).isEmpty());
        lock(far);enter();expect("locked partner hides entire double chest",quantity(18)==0);
        fresh();place(POS.east().north(),Blocks.CHEST).setItem(1,book(UNBREAKING,3));
        var nested=new ItemStack(Items.SHULKER_BOX);nested.set(DataComponents.CONTAINER,net.minecraft.world.item.component.ItemContainerContents.fromItems(List.of(book(MENDING,1))));
        place(POS.east(),Blocks.BARREL).setItem(0,nested);enter();expect("no diagonals or recursive container items",quantity(18)==0);
        fresh();var loot=(net.minecraft.world.level.block.entity.ChestBlockEntity)place(POS.west(),Blocks.CHEST);
        loot.setLootTable(net.minecraft.world.level.storage.loot.BuiltInLootTables.SPAWN_BONUS_CHEST);enter();
        expect("preview does not roll unopened loot tables",quantity(18)==0 && loot.getLootTable()!=null);loot.setLootTable(null);
        fresh();barrel=place(POS.below(),Blocks.BARREL);barrel.setItem(0,book(MENDING,1));enter();click(27);click(18);
        p.setPos(1.5,70,-4);click(16);expect("storage outside reach refused",p.experienceLevel==60 && !barrel.getItem(0).isEmpty());
        fresh();barrel=place(POS.east(),Blocks.BARREL);barrel.setItem(0,book(MENDING,1));barrel.setItem(1,book(MENDING,1));
        enter();click(27);click(18);var first=p;var old=packet(16,ContainerInput.PICKUP);
        p=new FixturePlayer(world,"SecondSmith");p.setPos(1.5,70,-1.4);p.experienceLevel=60;p.getInventory().setItem(9,new ItemStack(Items.DIAMOND_PICKAXE));
        enter();click(27);click(18);click(16);expect("second player commits exactly once",p.experienceLevel==58 && barrel.getItem(0).isEmpty() && !barrel.getItem(1).isEmpty());
        p=first;p.connection.handleContainerClick(old);
        expect("stale player cannot substitute identical remaining copy",p.experienceLevel==60 && !barrel.getItem(1).isEmpty() && !inv.getItem(9).isEnchanted());
        fresh();barrel=place(POS.east(),Blocks.BARREL);barrel.setItem(0,book(MENDING,1));enter();click(27);click(18);
        barrel.setItem(0,book(MENDING,1));click(16);expect("identical new stack in same slot rejected",p.experienceLevel==60 && !barrel.getItem(0).isEmpty());
        fresh();barrel=place(POS.east(),Blocks.BARREL);barrel.setItem(0,book(MENDING,1));enter();click(27);click(18);
        var saved=barrel.removeItemNoUpdate(0);world.removeBlock(POS.east(),false);barrel=place(POS.east(),Blocks.BARREL);barrel.setItem(0,saved);click(16);
        expect("replaced barrel, original stack identity: rejected",p.experienceLevel==60 && !barrel.getItem(0).isEmpty());back();
    }
}
