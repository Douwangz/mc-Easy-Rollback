package com.easyrollback.fabric1201.client;

import com.easyrollback.fabric1201.config.EasyRollbackConfig;
import java.util.List;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;

public final class PauseMenuGuiHandler {

    private PauseMenuGuiHandler() {
    }

    public static void register() {
        ScreenEvents.AFTER_INIT.register((client, screen, scaledWidth, scaledHeight) -> {
            if (!EasyRollbackConfig.isInjectPauseMenuButton() || !(screen instanceof PauseScreen)) {
                return;
            }
            injectButton(screen);
        });
    }

    private static void injectButton(Screen screen) {
        List<AbstractWidget> buttons = Screens.getButtons(screen);
        AbstractWidget quitWidget = null;
        int maxY = screen.height / 4 + 96;
        for (AbstractWidget w : buttons) {
            if (w.getY() + w.getHeight() > maxY) {
                maxY = w.getY() + w.getHeight();
            }
            if (w.getMessage().getContents() instanceof TranslatableContents) {
                String key = ((TranslatableContents) w.getMessage().getContents()).getKey();
                if ("menu.returnToMenu".equals(key) || "menu.disconnect".equals(key)) {
                    quitWidget = w;
                }
            }
        }

        int newBottomY = maxY + 4;
        if (quitWidget != null && newBottomY + quitWidget.getHeight() <= screen.height - 8
                && !overlapsAnyWidget(buttons, quitWidget.getX(), newBottomY, quitWidget.getWidth(), quitWidget.getHeight(), quitWidget)) {
            int btnY = quitWidget.getY();
            quitWidget.setY(newBottomY);
            buttons.add(Button.builder(
                    Component.translatable("easyrollback.gui.pause_button"),
                    b -> Minecraft.getInstance().setScreen(new GuiRollbackPanel(screen)))
                    .bounds(quitWidget.getX(), btnY, quitWidget.getWidth(), quitWidget.getHeight())
                    .build());
            return;
        }

        int bw = 200;
        int bh = 20;
        int bx = screen.width / 2 - bw / 2;
        int by = newBottomY;
        if (by + bh > screen.height - 8 || overlapsAnyWidget(buttons, bx, by, bw, bh, null)) {
            bx = screen.width - 96;
            by = 8;
            bw = 88;
        }
        buttons.add(Button.builder(
                Component.translatable("easyrollback.gui.pause_button"),
                b -> Minecraft.getInstance().setScreen(new GuiRollbackPanel(screen)))
                .bounds(bx, by, bw, bh)
                .build());
    }

    private static boolean overlapsAnyWidget(
            List<AbstractWidget> widgets, int x, int y, int w, int h, AbstractWidget ignore) {
        for (AbstractWidget b : widgets) {
            if (b == ignore) {
                continue;
            }
            if (x < b.getX() + b.getWidth() && x + w > b.getX()
                    && y < b.getY() + b.getHeight() && y + h > b.getY()) {
                return true;
            }
        }
        return false;
    }
}
