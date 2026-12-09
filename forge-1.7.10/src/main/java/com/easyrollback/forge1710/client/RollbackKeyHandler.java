package com.easyrollback.forge1710.client;

import cpw.mods.fml.client.registry.ClientRegistry;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.InputEvent;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import net.minecraft.client.Minecraft;
import net.minecraft.client.settings.KeyBinding;
import org.lwjgl.input.Keyboard;

/**
 * Optional keybinding to open {@link GuiRollbackPanel} directly in-game.
 * Unbound by default ({@link Keyboard#KEY_NONE}) so it causes zero conflicts in modpacks.
 */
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
        if (mc != null && mc.currentScreen == null && mc.theWorld != null && KEY_OPEN_PANEL.isPressed()) {
            mc.displayGuiScreen(new GuiRollbackPanel(null));
        }
    }
}
