package local.anvilplanner.mixin;

import local.anvilplanner.Station;
import local.anvilplanner.client.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.MenuScreens;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.world.inventory.*;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MenuScreens.class)
abstract class ScreensMixin {
    @Inject(method="create",at=@At("HEAD"),cancellable=true)
    private static void planner$screen(MenuType<?> type, Minecraft mc, int id, Component title, CallbackInfo ci) {
        if (!(title.getContents() instanceof TranslatableContents text) || mc.player==null) return;
        var inv=mc.player.getInventory();
        if (type==MenuType.ANVIL && text.getKey().equals(Station.REPAIR)) {
            var menu=MenuType.ANVIL.create(id,inv);
            mc.player.containerMenu=menu;
            mc.gui.setScreen(new RepairScreen(menu,inv));
        } else if (type==MenuType.GENERIC_9x3 && text.getKey().equals(Station.PLAN)) {
            var menu=MenuType.GENERIC_9x3.create(id,inv);
            mc.player.containerMenu=menu;
            mc.gui.setScreen(new PlanScreen(menu));
        } else return;
        ci.cancel();
    }
}
