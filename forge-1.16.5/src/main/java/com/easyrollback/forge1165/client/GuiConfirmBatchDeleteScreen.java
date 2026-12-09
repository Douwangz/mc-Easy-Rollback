package com.easyrollback.forge1165.client;

import com.easyrollback.core.model.BackupMetadata;
import com.easyrollback.forge1165.network.NetworkHandler;
import com.easyrollback.forge1165.network.packet.C2SBatchDeleteBackupsPacket;
import com.mojang.blaze3d.matrix.MatrixStack;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.button.Button;
import net.minecraft.util.text.StringTextComponent;
import net.minecraft.util.text.TranslationTextComponent;
import org.lwjgl.glfw.GLFW;

public class GuiConfirmBatchDeleteScreen extends Screen {

    private final GuiRollbackPanel parentPanel;
    private final List<BackupMetadata> targets;

    public GuiConfirmBatchDeleteScreen(GuiRollbackPanel parentPanel, List<BackupMetadata> targets) {
        super(new TranslationTextComponent("easyrollback.gui.confirm_batch.title"));
        this.parentPanel = parentPanel;
        this.targets = new ArrayList<BackupMetadata>(targets);
    }

    @Override
    protected void init() {
        super.init();
        int centerX = width / 2;
        int centerY = height / 2;

        addButton(new Button(
                centerX - 110, centerY + 34, 105, 20,
                new StringTextComponent(ClientI18n.format("easyrollback.gui.confirm_batch.btn")),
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
                }));
        addButton(new Button(
                centerX + 5, centerY + 34, 105, 20,
                new StringTextComponent(ClientI18n.format("easyrollback.gui.btn.cancel")),
                b -> minecraft.setScreen(parentPanel)));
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
        int cardW = Math.min(340, width - 24);
        GuiTheme.drawCard(ms, centerX - cardW / 2, centerY - 78, cardW, 144, GuiTheme.ACCENT_RED);

        drawCenteredString(ms, font,
                ClientI18n.format("easyrollback.gui.confirm_batch.title", Integer.valueOf(targets.size())),
                centerX, centerY - 64, 0xFF6666);

        int previewCount = Math.min(3, targets.size());
        for (int i = 0; i < previewCount; i++) {
            BackupMetadata meta = targets.get(i);
            String tag = ClientI18n.format(
                    meta.isAutoBackup() ? "easyrollback.gui.tag.auto" : "easyrollback.gui.tag.manual");
            drawCenteredString(ms, font, font.plainSubstrByWidth(tag + meta.getDisplayName(), 260),
                    centerX, centerY - 46 + i * 12, 0xFFFFFF);
        }
        if (targets.size() > 3) {
            drawCenteredString(ms, font,
                    ClientI18n.format("easyrollback.gui.confirm_batch.more", Integer.valueOf(targets.size() - 3)),
                    centerX, centerY - 10, 0xAAAAAA);
        }
        drawCenteredString(ms, font, ClientI18n.format("easyrollback.gui.confirm_batch.warn"),
                centerX, centerY + 12, 0xFFD080);

        super.render(ms, mouseX, mouseY, partialTicks);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
