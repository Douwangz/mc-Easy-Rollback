package com.easyrollback.forge1710.client;

import com.easyrollback.forge1710.config.EasyRollbackConfig;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiIngameMenu;
import net.minecraftforge.client.event.GuiScreenEvent;

/**
 * Injects a "回档管理" button into {@link GuiIngameMenu} (ESC pause menu) without
 * replacing the vanilla screen.
 *
 * <p>Modpack compatibility:
 * <ul>
 *   <li>Can be disabled via {@code compatibility.injectPauseMenuButton} if a custom pause GUI mod is used.</li>
 *   <li>Dynamically avoids button ID collisions if another mod already uses {@value #DEFAULT_BUTTON_ID}.</li>
 * </ul>
 */
@SideOnly(Side.CLIENT)
public class PauseMenuGuiHandler {

    public static final int DEFAULT_BUTTON_ID = 20710;
    private int activeButtonId = DEFAULT_BUTTON_ID;

    @SubscribeEvent
    @SuppressWarnings("unchecked")
    public void onInitGuiPost(GuiScreenEvent.InitGuiEvent.Post event) {
        if (!EasyRollbackConfig.isInjectPauseMenuButton() || !(event.gui instanceof GuiIngameMenu)) {
            return;
        }
        List<GuiButton> buttonList = (List<GuiButton>) event.buttonList;
        int maxY = event.gui.height / 4 + 96;
        GuiButton quitButton = null;
        Set<Integer> usedIds = new HashSet<Integer>(buttonList.size());

        for (GuiButton btn : buttonList) {
            usedIds.add(Integer.valueOf(btn.id));
            if (btn.id == activeButtonId) {
                return;
            }
            if (btn.id == 1) {
                quitButton = btn;
            }
            if (btn.yPosition + btn.height > maxY) {
                maxY = btn.yPosition + btn.height;
            }
        }

        int chosenId = DEFAULT_BUTTON_ID;
        while (usedIds.contains(Integer.valueOf(chosenId))) {
            chosenId++;
        }
        activeButtonId = chosenId;

        int newBottomY = maxY + 4;
        if (quitButton != null
                && newBottomY + quitButton.height <= event.gui.height - 8
                && !overlapsAnyButton(buttonList, quitButton.xPosition, newBottomY, quitButton.width, quitButton.height, quitButton)) {
            buttonList.add(new GuiButton(
                    activeButtonId,
                    quitButton.xPosition,
                    quitButton.yPosition,
                    quitButton.width,
                    quitButton.height,
                    ClientI18n.format("easyrollback.gui.pause_button")));
            quitButton.yPosition = newBottomY;
            return;
        }

        int buttonWidth = 200;
        int buttonHeight = 20;
        int x = event.gui.width / 2 - buttonWidth / 2;
        int y = newBottomY;
        if (y + buttonHeight > event.gui.height - 8 || overlapsAnyButton(buttonList, x, y, buttonWidth, buttonHeight, null)) {
            // Fallback to top-right corner if other mods crowded the bottom of GuiIngameMenu.
            x = event.gui.width - 96;
            y = 8;
            buttonWidth = 88;
        }

        buttonList.add(new GuiButton(
                activeButtonId,
                x,
                y,
                buttonWidth,
                buttonHeight,
                ClientI18n.format("easyrollback.gui.pause_button")));
    }

    private static boolean overlapsAnyButton(
            List<GuiButton> buttons,
            int x,
            int y,
            int w,
            int h,
            GuiButton ignore) {
        for (GuiButton b : buttons) {
            if (b == ignore) {
                continue;
            }
            if (x < b.xPosition + b.width && x + w > b.xPosition
                    && y < b.yPosition + b.height && y + h > b.yPosition) {
                return true;
            }
        }
        return false;
    }

    @SubscribeEvent
    public void onActionPerformedPre(GuiScreenEvent.ActionPerformedEvent.Pre event) {
        if (event.gui instanceof GuiIngameMenu && event.button != null && event.button.id == activeButtonId) {
            Minecraft.getMinecraft().displayGuiScreen(new GuiRollbackPanel(event.gui));
        }
    }
}
