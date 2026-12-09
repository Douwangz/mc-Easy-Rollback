package com.easyrollback.forge1710.client;

import com.easyrollback.core.model.BackupMetadata;
import com.easyrollback.core.model.RollbackRequest;
import com.easyrollback.forge1710.network.NetworkHandler;
import com.easyrollback.forge1710.network.packet.C2SExecuteRollbackPacket;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import org.lwjgl.input.Keyboard;

/**
 * Confirmation dialog before executing a whole-world hot rollback (all dimensions + player inventories).
 */
@SideOnly(Side.CLIENT)
public class GuiConfirmRollbackScreen extends GuiScreen {

    private static final int ID_CONFIRM = 1;
    private static final int ID_CANCEL = 2;

    private final GuiRollbackPanel parentPanel;
    private final BackupMetadata targetBackup;

    public GuiConfirmRollbackScreen(GuiRollbackPanel parentPanel, BackupMetadata targetBackup) {
        this.parentPanel = parentPanel;
        this.targetBackup = targetBackup;
    }

    @Override
    @SuppressWarnings("unchecked")
    public void initGui() {
        buttonList.clear();
        int centerX = width / 2;
        int centerY = height / 2;

        buttonList.add(new GuiButton(
                ID_CONFIRM, centerX - 110, centerY + 20, 105, 20,
                ClientI18n.format("easyrollback.gui.confirm_rollback.btn")));
        buttonList.add(new GuiButton(
                ID_CANCEL, centerX + 5, centerY + 20, 105, 20,
                ClientI18n.format("easyrollback.gui.btn.cancel")));
    }

    @Override
    protected void actionPerformed(GuiButton button) {
        if (button == null) {
            return;
        }
        if (button.id == ID_CONFIRM) {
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
            NetworkHandler.INSTANCE.sendToServer(new C2SExecuteRollbackPacket(req));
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
        int cardW = Math.min(360, width - 20);
        boolean isPartial = targetBackup.isPartialChunks();
        GuiTheme.drawCard(
                centerX - cardW / 2,
                centerY - 72,
                cardW,
                isPartial ? 138 : 126,
                isPartial ? GuiTheme.ACCENT_RED : GuiTheme.ACCENT_GOLD);

        drawCenteredString(
                fontRendererObj,
                ClientI18n.format(isPartial
                        ? "easyrollback.gui.confirm_rollback.title_partial"
                        : "easyrollback.gui.confirm_rollback.title"),
                centerX, centerY - 58, 0xFFAA55);
        drawCenteredString(
                fontRendererObj,
                ClientI18n.format("easyrollback.gui.confirm_rollback.target", targetBackup.getDisplayName()),
                centerX, centerY - 40, 0xFFFFFF);
        String metaLine = isPartial
                ? ClientI18n.format(
                        "easyrollback.gui.confirm_rollback.meta_partial",
                        Integer.valueOf(targetBackup.getDimensionId()),
                        Integer.valueOf(targetBackup.getChunkWidth()),
                        Integer.valueOf(targetBackup.getChunkDepth()),
                        targetBackup.getFormattedTimestamp())
                : ClientI18n.format(
                        "easyrollback.gui.confirm_rollback.meta",
                        targetBackup.getFormattedTimestamp(),
                        Integer.valueOf(targetBackup.getCoveredMcaFiles().size()));
        drawCenteredString(fontRendererObj, metaLine, centerX, centerY - 24, 0xAAAAAA);

        String warnLine = fontRendererObj.trimStringToWidth(
                ClientI18n.format(isPartial
                        ? "easyrollback.gui.confirm_rollback.warn_partial"
                        : "easyrollback.gui.confirm_rollback.warn"),
                cardW - 18);
        drawCenteredString(
                fontRendererObj,
                warnLine,
                centerX, centerY - 6, isPartial ? 0xFFFCA5A5 : 0xFFD080);

        super.drawScreen(mouseX, mouseY, partialTicks);
    }

    @Override
    public boolean doesGuiPauseGame() {
        return false;
    }
}
