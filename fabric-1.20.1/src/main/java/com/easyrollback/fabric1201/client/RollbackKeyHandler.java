package com.easyrollback.fabric1201.client;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.client.KeyMapping;

public final class RollbackKeyHandler {

    private static KeyMapping keyOpenPanel;

    private RollbackKeyHandler() {
    }

    public static void register() {
        keyOpenPanel = KeyBindingHelper.registerKeyBinding(new KeyMapping(
                "key.easyrollback.open_panel",
                InputConstants.UNKNOWN.getValue(),
                "key.categories.easyrollback"));
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (client.screen == null && client.level != null && keyOpenPanel.consumeClick()) {
                client.setScreen(new GuiRollbackPanel(null));
            }
        });
    }
}
