package com.easyrollback.forge1710.client;

import com.easyrollback.core.model.BackupMetadata;
import com.easyrollback.forge1710.network.NetworkHandler;
import com.easyrollback.forge1710.network.packet.C2SBatchDeleteBackupsPacket;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import org.lwjgl.input.Keyboard;

/**
 * Confirmation dialog before permanently batch-deleting multiple backup snapshots.
 */
@SideOnly(Side.CLIENT)
public class GuiConfirmBatchDeleteScreen extends GuiScreen {

    private static final int ID_CONFIRM = 1;
    private static final int ID_CANCEL = 2;

    private final GuiRollbackPanel parentPanel;
    private final List<BackupMetadata> targets;

    public GuiConfirmBatchDeleteScreen(GuiRollbackPanel parentPanel, List<BackupMetadata> targets) {
        this.parentPanel = parentPanel;
        this.targets = new ArrayList<BackupMetadata>(targets);
    }

    @Override
    @SuppressWarnings("unchecked")
    public void initGui() {
        buttonList.clear();
        int centerX = width / 2;
        int centerY = height / 2;

        buttonList.add(new GuiButton(
                ID_CONFIRM, centerX - 110, centerY + 34, 105, 20,
                ClientI18n.format("easyrollback.gui.confirm_batch.btn")));
        buttonList.add(new GuiButton(
                ID_CANCEL, centerX + 5, centerY + 34, 105, 20,
                ClientI18n.format("easyrollback.gui.btn.cancel")));
    }

    @Override
    protected void actionPerformed(GuiButton button) {
        if (button == null) {
            return;
        }
        if (button.id == ID_CONFIRM) {
            List<String> ids = new ArrayList<String>(targets.size());
            for (BackupMetadata meta : targets) {
                ids.add(meta.getBackupId());
                BackupThumbnailManager.INSTANCE.deleteLocalThumbnail(
                        BackupMetadata.WHOLE_WORLD_DIM_ID,
                        meta.getBackupId());
            }
            parentPanel.onBatchDeleteDispatched(ids.size());
            NetworkHandler.INSTANCE.sendToServer(new C2SBatchDeleteBackupsPacket(ids));
            mc.displayGuiScreen(parentPanel);
        } else if (button.id == ID_CANCEL) {
            mc.displayGuiScreen(parentPanel);
        }
    }

    @Override
    protected void keyTyped(char typedChar, int keyCode) {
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
        GuiTheme.drawCard(centerX - cardW / 2, centerY - 78, cardW, 144, GuiTheme.ACCENT_RED);

        drawCenteredString(
                fontRendererObj,
                ClientI18n.format("easyrollback.gui.confirm_batch.title", Integer.valueOf(targets.size())),
                centerX,
                centerY - 64,
                0xFF6666);

        int previewCount = Math.min(3, targets.size());
        for (int i = 0; i < previewCount; i++) {
            BackupMetadata meta = targets.get(i);
            String tag = ClientI18n.format(
                    meta.isAutoBackup() ? "easyrollback.gui.tag.auto" : "easyrollback.gui.tag.manual");
            String label = tag + meta.getDisplayName();
            drawCenteredString(
                    fontRendererObj,
                    fontRendererObj.trimStringToWidth(label, 260),
                    centerX,
                    centerY - 46 + i * 12,
                    0xFFFFFF);
        }
        if (targets.size() > 3) {
            drawCenteredString(
                    fontRendererObj,
                    ClientI18n.format("easyrollback.gui.confirm_batch.more", Integer.valueOf(targets.size() - 3)),
                    centerX,
                    centerY - 10,
                    0xAAAAAA);
        }

        drawCenteredString(
                fontRendererObj,
                ClientI18n.format("easyrollback.gui.confirm_batch.warn"),
                centerX,
                centerY + 12,
                0xFFD080);

        super.drawScreen(mouseX, mouseY, partialTicks);
    }

    @Override
    public boolean doesGuiPauseGame() {
        return false;
    }
}
