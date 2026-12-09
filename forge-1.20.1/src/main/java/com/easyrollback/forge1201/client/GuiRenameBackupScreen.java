package com.easyrollback.forge1201.client;

import com.easyrollback.core.model.BackupMetadata;
import com.easyrollback.forge1201.network.NetworkHandler;
import com.easyrollback.forge1201.network.packet.C2SRenameBackupPacket;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

public class GuiRenameBackupScreen extends Screen {

    private static final int MAX_NAME_LENGTH = 48;

    private final GuiRollbackPanel parentPanel;
    private final BackupMetadata targetBackup;

    private EditBox nameField;
    private Button btnConfirm;

    public GuiRenameBackupScreen(GuiRollbackPanel parentPanel, BackupMetadata targetBackup) {
        super(Component.translatable("easyrollback.gui.rename.title"));
        this.parentPanel = parentPanel;
        this.targetBackup = targetBackup;
    }

    @Override
    protected void init() {
        super.init();
        int centerX = width / 2;
        int centerY = height / 2;

        nameField = new EditBox(font, centerX - 110, centerY - 12, 220, 20, Component.empty());
        nameField.setMaxLength(MAX_NAME_LENGTH);
        nameField.setValue(targetBackup.getDisplayName());
        nameField.setResponder(s -> updateConfirmState());
        addWidget(nameField);
        setInitialFocus(nameField);

        btnConfirm = addRenderableWidget(Button.builder(
                Component.literal(ClientI18n.format("easyrollback.gui.btn.confirm")),
                b -> submitRename())
                .bounds(centerX - 110, centerY + 20, 105, 20).build());

        addRenderableWidget(Button.builder(
                Component.literal(ClientI18n.format("easyrollback.gui.btn.cancel")),
                b -> minecraft.setScreen(parentPanel))
                .bounds(centerX + 5, centerY + 20, 105, 20).build());

        updateConfirmState();
    }

    @Override
    public void tick() {
        if (nameField != null) {
            nameField.tick();
        }
    }

    private void updateConfirmState() {
        if (btnConfirm != null && nameField != null) {
            btnConfirm.active = !nameField.getValue().trim().isEmpty();
        }
    }

    private void submitRename() {
        String trimmed = nameField != null ? nameField.getValue().trim() : "";
        if (trimmed.isEmpty()) {
            return;
        }
        NetworkHandler.sendToServer(new C2SRenameBackupPacket(
                targetBackup.getDimensionId(), targetBackup.getBackupId(), trimmed));
        minecraft.setScreen(parentPanel);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
            submitRename();
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
            minecraft.setScreen(parentPanel);
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTicks) {
        renderBackground(g);
        int cardW = Math.min(280, width - 24);
        GuiTheme.drawCard(g, width / 2 - cardW / 2, height / 2 - 60, cardW, 114, GuiTheme.ACCENT_BLUE);
        g.drawCenteredString(font, ClientI18n.format("easyrollback.gui.rename.title"),
                width / 2, height / 2 - 46, 0xFFFFFF);
        g.drawCenteredString(font, ClientI18n.format("easyrollback.gui.rename.original_time",
                targetBackup.getFormattedTimestamp()), width / 2, height / 2 - 30, 0xAAAAAA);
        if (nameField != null) {
            nameField.render(g, mouseX, mouseY, partialTicks);
        }
        super.render(g, mouseX, mouseY, partialTicks);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
