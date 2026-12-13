package local.anvilplanner;

import local.anvilplanner.mixin.ContainerHooks;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.*;
import net.minecraft.world.*;
import net.minecraft.world.item.*;
import net.minecraft.world.item.enchantment.*;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.phys.*;

/** A read-only snapshot. Never opens a menu, rolls a loot table or searches nested items. */
final class Library {
    static final int ALL=0, INVENTORY=1, NEARBY=2;
    static final String[] SOURCES={"All Books","Inventory","Nearby Storage"};
    record Copy(Container bank, BlockEntity partner, int slot, ItemStack identity, ItemStack original, String source) {
        int prior() {return original.getOrDefault(DataComponents.REPAIR_COST,0);}
        ItemEnchantments key() {return EnchantmentHelper.getEnchantmentsForCrafting(original);}
        boolean same(Copy other) {
            return bank==other.bank && partner==other.partner && slot==other.slot && identity==other.identity
                    && source.equals(other.source) && ItemStack.matches(original,other.original);
        }
        String location(){return source+" · slot "+(slot+1);}
    }
    final List<Copy> copies=new ArrayList<>();
    final Map<ItemEnchantments,List<Copy>> byKey=new LinkedHashMap<>();
    final List<List<Copy>> groups=new ArrayList<>();
    private final ServerPlayer p;
    private final ServerLevel level;
    Library(ServerPlayer p,BlockPos center,int filter) {
        this.p=p; level=p.level();
        if(filter!=NEARBY) read(p.getInventory(),null,36,"Inventory");
        if(filter!=INVENTORY && !"false".equalsIgnoreCase(System.getProperty("anvilplanner.storage"))
                && p.gameMode()==net.minecraft.world.level.GameType.SURVIVAL
                && level.mayInteract(p,center) && p.isWithinBlockInteractionRange(center,0)) {
            for(Direction d:Direction.values()) scan(center.relative(d),d);
        }
        for(var c:copies) byKey.computeIfAbsent(c.key(),k->new ArrayList<>()).add(c);
        groups.addAll(byKey.values());
        // Stable: inventory first for equal penalties; then face and slot order.
        for(var g:groups)g.sort(Comparator.comparingInt(Copy::prior));
    }
    boolean same(Library other) {
        if(copies.size()!=other.copies.size())return false;
        for(int i=0;i<copies.size();i++) if(!copies.get(i).same(other.copies.get(i)))return false;
        return true;
    }
    private void read(Container bank,BlockEntity partner,int n,String name) {
        for(int i=0;i<n;i++) {
            var stack=bank.getItem(i);
            if(!stack.is(Items.ENCHANTED_BOOK) || stack.getCount()!=1 || stack.getOrDefault(DataComponents.REPAIR_COST,0)<0)continue;
            var e=EnchantmentHelper.getEnchantmentsForCrafting(stack);
            if(e.size()==0 || e.size()>16)continue;
            if(bank instanceof ChiseledBookShelfBlockEntity shelf && !shelfSlot(shelf,i))continue;
            copies.add(new Copy(bank,partner,i,stack,stack.copy(),name));
        }
    }
    private boolean accessible(BlockPos at) {
        return level.hasChunkAt(at) && level.mayInteract(p,at) && p.isWithinBlockInteractionRange(at,0);
    }
    private boolean permits(BlockEntity be) {
        if(be==null || be.isRemoved() || be.getLevel()!=level || !be.isValidBlockState(level.getBlockState(be.getBlockPos()))
                || !(be instanceof Container c) || !c.stillValid(p))return false;
        if (be instanceof RandomizableContainerBlockEntity chest) return chest.getLootTable()==null && chest.canOpen(p);
        return be.getClass()==ChiseledBookShelfBlockEntity.class && !be.components().has(DataComponents.LOCK);
    }
    private boolean ray(BlockPos pos, Vec3 point) {
        Vec3 eye=p.getEyePosition();
        if(!level.hasChunksAt(p.blockPosition(),pos))return false;
        var hit=level.clip(new ClipContext(eye,point,ClipContext.Block.OUTLINE,ClipContext.Fluid.NONE,p));
        return hit.getType()==HitResult.Type.BLOCK && hit.getBlockPos().equals(pos)
                && hit.getLocation().distanceToSqr(eye)<=p.blockInteractionRange()*p.blockInteractionRange();
    }
    private boolean visible(BlockPos pos) {
        if(ray(pos,Vec3.atCenterOf(pos)))return true;
        // Corners permit a partially visible side, including below the anvil.
        for(int i=0;i<8;i++) if(ray(pos,new Vec3(pos.getX()+((i&1)==0?.1:.9),pos.getY()+((i&2)==0?.1:.8),
                pos.getZ()+((i&4)==0?.1:.9))))return true;
        return false;
    }
    private boolean shelfSlot(ChiseledBookShelfBlockEntity shelf,int i) {
        var s=shelf.getBlockState();
        if(!s.getValue(ChiseledBookShelfBlock.SLOT_OCCUPIED_PROPERTIES.get(i)))return false;
        var f=s.getValue(ChiseledBookShelfBlock.FACING);
        var across=f.getCounterClockWise();
        double offset=(i%3-1)*.32;
        var target=Vec3.atCenterOf(shelf.getBlockPos()).add(f.getStepX()*.499+across.getStepX()*offset,
                i<3?.25:-.25,f.getStepZ()*.499+across.getStepZ()*offset);
        var pos=shelf.getBlockPos();
        if(!level.hasChunksAt(p.blockPosition(),pos))return false;
        var eye=p.getEyePosition();
        var hit=level.clip(new ClipContext(eye,target,ClipContext.Block.OUTLINE,ClipContext.Fluid.NONE,p));
        return hit.getType()==HitResult.Type.BLOCK && hit.getBlockPos().equals(pos)
                && hit.getLocation().distanceToSqr(eye)<=p.blockInteractionRange()*p.blockInteractionRange()
                && ((ChiseledBookShelfBlock)s.getBlock()).getHitSlot(hit,f).orElse(-1)==i;
    }
    private void scan(BlockPos at, Direction d) {
        if(!accessible(at))return;
        var be=level.getBlockEntity(at);
        if(be==null)return;
        var s=level.getBlockState(at);
        var block=s.getBlock();
        if(!"minecraft".equals(net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(block).getNamespace()))return;
        String where=" · "+(d==Direction.DOWN?"below":d==Direction.UP?"above":d.getName());
        if(block==Blocks.CHISELED_BOOKSHELF && be.getClass()==ChiseledBookShelfBlockEntity.class && permits(be)) {
            read((Container)be,null,6,"Shelf"+where); return;
        }
        if(!(be instanceof RandomizableContainerBlockEntity bank) || !permits(be) || !visible(at))return;
        if(block==Blocks.BARREL && be.getClass()==BarrelBlockEntity.class) {
            read(bank,null,27,"Barrel"+where);
        } else if(block.getClass()==ShulkerBoxBlock.class && be.getClass()==ShulkerBoxBlockEntity.class) {
            if(level.hasChunkAt(at.relative(s.getValue(ShulkerBoxBlock.FACING))) &&
                    ContainerHooks.Box.planner$clear(s,level,at,(ShulkerBoxBlockEntity)be))read(bank,null,27,"Shulker"+where);
        } else if (block instanceof ChestBlock chest && knownChest(be)) {
            var type=s.getValue(ChestBlock.TYPE);
            if(type==ChestType.SINGLE) {
                if(ChestBlock.getContainer(chest,s,level,at,false)==be)read(bank,null,27,"Chest"+where);
                return;
            }
            // Only follow the physical partner validated by Minecraft. Never read
            // either half if one lock, obstruction, range or permission check fails.
            var other=ChestBlock.getConnectedBlockPos(at,s);
            if(!accessible(other))return;
            var mate=level.getBlockEntity(other);
            if(!knownChest(mate) || !permits(mate) || mate==be || level.getBlockState(other).getBlock()!=block)return;
            if(ChestBlock.getContainer(chest,s,level,at,false) instanceof CompoundContainer pair
                    && pair.contains(bank) && pair.contains((Container)mate) && pair.stillValid(p)) {
                read(bank,mate,27,"Double chest"+where);
                read((Container)mate,be,27,"Double chest"+where+" (2)");
            }
        }
    }
    private static boolean knownChest(BlockEntity be) {
        return be!=null && (be.getClass()==ChestBlockEntity.class || be.getClass()==TrappedChestBlockEntity.class);
    }
    // All input identities and permissions were checked on this server thread.
    // Remove first without notifications. Defer comparator/shelf updates until
    // all books, gear and levels have committed, so no neighbor sees half a batch.
    static void take(List<Copy> books) {
        for(var b:books) {
            if(b.bank instanceof ChiseledBookShelfBlockEntity shelf) shelf.getItems().set(b.slot,ItemStack.EMPTY);
            else b.bank.removeItemNoUpdate(b.slot);
        }
    }
    static void notifyStorage(List<Copy> books) {
        var dirty=new LinkedHashMap<Container,Integer>();
        for(var b:books) if(b.bank instanceof BlockEntity)dirty.put(b.bank,b.slot);
        dirty.forEach((bank,slot)->{
            if(bank instanceof ChiseledBookShelfBlockEntity shelf && !shelf.isRemoved()) ((ContainerHooks.Shelf)shelf).planner$update(slot);
            bank.setChanged();
        });
    }
}
