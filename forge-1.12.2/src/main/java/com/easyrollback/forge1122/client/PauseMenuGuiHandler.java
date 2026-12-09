package com.easyrollback.forge1122.client;

import com.easyrollback.forge1122.config.EasyRollbackConfig;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiIngameMenu;
import net.minecraftforge.client.event.GuiScreenEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

@SideOnly(Side.CLIENT)
public class PauseMenuGuiHandler {

    public static final int DEFAULT_BUTTON_ID = 20710;
    private int activeButtonId = DEFAULT_BUTTON_ID;

    @SubscribeEvent
    public void onInitGuiPost(GuiScreenEvent.InitGuiEvent.Post event) {
        if (!EasyRollbackConfig.isInjectPauseMenuButton() || !(event.getGui() instanceof GuiIngameMenu)) {
            return;
        }
        List<GuiButton> buttonList = event.getButtonList();
        int maxY = event.getGui().height / 4 + 96;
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
            if (btn.y + btn.height > maxY) {
                maxY = btn.y + btn.height;
            }
        }

        int chosenId = DEFAULT_BUTTON_ID;
        while (usedIds.contains(Integer.valueOf(chosenId))) {
            chosenId++;
        }
        activeButtonId = chosenId;

        int newBottomY = maxY + 4;
        if (quitButton != null
                && newBottomY + quitButton.height <= event.getGui().height - 8
                && !overlapsAnyButton(buttonList, quitButton.x, newBottomY, quitButton.width, quitButton.height, quitButton)) {
            buttonList.add(new GuiButton(
                    activeButtonId,
                    quitButton.x,
                    quitButton.y,
                    quitButton.width,
                    quitButton.height,
                    ClientI18n.format("easyrollback.gui.pause_button")));
            quitButton.y = newBottomY;
            return;
        }

        int buttonWidth = 200;
        int buttonHeight = 20;
        int x = event.getGui().width / 2 - buttonWidth / 2;
        int y = newBottomY;
        if (y + buttonHeight > event.getGui().height - 8
                || overlapsAnyButton(buttonList, x, y, buttonWidth, buttonHeight, null)) {
            x = event.getGui().width - 96;
            y = 8;
            buttonWidth = 88;
        }

        buttonList.add(new GuiButton(
                activeButtonId, x, y, buttonWidth, buttonHeight,
                ClientI18n.format("easyrollback.gui.pause_button")));
    }

    private static boolean overlapsAnyButton(
            List<GuiButton> buttons, int x, int y, int w, int h, GuiButton ignore) {
        for (GuiButton b : buttons) {
            if (b == ignore) {
                continue;
            }
            if (x < b.x + b.width && x + w > b.x && y < b.y + b.height && y + h > b.y) {
                return true;
            }
        }
        return false;
    }

    @SubscribeEvent
    public void onActionPerformedPre(GuiScreenEvent.ActionPerformedEvent.Pre event) {
        if (event.getGui() instanceof GuiIngameMenu
                && event.getButton() != null
                && event.getButton().id == activeButtonId) {
            Minecraft.getMinecraft().displayGuiScreen(new GuiRollbackPanel(event.getGui()));
        }
    }
}
