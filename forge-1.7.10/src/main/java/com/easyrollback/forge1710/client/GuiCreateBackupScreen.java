package com.easyrollback.forge1710.client;

import com.easyrollback.core.model.BackupMetadata;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import org.lwjgl.input.Keyboard;

/**
 * Dialog allowing players to choose between Whole-World Backup (default, balanced)
 * and Partial-Chunk Backup (around player), with a clear game-balance warning.
 */
@SideOnly(Side.CLIENT)
public class GuiCreateBackupScreen extends GuiScreen {

    private static final int ID_TOGGLE_MODE = 1;
    private static final int ID_CYCLE_RADIUS = 2;
    private static final int ID_CONFIRM = 3;
    private static final int ID_CANCEL = 4;

    private final GuiRollbackPanel parentPanel;

    private boolean partialMode = false;
    // 0 = 3x3 (r=1), 1 = 5x5 (r=2), 2 = 9x9 (r=4)
    private int radiusIndex = 0;

    private GuiButton btnToggleMode;
    private GuiButton btnCycleRadius;

    public GuiCreateBackupScreen(GuiRollbackPanel parentPanel) {
        this.parentPanel = parentPanel;
    }

    @Override
    @SuppressWarnings("unchecked")
    public void initGui() {
        buttonList.clear();
        int centerX = width / 2;
        int centerY = height / 2;

        btnToggleMode = new GuiButton(ID_TOGGLE_MODE, centerX - 115, centerY - 24, 230, 20, "");
        btnCycleRadius = new GuiButton(ID_CYCLE_RADIUS, centerX - 115, centerY + 2, 230, 20, "");
        GuiButton btnConfirm = new GuiButton(
                ID_CONFIRM, centerX - 115, centerY + 54, 110, 20,
                ClientI18n.format("easyrollback.gui.create.confirm"));
        GuiButton btnCancel = new GuiButton(
                ID_CANCEL, centerX + 5, centerY + 54, 110, 20,
                ClientI18n.format("easyrollback.gui.btn.cancel"));

        buttonList.add(btnToggleMode);
        buttonList.add(btnCycleRadius);
        buttonList.add(btnConfirm);
        buttonList.add(btnCancel);

        refreshButtons();
    }

    private void refreshButtons() {
        if (btnToggleMode != null) {
            btnToggleMode.displayString = ClientI18n.format(
                    partialMode ? "easyrollback.gui.create.mode_partial" : "easyrollback.gui.create.mode_whole");
        }
        if (btnCycleRadius != null) {
            btnCycleRadius.visible = partialMode;
            int size = getRadius() * 2 + 1;
            btnCycleRadius.displayString = ClientI18n.format(
                    "easyrollback.gui.create.radius",
                    Integer.valueOf(size),
                    Integer.valueOf(size),
                    Integer.valueOf(getRadius()));
        }
    }

    private int getRadius() {
        if (radiusIndex == 1) {
            return 2;
        }
        if (radiusIndex == 2) {
            return 4;
        }
        return 1;
    }

    @Override
    protected void actionPerformed(GuiButton button) {
        if (button == null) {
            return;
        }
        if (button.id == ID_TOGGLE_MODE) {
            partialMode = !partialMode;
            refreshButtons();
        } else if (button.id == ID_CYCLE_RADIUS) {
            radiusIndex = (radiusIndex + 1) % 3;
            refreshButtons();
        } else if (button.id == ID_CONFIRM) {
            if (partialMode && mc != null && mc.thePlayer != null && mc.theWorld != null) {
                int dimId = mc.theWorld.provider.dimensionId;
                int cx = mc.thePlayer.chunkCoordX;
                int cz = mc.thePlayer.chunkCoordZ;
                int r = getRadius();
                parentPanel.dispatchManualBackup(true, dimId, cx - r, cx + r, cz - r, cz + r);
            } else {
                parentPanel.dispatchManualBackup(false, BackupMetadata.WHOLE_WORLD_DIM_ID, 0, 0, 0, 0);
            }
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
        int cardW = Math.min(350, width - 20);
        GuiTheme.drawCard(
                centerX - cardW / 2,
                centerY - 72,
                cardW,
                158,
                partialMode ? GuiTheme.ACCENT_GOLD : GuiTheme.ACCENT_BLUE);

        drawCenteredString(
                fontRendererObj,
                ClientI18n.format("easyrollback.gui.create.title"),
                centerX,
                centerY - 56,
                0xFFFFFFFF);

        String subDesc = partialMode
                ? ClientI18n.format("easyrollback.gui.create.desc_partial")
                : ClientI18n.format("easyrollback.gui.create.desc_whole");
        drawCenteredString(fontRendererObj, subDesc, centerX, centerY - 40, 0xFF94A3B8);

        if (partialMode) {
            String warn = fontRendererObj.trimStringToWidth(
                    ClientI18n.format("easyrollback.gui.create.balance_warn"),
                    cardW - 18);
            drawCenteredString(fontRendererObj, warn, centerX, centerY + 32, 0xFFFCA5A5);
        }

        super.drawScreen(mouseX, mouseY, partialTicks);
    }

    @Override
    public boolean doesGuiPauseGame() {
        return false;
    }
}
