package com.easyrollback.forge1201.client;

import com.easyrollback.forge1201.config.EasyRollbackConfig;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;

public class PauseMenuGuiHandler {

    @SubscribeEvent
    public void onScreenInitPost(ScreenEvent.Init.Post event) {
        if (!EasyRollbackConfig.isInjectPauseMenuButton() || !(event.getScreen() instanceof PauseScreen)) {
            return;
        }
        Screen screen = event.getScreen();
        List<GuiEventListener> listeners = event.getListenersList();

        AbstractWidget quitWidget = null;
        int maxY = screen.height / 4 + 96;
        for (GuiEventListener l : listeners) {
            if (l instanceof AbstractWidget) {
                AbstractWidget w = (AbstractWidget) l;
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
        }

        int newBottomY = maxY + 4;
        if (quitWidget != null && newBottomY + quitWidget.getHeight() <= screen.height - 8
                && !overlapsAnyWidget(listeners, quitWidget.getX(), newBottomY, quitWidget.getWidth(), quitWidget.getHeight(), quitWidget)) {
            int btnY = quitWidget.getY();
            quitWidget.setY(newBottomY);
            event.addListener(Button.builder(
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
        if (by + bh > screen.height - 8 || overlapsAnyWidget(listeners, bx, by, bw, bh, null)) {
            bx = screen.width - 96;
            by = 8;
            bw = 88;
        }
        event.addListener(Button.builder(
                Component.translatable("easyrollback.gui.pause_button"),
                b -> Minecraft.getInstance().setScreen(new GuiRollbackPanel(screen)))
                .bounds(bx, by, bw, bh)
                .build());
    }

    private static boolean overlapsAnyWidget(
            List<GuiEventListener> listeners, int x, int y, int w, int h, AbstractWidget ignore) {
        for (GuiEventListener l : listeners) {
            if (!(l instanceof AbstractWidget) || l == ignore) {
                continue;
            }
            AbstractWidget b = (AbstractWidget) l;
            if (x < b.getX() + b.getWidth() && x + w > b.getX()
                    && y < b.getY() + b.getHeight() && y + h > b.getY()) {
                return true;
            }
        }
        return false;
    }
}
