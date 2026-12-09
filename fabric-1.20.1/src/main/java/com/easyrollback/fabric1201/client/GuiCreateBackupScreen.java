package com.easyrollback.fabric1201.client;

import com.easyrollback.core.model.BackupMetadata;
import com.easyrollback.fabric1201.backup.DimensionIdMapper;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

public class GuiCreateBackupScreen extends Screen {

    private final GuiRollbackPanel parentPanel;
    private boolean partialMode = false;
    private int radiusIndex = 0;

    private Button btnToggleMode;
    private Button btnCycleRadius;

    public GuiCreateBackupScreen(GuiRollbackPanel parentPanel) {
        super(Component.translatable("easyrollback.gui.create.title"));
        this.parentPanel = parentPanel;
    }

    @Override
    protected void init() {
        super.init();
        int centerX = width / 2;
        int centerY = height / 2;

        btnToggleMode = addRenderableWidget(Button.builder(Component.empty(), b -> {
            partialMode = !partialMode;
            refreshButtons();
        }).bounds(centerX - 115, centerY - 24, 230, 20).build());

        btnCycleRadius = addRenderableWidget(Button.builder(Component.empty(), b -> {
            radiusIndex = (radiusIndex + 1) % 3;
            refreshButtons();
        }).bounds(centerX - 115, centerY + 2, 230, 20).build());

        addRenderableWidget(Button.builder(
                Component.literal(ClientI18n.format("easyrollback.gui.create.confirm")),
                b -> {
                    if (partialMode && minecraft != null && minecraft.player != null && minecraft.level != null) {
                        int dimId = DimensionIdMapper.toInt(minecraft.level.dimension());
                        int cx = minecraft.player.chunkPosition().x;
                        int cz = minecraft.player.chunkPosition().z;
                        int r = getRadius();
                        parentPanel.dispatchManualBackup(true, dimId, cx - r, cx + r, cz - r, cz + r);
                    } else {
                        parentPanel.dispatchManualBackup(false, BackupMetadata.WHOLE_WORLD_DIM_ID, 0, 0, 0, 0);
                    }
                    minecraft.setScreen(parentPanel);
                }).bounds(centerX - 115, centerY + 54, 110, 20).build());

        addRenderableWidget(Button.builder(
                Component.literal(ClientI18n.format("easyrollback.gui.btn.cancel")),
                b -> minecraft.setScreen(parentPanel))
                .bounds(centerX + 5, centerY + 54, 110, 20).build());

        refreshButtons();
    }

    private void refreshButtons() {
        if (btnToggleMode != null) {
            btnToggleMode.setMessage(Component.literal(ClientI18n.format(
                    partialMode ? "easyrollback.gui.create.mode_partial" : "easyrollback.gui.create.mode_whole")));
        }
        if (btnCycleRadius != null) {
            btnCycleRadius.visible = partialMode;
            int size = getRadius() * 2 + 1;
            btnCycleRadius.setMessage(Component.literal(ClientI18n.format(
                    "easyrollback.gui.create.radius",
                    Integer.valueOf(size), Integer.valueOf(size), Integer.valueOf(getRadius()))));
        }
    }

    private int getRadius() {
        if (radiusIndex == 1) {
            return 2;
        }
        if (radiusIndex == 2) {
            return 4;
        }
        return 1;
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
            minecraft.setScreen(parentPanel);
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTicks) {
        renderBackground(g);
        int centerX = width / 2;
        int centerY = height / 2;
        int cardW = Math.min(350, width - 20);
        GuiTheme.drawCard(g, centerX - cardW / 2, centerY - 72, cardW, 158,
                partialMode ? GuiTheme.ACCENT_GOLD : GuiTheme.ACCENT_BLUE);

        g.drawCenteredString(font, ClientI18n.format("easyrollback.gui.create.title"),
                centerX, centerY - 56, 0xFFFFFFFF);
        String subDesc = partialMode
                ? ClientI18n.format("easyrollback.gui.create.desc_partial")
                : ClientI18n.format("easyrollback.gui.create.desc_whole");
        g.drawCenteredString(font, subDesc, centerX, centerY - 40, 0xFF94A3B8);

        if (partialMode) {
            String warn = font.plainSubstrByWidth(
                    ClientI18n.format("easyrollback.gui.create.balance_warn"), cardW - 18);
            g.drawCenteredString(font, warn, centerX, centerY + 32, 0xFFFCA5A5);
        }

        super.render(g, mouseX, mouseY, partialTicks);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
