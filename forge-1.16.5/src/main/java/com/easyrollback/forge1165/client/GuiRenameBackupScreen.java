package com.easyrollback.forge1165.client;

import com.easyrollback.core.model.BackupMetadata;
import com.easyrollback.forge1165.network.NetworkHandler;
import com.easyrollback.forge1165.network.packet.C2SRenameBackupPacket;
import com.mojang.blaze3d.matrix.MatrixStack;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.client.gui.widget.button.Button;
import net.minecraft.util.text.StringTextComponent;
import net.minecraft.util.text.TranslationTextComponent;
import org.lwjgl.glfw.GLFW;

public class GuiRenameBackupScreen extends Screen {

    private static final int MAX_NAME_LENGTH = 48;

    private final GuiRollbackPanel parentPanel;
    private final BackupMetadata targetBackup;

    private TextFieldWidget nameField;
    private Button btnConfirm;

    public GuiRenameBackupScreen(GuiRollbackPanel parentPanel, BackupMetadata targetBackup) {
        super(new TranslationTextComponent("easyrollback.gui.rename.title"));
        this.parentPanel = parentPanel;
        this.targetBackup = targetBackup;
    }

    @Override
    protected void init() {
        super.init();
        minecraft.keyboardHandler.setSendRepeatsToGui(true);

        int centerX = width / 2;
        int centerY = height / 2;

        nameField = new TextFieldWidget(font, centerX - 110, centerY - 12, 220, 20, new StringTextComponent(""));
        nameField.setMaxLength(MAX_NAME_LENGTH);
        nameField.setValue(targetBackup.getDisplayName());
        nameField.setResponder(s -> updateConfirmState());
        addWidget(nameField);
        setInitialFocus(nameField);

        btnConfirm = addButton(new Button(
                centerX - 110, centerY + 20, 105, 20,
                new StringTextComponent(ClientI18n.format("easyrollback.gui.btn.confirm")),
                b -> submitRename()));
        addButton(new Button(
                centerX + 5, centerY + 20, 105, 20,
                new StringTextComponent(ClientI18n.format("easyrollback.gui.btn.cancel")),
                b -> minecraft.setScreen(parentPanel)));

        updateConfirmState();
    }

    @Override
    public void onClose() {
        minecraft.keyboardHandler.setSendRepeatsToGui(false);
        super.onClose();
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
    public void render(MatrixStack ms, int mouseX, int mouseY, float partialTicks) {
        renderBackground(ms);
        int cardW = Math.min(280, width - 24);
        GuiTheme.drawCard(ms, width / 2 - cardW / 2, height / 2 - 60, cardW, 114, GuiTheme.ACCENT_BLUE);
        drawCenteredString(ms, font, ClientI18n.format("easyrollback.gui.rename.title"),
                width / 2, height / 2 - 46, 0xFFFFFF);
        drawCenteredString(ms, font, ClientI18n.format("easyrollback.gui.rename.original_time",
                targetBackup.getFormattedTimestamp()), width / 2, height / 2 - 30, 0xAAAAAA);
        if (nameField != null) {
            nameField.render(ms, mouseX, mouseY, partialTicks);
        }
        super.render(ms, mouseX, mouseY, partialTicks);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
