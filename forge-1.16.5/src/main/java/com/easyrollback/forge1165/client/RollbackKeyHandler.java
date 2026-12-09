package com.easyrollback.forge1165.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.settings.KeyBinding;
import net.minecraft.client.util.InputMappings;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.client.registry.ClientRegistry;

public final class RollbackKeyHandler {

    public static final RollbackKeyHandler INSTANCE = new RollbackKeyHandler();
    private static final KeyBinding KEY_OPEN_PANEL = new KeyBinding(
            "key.easyrollback.open_panel",
            InputMappings.UNKNOWN.getValue(),
            "key.categories.easyrollback");

    private RollbackKeyHandler() {
    }

    public static void registerKeyBinding() {
        ClientRegistry.registerKeyBinding(KEY_OPEN_PANEL);
    }

    @SubscribeEvent
    public void onKeyInput(InputEvent.KeyInputEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && mc.screen == null && mc.level != null && KEY_OPEN_PANEL.consumeClick()) {
            mc.setScreen(new GuiRollbackPanel(null));
        }
    }
}
