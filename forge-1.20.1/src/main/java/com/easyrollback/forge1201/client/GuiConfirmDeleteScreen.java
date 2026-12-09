package com.easyrollback.forge1201.client;

import com.easyrollback.core.model.BackupMetadata;
import com.easyrollback.forge1201.network.NetworkHandler;
import com.easyrollback.forge1201.network.packet.C2SDeleteBackupPacket;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

public class GuiConfirmDeleteScreen extends Screen {

    private final GuiRollbackPanel parentPanel;
    private final BackupMetadata targetBackup;

    public GuiConfirmDeleteScreen(GuiRollbackPanel parentPanel, BackupMetadata targetBackup) {
        super(Component.translatable("easyrollback.gui.confirm_delete.title"));
        this.parentPanel = parentPanel;
        this.targetBackup = targetBackup;
    }

    @Override
    protected void init() {
        super.init();
        int centerX = width / 2;
        int centerY = height / 2;

        addRenderableWidget(Button.builder(
                Component.literal(ClientI18n.format("easyrollback.gui.confirm_delete.btn")),
                b -> {
                    BackupThumbnailManager.INSTANCE.deleteLocalThumbnail(
                            BackupMetadata.WHOLE_WORLD_DIM_ID, targetBackup.getBackupId());
                    parentPanel.onDeleteDispatched();
                    NetworkHandler.sendToServer(new C2SDeleteBackupPacket(targetBackup.getBackupId()));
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
        int cardW = Math.min(340, width - 24);
        GuiTheme.drawCard(g, centerX - cardW / 2, centerY - 70, cardW, 124, GuiTheme.ACCENT_RED);

        g.drawCenteredString(font, ClientI18n.format("easyrollback.gui.confirm_delete.title"),
                centerX, centerY - 56, 0xFF6666);
        String tag = ClientI18n.format(
                targetBackup.isAutoBackup() ? "easyrollback.gui.tag.auto" : "easyrollback.gui.tag.manual");
        g.drawCenteredString(font, tag + targetBackup.getDisplayName(), centerX, centerY - 38, 0xFFFFFF);
        g.drawCenteredString(font, ClientI18n.format("easyrollback.gui.confirm_delete.time",
                targetBackup.getFormattedTimestamp()), centerX, centerY - 22, 0xAAAAAA);
        g.drawCenteredString(font, ClientI18n.format("easyrollback.gui.confirm_delete.warn"),
                centerX, centerY - 4, 0xFFD080);

        super.render(g, mouseX, mouseY, partialTicks);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
