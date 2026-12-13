package local.anvilplanner.client;

import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.inventory.AnvilScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AnvilMenu;

/** Vanilla editing, slot widgets, keyboard shortcuts, and pickup behavior. */
public final class RepairScreen extends AnvilScreen {
    private Button planner;
    public RepairScreen(AnvilMenu menu,Inventory inv) { super(menu,inv,Component.translatable("container.repair")); }
    @Override protected void subInit() {
        super.subInit();
        int x=(width-176)/2, y=(height-166)/2-22;
        addRenderableWidget(Button.builder(Component.literal("Repair & Rename"),b -> {}).bounds(x,y,100,20).build()).active=false;
        planner=addRenderableWidget(Button.builder(Component.literal("Planner"),b -> {
            if (empty()) PlanScreen.send(menu,2,1);
        }).bounds(x+102,y,74,20).build());
        updateTab();
    }
    private boolean empty() {
        return menu.getCarried().isEmpty() && !menu.getSlot(0).hasItem() && !menu.getSlot(1).hasItem() && !menu.getSlot(2).hasItem();
    }
    private void updateTab() {
        boolean enabled=empty();
        if (planner.active!=enabled) {
            planner.active=enabled;
            planner.setTooltip(enabled ? null : Tooltip.create(Component.literal("Clear the anvil and cursor before switching.")));
        }
    }
    @Override protected void containerTick() { super.containerTick(); updateTab(); }
}
