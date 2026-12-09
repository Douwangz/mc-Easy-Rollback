package com.easyrollback.forge1201.client;

import com.easyrollback.core.model.BackupMetadata;
import com.easyrollback.forge1201.network.NetworkHandler;
import com.easyrollback.forge1201.network.packet.C2SBatchDeleteBackupsPacket;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

public class GuiConfirmBatchDeleteScreen extends Screen {

    private final GuiRollbackPanel parentPanel;
    private final List<BackupMetadata> targets;

    public GuiConfirmBatchDeleteScreen(GuiRollbackPanel parentPanel, List<BackupMetadata> targets) {
        super(Component.translatable("easyrollback.gui.confirm_batch.title"));
        this.parentPanel = parentPanel;
        this.targets = new ArrayList<BackupMetadata>(targets);
    }

    @Override
    protected void init() {
        super.init();
        int centerX = width / 2;
        int centerY = height / 2;

        addRenderableWidget(Button.builder(
                Component.literal(ClientI18n.format("easyrollback.gui.confirm_batch.btn")),
                b -> {
                    List<String> ids = new ArrayList<String>(targets.size());
                    for (BackupMetadata meta : targets) {
                        ids.add(meta.getBackupId());
                        BackupThumbnailManager.INSTANCE.deleteLocalThumbnail(
                                BackupMetadata.WHOLE_WORLD_DIM_ID, meta.getBackupId());
                    }
                    parentPanel.onBatchDeleteDispatched(ids.size());
                    NetworkHandler.sendToServer(new C2SBatchDeleteBackupsPacket(ids));
                    minecraft.setScreen(parentPanel);
                }).bounds(centerX - 110, centerY + 34, 105, 20).build());

        addRenderableWidget(Button.builder(
                Component.literal(ClientI18n.format("easyrollback.gui.btn.cancel")),
                b -> minecraft.setScreen(parentPanel))
                .bounds(centerX + 5, centerY + 34, 105, 20).build());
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
        GuiTheme.drawCard(g, centerX - cardW / 2, centerY - 78, cardW, 144, GuiTheme.ACCENT_RED);

        g.drawCenteredString(font,
                ClientI18n.format("easyrollback.gui.confirm_batch.title", Integer.valueOf(targets.size())),
                centerX, centerY - 64, 0xFF6666);

        int previewCount = Math.min(3, targets.size());
        for (int i = 0; i < previewCount; i++) {
            BackupMetadata meta = targets.get(i);
            String tag = ClientI18n.format(
                    meta.isAutoBackup() ? "easyrollback.gui.tag.auto" : "easyrollback.gui.tag.manual");
            g.drawCenteredString(font, font.plainSubstrByWidth(tag + meta.getDisplayName(), 260),
                    centerX, centerY - 46 + i * 12, 0xFFFFFF);
        }
        if (targets.size() > 3) {
            g.drawCenteredString(font,
                    ClientI18n.format("easyrollback.gui.confirm_batch.more", Integer.valueOf(targets.size() - 3)),
                    centerX, centerY - 10, 0xAAAAAA);
        }
        g.drawCenteredString(font, ClientI18n.format("easyrollback.gui.confirm_batch.warn"),
                centerX, centerY + 12, 0xFFD080);

        super.render(g, mouseX, mouseY, partialTicks);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
