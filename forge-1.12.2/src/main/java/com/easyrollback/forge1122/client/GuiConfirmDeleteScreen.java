package com.easyrollback.forge1122.client;

import com.easyrollback.core.model.BackupMetadata;
import com.easyrollback.forge1122.network.NetworkHandler;
import com.easyrollback.forge1122.network.packet.C2SDeleteBackupPacket;
import java.io.IOException;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;
import org.lwjgl.input.Keyboard;

@SideOnly(Side.CLIENT)
public class GuiConfirmDeleteScreen extends GuiScreen {

    private static final int ID_CONFIRM = 1;
    private static final int ID_CANCEL = 2;

    private final GuiRollbackPanel parentPanel;
    private final BackupMetadata targetBackup;

    public GuiConfirmDeleteScreen(GuiRollbackPanel parentPanel, BackupMetadata targetBackup) {
        this.parentPanel = parentPanel;
        this.targetBackup = targetBackup;
    }

    @Override
    public void initGui() {
        buttonList.clear();
        int centerX = width / 2;
        int centerY = height / 2;

        buttonList.add(new GuiButton(
                ID_CONFIRM, centerX - 110, centerY + 20, 105, 20,
                ClientI18n.format("easyrollback.gui.confirm_delete.btn")));
        buttonList.add(new GuiButton(
                ID_CANCEL, centerX + 5, centerY + 20, 105, 20,
                ClientI18n.format("easyrollback.gui.btn.cancel")));
    }

    @Override
    protected void actionPerformed(GuiButton button) throws IOException {
        if (button == null) {
            return;
        }
        if (button.id == ID_CONFIRM) {
            BackupThumbnailManager.INSTANCE.deleteLocalThumbnail(
                    BackupMetadata.WHOLE_WORLD_DIM_ID,
                    targetBackup.getBackupId());
            parentPanel.onDeleteDispatched();
            NetworkHandler.INSTANCE.sendToServer(new C2SDeleteBackupPacket(targetBackup.getBackupId()));
            mc.displayGuiScreen(parentPanel);
        } else if (button.id == ID_CANCEL) {
            mc.displayGuiScreen(parentPanel);
        }
    }

    @Override
    protected void keyTyped(char typedChar, int keyCode) throws IOException {
        if (keyCode == Keyboard.KEY_ESCAPE) {
            mc.displayGuiScreen(parentPanel);
            return;
        }
        super.keyTyped(typedChar, keyCode);
    }

    @Override
    public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        drawDefaultBackground();

        int centerX = width / 2;
        int centerY = height / 2;
        int cardW = Math.min(340, width - 24);
        GuiTheme.drawCard(centerX - cardW / 2, centerY - 70, cardW, 124, GuiTheme.ACCENT_RED);

        drawCenteredString(
                fontRenderer,
                ClientI18n.format("easyrollback.gui.confirm_delete.title"),
                centerX, centerY - 56, 0xFF6666);
        String tag = ClientI18n.format(
                targetBackup.isAutoBackup() ? "easyrollback.gui.tag.auto" : "easyrollback.gui.tag.manual");
        drawCenteredString(fontRenderer, tag + targetBackup.getDisplayName(), centerX, centerY - 38, 0xFFFFFF);
        drawCenteredString(
                fontRenderer,
                ClientI18n.format("easyrollback.gui.confirm_delete.time", targetBackup.getFormattedTimestamp()),
                centerX, centerY - 22, 0xAAAAAA);
        drawCenteredString(
                fontRenderer,
                ClientI18n.format("easyrollback.gui.confirm_delete.warn"),
                centerX, centerY - 4, 0xFFD080);

        super.drawScreen(mouseX, mouseY, partialTicks);
    }

    @Override
    public boolean doesGuiPauseGame() {
        return false;
    }
}
