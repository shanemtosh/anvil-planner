package local.anvilplanner.mixin;

import local.anvilplanner.PlannerMenu;
import net.minecraft.core.BlockPos;
import local.anvilplanner.Station;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.world.InteractionResult;

import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.AnvilBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(AnvilBlock.class)
abstract class AnvilMixin {
    @Inject(method="useWithoutItem", at=@At("HEAD"), cancellable=true)
    private void planner$open(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit,
                              CallbackInfoReturnable<InteractionResult> ci) {
        if (player instanceof ServerPlayer p && !p.isSecondaryUseActive() && PlannerMenu.eligible(p) && p.containerMenu == p.inventoryMenu
                && p.containerMenu.getCarried().isEmpty()) {
            Station.open(p,pos);
            p.awardStat(Stats.INTERACT_WITH_ANVIL);
            ci.setReturnValue(InteractionResult.SUCCESS);
        }
    }
}
