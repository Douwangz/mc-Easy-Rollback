package com.easyrollback.forge1165.client;

import com.easyrollback.core.model.BackupMetadata;
import com.easyrollback.forge1165.backup.DimensionIdMapper;
import com.mojang.blaze3d.matrix.MatrixStack;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.button.Button;
import net.minecraft.util.text.StringTextComponent;
import net.minecraft.util.text.TranslationTextComponent;
import org.lwjgl.glfw.GLFW;

public class GuiCreateBackupScreen extends Screen {

    private final GuiRollbackPanel parentPanel;
    private boolean partialMode = false;
    private int radiusIndex = 0;

    private Button btnToggleMode;
    private Button btnCycleRadius;

    public GuiCreateBackupScreen(GuiRollbackPanel parentPanel) {
        super(new TranslationTextComponent("easyrollback.gui.create.title"));
        this.parentPanel = parentPanel;
    }

    @Override
    protected void init() {
        super.init();
        int centerX = width / 2;
        int centerY = height / 2;

        btnToggleMode = addButton(new Button(
                centerX - 115, centerY - 24, 230, 20, new StringTextComponent(""),
                b -> {
                    partialMode = !partialMode;
                    refreshButtons();
                }));
        btnCycleRadius = addButton(new Button(
                centerX - 115, centerY + 2, 230, 20, new StringTextComponent(""),
                b -> {
                    radiusIndex = (radiusIndex + 1) % 3;
                    refreshButtons();
                }));
        addButton(new Button(
                centerX - 115, centerY + 54, 110, 20,
                new StringTextComponent(ClientI18n.format("easyrollback.gui.create.confirm")),
                b -> {
                    if (partialMode && minecraft != null && minecraft.player != null && minecraft.level != null) {
                        int dimId = DimensionIdMapper.toInt(minecraft.level.dimension());
                        int cx = minecraft.player.xChunk;
                        int cz = minecraft.player.zChunk;
                        int r = getRadius();
                        parentPanel.dispatchManualBackup(true, dimId, cx - r, cx + r, cz - r, cz + r);
                    } else {
                        parentPanel.dispatchManualBackup(false, BackupMetadata.WHOLE_WORLD_DIM_ID, 0, 0, 0, 0);
                    }
                    minecraft.setScreen(parentPanel);
                }));
        addButton(new Button(
                centerX + 5, centerY + 54, 110, 20,
                new StringTextComponent(ClientI18n.format("easyrollback.gui.btn.cancel")),
                b -> minecraft.setScreen(parentPanel)));

        refreshButtons();
    }

    private void refreshButtons() {
        if (btnToggleMode != null) {
            btnToggleMode.setMessage(new StringTextComponent(ClientI18n.format(
                    partialMode ? "easyrollback.gui.create.mode_partial" : "easyrollback.gui.create.mode_whole")));
        }
        if (btnCycleRadius != null) {
            btnCycleRadius.visible = partialMode;
            int size = getRadius() * 2 + 1;
            btnCycleRadius.setMessage(new StringTextComponent(ClientI18n.format(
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
    public void render(MatrixStack ms, int mouseX, int mouseY, float partialTicks) {
        renderBackground(ms);
        int centerX = width / 2;
        int centerY = height / 2;
        int cardW = Math.min(350, width - 20);
        GuiTheme.drawCard(ms, centerX - cardW / 2, centerY - 72, cardW, 158,
                partialMode ? GuiTheme.ACCENT_GOLD : GuiTheme.ACCENT_BLUE);

        drawCenteredString(ms, font, ClientI18n.format("easyrollback.gui.create.title"),
                centerX, centerY - 56, 0xFFFFFFFF);
        String subDesc = partialMode
                ? ClientI18n.format("easyrollback.gui.create.desc_partial")
                : ClientI18n.format("easyrollback.gui.create.desc_whole");
        drawCenteredString(ms, font, subDesc, centerX, centerY - 40, 0xFF94A3B8);

        if (partialMode) {
            String warn = font.plainSubstrByWidth(
                    ClientI18n.format("easyrollback.gui.create.balance_warn"), cardW - 18);
            drawCenteredString(ms, font, warn, centerX, centerY + 32, 0xFFFCA5A5);
        }

        super.render(ms, mouseX, mouseY, partialTicks);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
