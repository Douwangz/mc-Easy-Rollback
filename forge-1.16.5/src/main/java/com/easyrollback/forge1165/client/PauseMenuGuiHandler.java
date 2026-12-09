package com.easyrollback.forge1165.client;

import com.easyrollback.forge1165.config.EasyRollbackConfig;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screen.IngameMenuScreen;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.Widget;
import net.minecraft.client.gui.widget.button.Button;
import net.minecraft.util.text.TranslationTextComponent;
import net.minecraftforge.client.event.GuiScreenEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;

public class PauseMenuGuiHandler {

    @SubscribeEvent
    public void onInitGuiPost(GuiScreenEvent.InitGuiEvent.Post event) {
        if (!EasyRollbackConfig.isInjectPauseMenuButton() || !(event.getGui() instanceof IngameMenuScreen)) {
            return;
        }
        Screen screen = event.getGui();
        List<Widget> widgets = event.getWidgetList();

        Widget quitWidget = null;
        int maxY = screen.height / 4 + 96;
        for (Widget w : widgets) {
            if (w.y + w.getHeight() > maxY) {
                maxY = w.y + w.getHeight();
            }
            if (w.getMessage() instanceof TranslationTextComponent) {
                String key = ((TranslationTextComponent) w.getMessage()).getKey();
                if ("menu.returnToMenu".equals(key) || "menu.disconnect".equals(key)) {
                    quitWidget = w;
                }
            }
        }

        int newBottomY = maxY + 4;
        if (quitWidget != null && newBottomY + quitWidget.getHeight() <= screen.height - 8
                && !overlapsAnyWidget(widgets, quitWidget.x, newBottomY, quitWidget.getWidth(), quitWidget.getHeight(), quitWidget)) {
            int btnY = quitWidget.y;
            quitWidget.y = newBottomY;
            event.addWidget(new Button(
                    quitWidget.x, btnY, quitWidget.getWidth(), quitWidget.getHeight(),
                    new TranslationTextComponent("easyrollback.gui.pause_button"),
                    b -> Minecraft.getInstance().setScreen(new GuiRollbackPanel(screen))));
            return;
        }

        int bw = 200;
        int bh = 20;
        int bx = screen.width / 2 - bw / 2;
        int by = newBottomY;
        if (by + bh > screen.height - 8 || overlapsAnyWidget(widgets, bx, by, bw, bh, null)) {
            bx = screen.width - 96;
            by = 8;
            bw = 88;
        }
        event.addWidget(new Button(
                bx, by, bw, bh,
                new TranslationTextComponent("easyrollback.gui.pause_button"),
                b -> Minecraft.getInstance().setScreen(new GuiRollbackPanel(screen))));
    }

    private static boolean overlapsAnyWidget(List<Widget> widgets, int x, int y, int w, int h, Widget ignore) {
        for (Widget b : widgets) {
            if (b == ignore) {
                continue;
            }
            if (x < b.x + b.getWidth() && x + w > b.x && y < b.y + b.getHeight() && y + h > b.y) {
                return true;
            }
        }
        return false;
    }
}
