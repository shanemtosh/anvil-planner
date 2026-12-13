package local.anvilplanner;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ServerboundContainerClickPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.inventory.*;
import net.minecraft.world.level.block.state.BlockState;

/** A normal anvil. Only a right click on an entirely empty result is special. */
public final class Station extends AnvilMenu {
    public static final String REPAIR="anvilplanner.v2.repair", PLAN="anvilplanner.v21.plan";
    private final BlockPos pos;
    private Station(int id, ServerPlayer p, BlockPos pos) {
        super(id,p.getInventory(),ContainerLevelAccess.create(p.level(),pos));
        this.pos=pos.immutable();
    }
    public static void open(ServerPlayer p, BlockPos pos) {
        p.openMenu(new SimpleMenuProvider((id,inv,owner)->new Station(id,p,pos),
                Component.translatableWithFallback(REPAIR,"R-click result: Plan")));
    }
    public boolean route(ServerPlayer p, ServerboundContainerClickPacket click) {
        if (click.containerId()!=containerId || click.slotNum()!=2 || click.buttonNum()!=1
                || click.containerInput()!=ContainerInput.PICKUP || !getCarried().isEmpty()
                || getSlot(0).hasItem() || getSlot(1).hasItem() || getSlot(2).hasItem()) return false;
        if (p==player && p.containerMenu==this && PlannerMenu.eligible(p) && stillValid(p)
                && click.stateId()==getStateId()) {
            BlockState block=p.level().getBlockState(pos);
            p.openMenu(new SimpleMenuProvider((id,inv,owner)->new PlannerMenu(id,p,pos,block),
                    Component.translatableWithFallback(PLAN,"Anvil • Select Gear + Books")));
        } else sendAllDataToRemote();
        return true;
    }
}
