package com.easyrollback.forge1710.client;

import com.easyrollback.core.model.BackupMetadata;
import com.easyrollback.forge1710.network.NetworkHandler;
import com.easyrollback.forge1710.network.packet.C2SRenameBackupPacket;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.GuiTextField;
import org.lwjgl.input.Keyboard;

/**
 * Simple dialog screen to rename a manual backup entry.
 */
@SideOnly(Side.CLIENT)
public class GuiRenameBackupScreen extends GuiScreen {

    private static final int ID_CONFIRM = 1;
    private static final int ID_CANCEL = 2;
    private static final int MAX_NAME_LENGTH = 48;

    private final GuiRollbackPanel parentPanel;
    private final BackupMetadata targetBackup;

    private GuiTextField nameField;
    private GuiButton btnConfirm;

    public GuiRenameBackupScreen(GuiRollbackPanel parentPanel, BackupMetadata targetBackup) {
        this.parentPanel = parentPanel;
        this.targetBackup = targetBackup;
    }

    @Override
    @SuppressWarnings("unchecked")
    public void initGui() {
        Keyboard.enableRepeatEvents(true);
        buttonList.clear();

        int centerX = width / 2;
        int centerY = height / 2;

        // 1.7.10 GuiTextField constructor has 5 arguments (no id parameter).
        nameField = new GuiTextField(fontRendererObj, centerX - 110, centerY - 12, 220, 20);
        nameField.setMaxStringLength(MAX_NAME_LENGTH);
        nameField.setFocused(true);
        nameField.setText(targetBackup.getDisplayName());

        btnConfirm = new GuiButton(
                ID_CONFIRM, centerX - 110, centerY + 20, 105, 20,
                ClientI18n.format("easyrollback.gui.btn.confirm"));
        GuiButton btnCancel = new GuiButton(
                ID_CANCEL, centerX + 5, centerY + 20, 105, 20,
                ClientI18n.format("easyrollback.gui.btn.cancel"));
        buttonList.add(btnConfirm);
        buttonList.add(btnCancel);

        updateConfirmState();
    }

    @Override
    public void onGuiClosed() {
        Keyboard.enableRepeatEvents(false);
    }

    @Override
    public void updateScreen() {
        if (nameField != null) {
            nameField.updateCursorCounter();
        }
    }

    private void updateConfirmState() {
        if (btnConfirm != null && nameField != null) {
            btnConfirm.enabled = !nameField.getText().trim().isEmpty();
        }
    }

    private void submitRename() {
        String trimmed = nameField != null ? nameField.getText().trim() : "";
        if (trimmed.isEmpty()) {
            return;
        }
        NetworkHandler.INSTANCE.sendToServer(new C2SRenameBackupPacket(
                targetBackup.getDimensionId(),
                targetBackup.getBackupId(),
                trimmed));
        mc.displayGuiScreen(parentPanel);
    }

    @Override
    protected void actionPerformed(GuiButton button) {
        if (button == null) {
            return;
        }
        if (button.id == ID_CONFIRM) {
            submitRename();
        } else if (button.id == ID_CANCEL) {
            mc.displayGuiScreen(parentPanel);
        }
    }

    @Override
    protected void keyTyped(char typedChar, int keyCode) {
        if (nameField != null && nameField.textboxKeyTyped(typedChar, keyCode)) {
            updateConfirmState();
            return;
        }
        if (keyCode == Keyboard.KEY_RETURN || keyCode == Keyboard.KEY_NUMPADENTER) {
            submitRename();
            return;
        }
        if (keyCode == Keyboard.KEY_ESCAPE) {
            mc.displayGuiScreen(parentPanel);
            return;
        }
        super.keyTyped(typedChar, keyCode);
    }

    @Override
    protected void mouseClicked(int mouseX, int mouseY, int mouseButton) {
        super.mouseClicked(mouseX, mouseY, mouseButton);
        if (nameField != null) {
            nameField.mouseClicked(mouseX, mouseY, mouseButton);
        }
    }

    @Override
    public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        drawDefaultBackground();
        int cardW = Math.min(280, width - 24);
        GuiTheme.drawCard(width / 2 - cardW / 2, height / 2 - 60, cardW, 114, GuiTheme.ACCENT_BLUE);
        drawCenteredString(
                fontRendererObj,
                ClientI18n.format("easyrollback.gui.rename.title"),
                width / 2, height / 2 - 46, 0xFFFFFF);
        drawCenteredString(
                fontRendererObj,
                ClientI18n.format("easyrollback.gui.rename.original_time", targetBackup.getFormattedTimestamp()),
                width / 2,
                height / 2 - 30,
                0xAAAAAA);
        if (nameField != null) {
            nameField.drawTextBox();
        }
        super.drawScreen(mouseX, mouseY, partialTicks);
    }

    @Override
    public boolean doesGuiPauseGame() {
        return false;
    }
}
