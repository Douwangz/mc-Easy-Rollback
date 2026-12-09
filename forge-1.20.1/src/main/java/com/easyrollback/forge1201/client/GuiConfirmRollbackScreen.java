package com.easyrollback.forge1201.client;

import com.easyrollback.core.model.BackupMetadata;
import com.easyrollback.core.model.RollbackRequest;
import com.easyrollback.forge1201.network.NetworkHandler;
import com.easyrollback.forge1201.network.packet.C2SExecuteRollbackPacket;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

public class GuiConfirmRollbackScreen extends Screen {

    private final GuiRollbackPanel parentPanel;
    private final BackupMetadata targetBackup;

    public GuiConfirmRollbackScreen(GuiRollbackPanel parentPanel, BackupMetadata targetBackup) {
        super(Component.translatable("easyrollback.gui.confirm_rollback.title"));
        this.parentPanel = parentPanel;
        this.targetBackup = targetBackup;
    }

    @Override
    protected void init() {
        super.init();
        int centerX = width / 2;
        int centerY = height / 2;

        addRenderableWidget(Button.builder(
                Component.literal(ClientI18n.format("easyrollback.gui.confirm_rollback.btn")),
                b -> {
                    boolean isPartial = targetBackup.isPartialChunks();
                    RollbackRequest req = new RollbackRequest(
                            targetBackup.getBackupId(),
                            isPartial ? targetBackup.getDimensionId() : BackupMetadata.WHOLE_WORLD_DIM_ID,
                            targetBackup.getMinChunkX(),
                            targetBackup.getMaxChunkX(),
                            targetBackup.getMinChunkZ(),
                            targetBackup.getMaxChunkZ(),
                            !isPartial);
                    parentPanel.onRollbackDispatched();
                    NetworkHandler.sendToServer(new C2SExecuteRollbackPacket(req));
                    minecraft.setScreen(parentPanel);
                }).bounds(centerX - 110, centerY + 20, 105, 20).build());

        addRenderableWidget(Button.builder(
                Component.literal(ClientI18n.format("easyrollback.gui.btn.cancel")),
                b -> minecraft.setScreen(parentPanel))
                .bounds(centerX + 5, centerY + 20, 105, 20).build());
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
        int cardW = Math.min(360, width - 20);
        boolean isPartial = targetBackup.isPartialChunks();
        GuiTheme.drawCard(g, centerX - cardW / 2, centerY - 72, cardW,
                isPartial ? 138 : 126, isPartial ? GuiTheme.ACCENT_RED : GuiTheme.ACCENT_GOLD);

        g.drawCenteredString(font, ClientI18n.format(isPartial
                ? "easyrollback.gui.confirm_rollback.title_partial"
                : "easyrollback.gui.confirm_rollback.title"), centerX, centerY - 58, 0xFFAA55);
        g.drawCenteredString(font, ClientI18n.format("easyrollback.gui.confirm_rollback.target",
                targetBackup.getDisplayName()), centerX, centerY - 40, 0xFFFFFF);
        String metaLine = isPartial
                ? ClientI18n.format("easyrollback.gui.confirm_rollback.meta_partial",
                        Integer.valueOf(targetBackup.getDimensionId()),
                        Integer.valueOf(targetBackup.getChunkWidth()),
                        Integer.valueOf(targetBackup.getChunkDepth()),
                        targetBackup.getFormattedTimestamp())
                : ClientI18n.format("easyrollback.gui.confirm_rollback.meta",
                        targetBackup.getFormattedTimestamp(),
                        Integer.valueOf(targetBackup.getCoveredMcaFiles().size()));
        g.drawCenteredString(font, metaLine, centerX, centerY - 24, 0xAAAAAA);

        String warnLine = font.plainSubstrByWidth(ClientI18n.format(isPartial
                ? "easyrollback.gui.confirm_rollback.warn_partial"
                : "easyrollback.gui.confirm_rollback.warn"), cardW - 18);
        g.drawCenteredString(font, warnLine, centerX, centerY - 6, isPartial ? 0xFFFCA5A5 : 0xFFD080);

        super.render(g, mouseX, mouseY, partialTicks);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
