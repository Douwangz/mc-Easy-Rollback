package com.easyrollback.forge1201.client;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;

public final class RollbackKeyHandler {

    public static final RollbackKeyHandler INSTANCE = new RollbackKeyHandler();
    private static final KeyMapping KEY_OPEN_PANEL = new KeyMapping(
            "key.easyrollback.open_panel",
            InputConstants.UNKNOWN.getValue(),
            "key.categories.easyrollback");

    private RollbackKeyHandler() {
    }

    public static void onRegisterKeyMappings(RegisterKeyMappingsEvent event) {
        event.register(KEY_OPEN_PANEL);
    }

    @SubscribeEvent
    public void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && mc.screen == null && mc.level != null && KEY_OPEN_PANEL.consumeClick()) {
            mc.setScreen(new GuiRollbackPanel(null));
        }
    }
}
