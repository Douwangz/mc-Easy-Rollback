package com.easyrollback.forge1122.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.settings.KeyBinding;
import net.minecraftforge.fml.client.registry.ClientRegistry;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.InputEvent;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;
import org.lwjgl.input.Keyboard;

@SideOnly(Side.CLIENT)
public final class RollbackKeyHandler {

    public static final RollbackKeyHandler INSTANCE = new RollbackKeyHandler();
    private static final KeyBinding KEY_OPEN_PANEL =
            new KeyBinding("key.easyrollback.open_panel", Keyboard.KEY_NONE, "key.categories.easyrollback");

    private RollbackKeyHandler() {
    }

    public static void registerKeyBinding() {
        ClientRegistry.registerKeyBinding(KEY_OPEN_PANEL);
    }

    @SubscribeEvent
    public void onKeyInput(InputEvent.KeyInputEvent event) {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc != null && mc.currentScreen == null && mc.world != null && KEY_OPEN_PANEL.isPressed()) {
            mc.displayGuiScreen(new GuiRollbackPanel(null));
        }
    }
}
