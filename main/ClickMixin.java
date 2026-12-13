package local.anvilplanner.mixin;

import local.anvilplanner.*;
import net.minecraft.network.protocol.game.ServerboundContainerClickPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerGamePacketListenerImpl.class)
abstract class ClickMixin {
    @Shadow public ServerPlayer player;
    // After the vanilla server-thread gate. Ignore predicted client stacks; the
    // planner never transfers GUI icons or accepts stale Apply packets.
    @Inject(method="handleContainerClick", at=@At(value="INVOKE",
            target="Lnet/minecraft/server/level/ServerPlayer;resetLastActionTime()V", shift=At.Shift.AFTER), cancellable=true)
    private void planner$click(ServerboundContainerClickPacket packet, CallbackInfo ci) {
        if (player.containerMenu instanceof Station anvil && anvil.route(player,packet)) ci.cancel();
        else if (player.containerMenu instanceof PlannerMenu menu) {
            ci.cancel();
            menu.receive(player, packet);
        }
    }
}
