package com.easyrollback.forge1710.client;

import com.easyrollback.core.gui.RollbackPanelController;
import com.easyrollback.core.i18n.LangText;
import com.easyrollback.core.model.BackupMetadata;
import com.easyrollback.core.model.RollbackResult;
import com.easyrollback.forge1710.network.NetworkHandler;
import com.easyrollback.forge1710.network.packet.C2SManualBackupPacket;
import com.easyrollback.forge1710.network.packet.C2SRequestBackupListPacket;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.util.ResourceLocation;
import org.lwjgl.input.Mouse;
import org.lwjgl.opengl.GL11;

/**
 * In-game whole-world backup and rollback management panel with separate Manual/Auto tabs,
 * polished dark slate-glass cards, scrollbar, responsive sizing, and inline per-row actions.
 */
@SideOnly(Side.CLIENT)
public class GuiRollbackPanel extends GuiScreen {

    private static final int ID_MANUAL_BACKUP = 1;
    private static final int ID_REFRESH_LIST = 2;
    private static final int ID_AUTO_SETTINGS = 4;
    private static final int ID_BACK = 5;
    private static final int ID_TAB_MANUAL = 6;
    private static final int ID_TAB_AUTO = 7;
    private static final int ID_PERMISSIONS = 8;
    private static final int ID_BATCH_MODE = 9;
    private static final int ID_BATCH_SELECT_ALL = 10;
    private static final int ID_BATCH_CONFIRM = 11;

    private static final int ROW_HEIGHT = 38;
    private static final int THUMB_SIZE = 32;
    private static final int ACTION_BTN_H = 16;
    private static final int ACTION_GAP = 3;
    private static final int ROLLBACK_BTN_W = 34;
    private static final int RENAME_BTN_W = 42;
    private static final int DELETE_BTN_W = 34;
    private static final int CHECKBOX_BTN_W = 52;

    private final GuiScreen parentScreen;
    private final RollbackPanelController controller = new RollbackPanelController();
    private List<BackupMetadata> allServerBackups = Collections.emptyList();
    private boolean showingAutoTab = false;
    private boolean batchDeleteMode = false;
    private final Set<String> batchSelectedIds = new LinkedHashSet<String>();

    private GuiButton btnManualBackup;
    private GuiButton btnRefreshList;
    private GuiButton btnAutoSettings;
    private GuiButton btnPermissions;
    private GuiButton btnBatchMode;
    private GuiButton btnBatchSelectAll;
    private GuiButton btnBatchConfirm;
    private GuiButton btnBack;
    private GuiButton btnTabManual;
    private GuiButton btnTabAuto;

    private int sidebarX;
    private int sidebarW;
    private int listLeft;
    private int listTop;
    private int listWidth;
    private int listHeight;
    private int visibleRows;
    private boolean awaitingNewManualBackup = false;

    public GuiRollbackPanel(GuiScreen parentScreen) {
        this.parentScreen = parentScreen;
    }

    @Override
    @SuppressWarnings("unchecked")
    public void initGui() {
        buttonList.clear();

        int leftColumnX = 14;
        int buttonW = Math.min(106, Math.max(82, width / 4));
        int buttonH = 20;
        int topY = 40;

        sidebarX = leftColumnX - 4;
        sidebarW = buttonW + 8;

        btnManualBackup = new GuiButton(
                ID_MANUAL_BACKUP, leftColumnX, topY, buttonW, buttonH,
                ClientI18n.format("easyrollback.gui.btn.manual_backup"));
        btnRefreshList = new GuiButton(
                ID_REFRESH_LIST, leftColumnX, topY + 26, buttonW, buttonH,
                ClientI18n.format("easyrollback.gui.btn.refresh"));
        btnAutoSettings = new GuiButton(
                ID_AUTO_SETTINGS, leftColumnX, topY + 52, buttonW, buttonH,
                ClientI18n.format("easyrollback.gui.btn.auto_settings"));
        btnPermissions = new GuiButton(
                ID_PERMISSIONS, leftColumnX, topY + 78, buttonW, buttonH,
                ClientI18n.format("easyrollback.gui.btn.permissions"));
        btnBack = new GuiButton(
                ID_BACK, leftColumnX, height - 28, buttonW, buttonH,
                ClientI18n.format("easyrollback.gui.btn.back"));

        buttonList.add(btnManualBackup);
        buttonList.add(btnRefreshList);
        buttonList.add(btnAutoSettings);
        buttonList.add(btnPermissions);
        buttonList.add(btnBack);

        listLeft = sidebarX + sidebarW + 10;
        listTop = 64;
        listWidth = Math.max(200, width - listLeft - 14);
        listHeight = Math.max(ROW_HEIGHT * 2, height - 114);
        visibleRows = Math.max(1, listHeight / ROW_HEIGHT);

        int tabW = Math.max(80, (listWidth - 6) / 2);
        btnTabManual = new GuiButton(
                ID_TAB_MANUAL, listLeft, 40, tabW, 20,
                ClientI18n.format("easyrollback.gui.btn.tab_manual"));
        btnTabAuto = new GuiButton(
                ID_TAB_AUTO, listLeft + tabW + 6, 40, tabW, 20,
                ClientI18n.format("easyrollback.gui.btn.tab_auto"));
        buttonList.add(btnTabManual);
        buttonList.add(btnTabAuto);

        int bottomY = height - 28;
        int rightEdge = listLeft + listWidth;
        btnBatchMode = new GuiButton(ID_BATCH_MODE, rightEdge - 78, bottomY, 78, 20, "");
        btnBatchConfirm = new GuiButton(ID_BATCH_CONFIRM, rightEdge - 66 - 4 - 88, bottomY, 88, 20, "");
        btnBatchSelectAll = new GuiButton(ID_BATCH_SELECT_ALL, rightEdge - 66 - 4 - 88 - 4 - 72, bottomY, 72, 20, "");
        buttonList.add(btnBatchSelectAll);
        buttonList.add(btnBatchConfirm);
        buttonList.add(btnBatchMode);

        updateButtonStates();
        requestBackupList();
    }

    private void requestBackupList() {
        controller.markLoading(LangText.of("easyrollback.status.requesting_list"));
        updateButtonStates();
        NetworkHandler.INSTANCE.sendToServer(
                new C2SRequestBackupListPacket(BackupMetadata.WHOLE_WORLD_DIM_ID, false));
    }

    private void applyTabFilter() {
        List<BackupMetadata> filtered = new ArrayList<BackupMetadata>();
        for (BackupMetadata meta : allServerBackups) {
            if (meta.isAutoBackup() == showingAutoTab) {
                filtered.add(meta);
            }
        }
        controller.onBackupsUpdated(filtered);
        if (filtered.isEmpty()) {
            controller.setStatusMessage(LangText.of(
                    showingAutoTab ? "easyrollback.status.empty_auto" : "easyrollback.status.empty_manual"));
        } else {
            controller.setStatusMessage(LangText.of(
                    showingAutoTab ? "easyrollback.status.tab_count_auto" : "easyrollback.status.tab_count_manual",
                    Integer.valueOf(filtered.size())));
        }
        updateButtonStates();
    }

    private void updateButtonStates() {
        boolean loading = controller.isLoading();
        if (btnTabManual != null) {
            btnTabManual.enabled = !loading && showingAutoTab;
            btnTabManual.displayString = ClientI18n.format(
                    !showingAutoTab ? "easyrollback.gui.btn.tab_manual_active" : "easyrollback.gui.btn.tab_manual");
        }
        if (btnTabAuto != null) {
            btnTabAuto.enabled = !loading && !showingAutoTab;
            btnTabAuto.displayString = ClientI18n.format(
                    showingAutoTab ? "easyrollback.gui.btn.tab_auto_active" : "easyrollback.gui.btn.tab_auto");
        }
        if (btnManualBackup != null) {
            btnManualBackup.enabled = !loading;
        }
        if (btnRefreshList != null) {
            btnRefreshList.enabled = !loading;
        }

        int rightEdge = listLeft + listWidth;
        if (btnBatchMode != null) {
            btnBatchMode.enabled = !loading;
            if (batchDeleteMode) {
                btnBatchMode.width = 66;
                btnBatchMode.xPosition = rightEdge - 66;
                btnBatchMode.displayString = ClientI18n.format("easyrollback.gui.btn.batch_exit");
            } else {
                btnBatchMode.width = 78;
                btnBatchMode.xPosition = rightEdge - 78;
                btnBatchMode.displayString = ClientI18n.format("easyrollback.gui.btn.batch_mode");
            }
        }
        if (btnBatchSelectAll != null) {
            btnBatchSelectAll.visible = batchDeleteMode;
            List<BackupMetadata> visible = controller.getBackups();
            boolean allSelected = !visible.isEmpty() && batchSelectedIds.size() >= visible.size();
            btnBatchSelectAll.enabled = !loading && !visible.isEmpty();
            btnBatchSelectAll.displayString = ClientI18n.format(
                    allSelected ? "easyrollback.gui.btn.batch_deselect_all" : "easyrollback.gui.btn.batch_select_all");
        }
        if (btnBatchConfirm != null) {
            btnBatchConfirm.visible = batchDeleteMode;
            btnBatchConfirm.enabled = !loading && !batchSelectedIds.isEmpty();
            btnBatchConfirm.displayString = ClientI18n.format(
                    "easyrollback.gui.btn.batch_delete_n",
                    Integer.valueOf(batchSelectedIds.size()));
        }
    }

    public void onBackupListReceived(int dimensionId, List<BackupMetadata> backups) {
        this.allServerBackups = backups != null ? backups : Collections.<BackupMetadata>emptyList();
        if (awaitingNewManualBackup) {
            awaitingNewManualBackup = false;
            for (BackupMetadata meta : this.allServerBackups) {
                if (!meta.isAutoBackup()) {
                    BackupThumbnailManager.INSTANCE.bindPendingThumbnail(
                            BackupMetadata.WHOLE_WORLD_DIM_ID,
                            meta.getBackupId());
                    break;
                }
            }
        }
        applyTabFilter();
    }

    public void onRollbackResultReceived(RollbackResult result) {
        if (result != null && !result.isSuccess()) {
            awaitingNewManualBackup = false;
        }
        controller.onRollbackResult(result);
        updateButtonStates();
    }

    public void onRollbackDispatched() {
        controller.markLoading(LangText.of("easyrollback.status.rollback_dispatching"));
        updateButtonStates();
    }

    public void onDeleteDispatched() {
        controller.markLoading(LangText.of("easyrollback.status.deleting"));
        updateButtonStates();
    }

    public void onBatchDeleteDispatched(int count) {
        batchSelectedIds.clear();
        batchDeleteMode = false;
        controller.markLoading(LangText.of("easyrollback.status.batch_deleting", Integer.valueOf(count)));
        updateButtonStates();
    }

    public void dispatchManualBackup(
            final boolean partialChunks,
            final int dimId,
            final int minCx,
            final int maxCx,
            final int minCz,
            final int maxCz) {
        showingAutoTab = false;
        batchDeleteMode = false;
        batchSelectedIds.clear();
        controller.markLoading(LangText.of("easyrollback.status.capturing_backup"));
        updateButtonStates();
        awaitingNewManualBackup = true;
        BackupThumbnailManager.INSTANCE.requestCapture(new Runnable() {
            @Override
            public void run() {
                if (partialChunks) {
                    NetworkHandler.INSTANCE.sendToServer(
                            new C2SManualBackupPacket(dimId, minCx, maxCx, minCz, maxCz, ""));
                } else {
                    NetworkHandler.INSTANCE.sendToServer(
                            new C2SManualBackupPacket(BackupMetadata.WHOLE_WORLD_DIM_ID, ""));
                }
            }
        });
    }

    @Override
    protected void actionPerformed(GuiButton button) {
        if (button == null) {
            return;
        }
        switch (button.id) {
            case ID_MANUAL_BACKUP:
                mc.displayGuiScreen(new GuiCreateBackupScreen(this));
                break;
            case ID_REFRESH_LIST:
                requestBackupList();
                break;
            case ID_AUTO_SETTINGS:
                mc.displayGuiScreen(new GuiAutoBackupSettingsScreen(this));
                break;
            case ID_PERMISSIONS:
                mc.displayGuiScreen(new GuiPermissionScreen(this));
                break;
            case ID_BATCH_MODE:
                batchDeleteMode = !batchDeleteMode;
                batchSelectedIds.clear();
                updateButtonStates();
                break;
            case ID_BATCH_SELECT_ALL:
                List<BackupMetadata> currentList = controller.getBackups();
                if (!currentList.isEmpty()) {
                    if (batchSelectedIds.size() >= currentList.size()) {
                        batchSelectedIds.clear();
                    } else {
                        for (BackupMetadata meta : currentList) {
                            batchSelectedIds.add(meta.getBackupId());
                        }
                    }
                    updateButtonStates();
                }
                break;
            case ID_BATCH_CONFIRM:
                if (!batchSelectedIds.isEmpty()) {
                    List<BackupMetadata> targets = new ArrayList<BackupMetadata>();
                    for (BackupMetadata meta : controller.getBackups()) {
                        if (batchSelectedIds.contains(meta.getBackupId())) {
                            targets.add(meta);
                        }
                    }
                    if (!targets.isEmpty()) {
                        mc.displayGuiScreen(new GuiConfirmBatchDeleteScreen(this, targets));
                    }
                }
                break;
            case ID_TAB_MANUAL:
                if (showingAutoTab) {
                    showingAutoTab = false;
                    batchSelectedIds.clear();
                    applyTabFilter();
                }
                break;
            case ID_TAB_AUTO:
                if (!showingAutoTab) {
                    showingAutoTab = true;
                    batchSelectedIds.clear();
                    applyTabFilter();
                }
                break;
            case ID_BACK:
                mc.displayGuiScreen(parentScreen);
                break;
            default:
                break;
        }
    }

    private int getRightActionEdge() {
        boolean hasScroll = controller.getBackups().size() > visibleRows;
        return listLeft + listWidth - (hasScroll ? 10 : 6);
    }

    private int getDeleteBtnX() {
        return getRightActionEdge() - DELETE_BTN_W;
    }

    private int getRenameBtnX() {
        return getDeleteBtnX() - ACTION_GAP - RENAME_BTN_W;
    }

    private int getRollbackBtnX(boolean hasRename) {
        int rightNeighborX = hasRename ? getRenameBtnX() : getDeleteBtnX();
        return rightNeighborX - ACTION_GAP - ROLLBACK_BTN_W;
    }

    @Override
    protected void mouseClicked(int mouseX, int mouseY, int mouseButton) {
        super.mouseClicked(mouseX, mouseY, mouseButton);
        if (mouseButton != 0) {
            return;
        }
        if (mouseX >= listLeft && mouseX <= listLeft + listWidth
                && mouseY >= listTop && mouseY <= listTop + listHeight) {
            int row = (mouseY - listTop) / ROW_HEIGHT;
            int index = controller.getScrollOffset() + row;
            List<BackupMetadata> backups = controller.getBackups();
            if (index >= 0 && index < backups.size()) {
                BackupMetadata meta = backups.get(index);
                if (batchDeleteMode) {
                    String id = meta.getBackupId();
                    if (batchSelectedIds.contains(id)) {
                        batchSelectedIds.remove(id);
                    } else {
                        batchSelectedIds.add(id);
                    }
                    controller.selectIndex(index);
                    updateButtonStates();
                    return;
                }

                boolean hasRename = !meta.isAutoBackup();
                int rowY = listTop + row * ROW_HEIGHT;
                int btnY = rowY + (ROW_HEIGHT - ACTION_BTN_H) / 2;

                int rollbackX = getRollbackBtnX(hasRename);
                int renameX = getRenameBtnX();
                int deleteX = getDeleteBtnX();

                if (mouseY >= btnY && mouseY <= btnY + ACTION_BTN_H) {
                    if (mouseX >= rollbackX && mouseX <= rollbackX + ROLLBACK_BTN_W) {
                        controller.selectIndex(index);
                        mc.displayGuiScreen(new GuiConfirmRollbackScreen(this, meta));
                        return;
                    }
                    if (hasRename && mouseX >= renameX && mouseX <= renameX + RENAME_BTN_W) {
                        controller.selectIndex(index);
                        mc.displayGuiScreen(new GuiRenameBackupScreen(this, meta));
                        return;
                    }
                    if (mouseX >= deleteX && mouseX <= deleteX + DELETE_BTN_W) {
                        controller.selectIndex(index);
                        mc.displayGuiScreen(new GuiConfirmDeleteScreen(this, meta));
                        return;
                    }
                }

                controller.selectIndex(index);
                updateButtonStates();
            }
        }
    }

    @Override
    public void handleMouseInput() {
        super.handleMouseInput();
        int wheel = Mouse.getEventDWheel();
        if (wheel != 0) {
            int delta = wheel > 0 ? -1 : 1;
            controller.scrollBy(delta, visibleRows);
        }
    }

    @Override
    public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        drawDefaultBackground();

        // Top header bar + title
        GuiTheme.drawHeaderBar(width, 30);
        drawCenteredString(
                fontRendererObj,
                ClientI18n.format("easyrollback.gui.panel.title"),
                width / 2,
                11,
                0xFFFFFFFF);

        // Left sidebar card
        GuiTheme.drawPanelBox(sidebarX, 36, sidebarW, 110);

        // Right backup list card
        GuiTheme.drawPanelBox(listLeft, listTop, listWidth, listHeight);

        List<BackupMetadata> backups = controller.getBackups();
        if (backups.isEmpty()) {
            String emptyText = controller.isLoading()
                    ? ClientI18n.format("easyrollback.status.loading")
                    : ClientI18n.format(showingAutoTab
                            ? "easyrollback.status.empty_auto"
                            : "easyrollback.status.empty_manual");
            drawCenteredString(
                    fontRendererObj,
                    emptyText,
                    listLeft + listWidth / 2,
                    listTop + listHeight / 2 - 4,
                    0xFF94A3B8);
        } else {
            int start = controller.getScrollOffset();
            int end = Math.min(backups.size(), start + visibleRows);

            for (int i = start; i < end; i++) {
                BackupMetadata meta = backups.get(i);
                int rowY = listTop + (i - start) * ROW_HEIGHT;
                boolean isChecked = batchDeleteMode && batchSelectedIds.contains(meta.getBackupId());
                boolean selected = (i == controller.getSelectedIndex());
                boolean hoveredRow = mouseX >= listLeft + 1 && mouseX <= listLeft + listWidth - 1
                        && mouseY >= rowY + 1 && mouseY <= rowY + ROW_HEIGHT - 1;

                if (isChecked) {
                    drawRect(listLeft + 1, rowY + 1, listLeft + listWidth - 1, rowY + ROW_HEIGHT - 1, GuiTheme.ROW_BATCH_CHECKED);
                    drawRect(listLeft + 1, rowY + 1, listLeft + 3, rowY + ROW_HEIGHT - 1, GuiTheme.ACCENT_RED);
                } else if (selected) {
                    drawRect(listLeft + 1, rowY + 1, listLeft + listWidth - 1, rowY + ROW_HEIGHT - 1, GuiTheme.ROW_SELECTED);
                    drawRect(listLeft + 1, rowY + 1, listLeft + 3, rowY + ROW_HEIGHT - 1, GuiTheme.ACCENT_BLUE);
                } else if (hoveredRow) {
                    drawRect(listLeft + 1, rowY + 1, listLeft + listWidth - 1, rowY + ROW_HEIGHT - 1, GuiTheme.ROW_HOVER);
                }

                if (i < end - 1) {
                    drawRect(listLeft + 6, rowY + ROW_HEIGHT - 1, listLeft + listWidth - 6, rowY + ROW_HEIGHT, GuiTheme.DIVIDER);
                }

                // Framed 32x32 thumbnail
                int thumbX = listLeft + 6;
                int thumbY = rowY + (ROW_HEIGHT - THUMB_SIZE) / 2;
                GuiTheme.drawBorder(thumbX - 1, thumbY - 1, THUMB_SIZE + 2, THUMB_SIZE + 2, GuiTheme.BORDER_THUMB);
                ResourceLocation thumb = BackupThumbnailManager.INSTANCE.getThumbnail(
                        BackupMetadata.WHOLE_WORLD_DIM_ID,
                        meta.getBackupId());
                if (thumb != null) {
                    GL11.glEnable(GL11.GL_BLEND);
                    GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
                    mc.getTextureManager().bindTexture(thumb);
                    Gui.func_146110_a(thumbX, thumbY, 0.0F, 0.0F, THUMB_SIZE, THUMB_SIZE, 32.0F, 32.0F);
                    GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
                } else {
                    drawRect(thumbX, thumbY, thumbX + THUMB_SIZE, thumbY + THUMB_SIZE, 0xFF1A202C);
                    drawCenteredString(
                            fontRendererObj,
                            ClientI18n.format("easyrollback.gui.row.no_thumb"),
                            thumbX + THUMB_SIZE / 2,
                            thumbY + 12,
                            0xFF64748B);
                }

                boolean hasRename = !meta.isAutoBackup();
                int btnY = rowY + (ROW_HEIGHT - ACTION_BTN_H) / 2;
                int rightReserveX = batchDeleteMode
                        ? (getRightActionEdge() - CHECKBOX_BTN_W)
                        : getRollbackBtnX(hasRename);

                int textX = thumbX + THUMB_SIZE + 8;
                int maxTextW = Math.max(36, rightReserveX - textX - 6);

                String typeTag = ClientI18n.format(meta.isPreRollbackBackup()
                        ? "easyrollback.gui.tag.pre_rollback"
                        : (meta.isAutoBackup()
                                ? "easyrollback.gui.tag.auto"
                                : (meta.isPartialChunks() ? "easyrollback.gui.tag.partial" : "easyrollback.gui.tag.manual")));
                String titleLine = fontRendererObj.trimStringToWidth(typeTag + meta.getDisplayName(), maxTextW);
                String subRaw = meta.isPartialChunks()
                        ? ClientI18n.format(
                                "easyrollback.gui.row.sub_line_partial",
                                Integer.valueOf(meta.getDimensionId()),
                                Integer.valueOf(meta.getChunkWidth()),
                                Integer.valueOf(meta.getChunkDepth()),
                                meta.getFormattedTimestamp())
                        : ClientI18n.format(
                                "easyrollback.gui.row.sub_line",
                                Integer.valueOf(meta.getCoveredMcaFiles().size()),
                                meta.getFormattedTimestamp());
                String subLine = fontRendererObj.trimStringToWidth(subRaw, maxTextW);

                drawString(fontRendererObj, titleLine, textX, rowY + 7, (isChecked || selected) ? 0xFFFDE68A : 0xFFF1F5F9);
                drawString(fontRendererObj, subLine, textX, rowY + 21, 0xFF94A3B8);

                if (batchDeleteMode) {
                    GuiTheme.drawPillButton(
                            fontRendererObj,
                            rightReserveX,
                            btnY,
                            CHECKBOX_BTN_W,
                            ACTION_BTN_H,
                            ClientI18n.format(isChecked ? "easyrollback.gui.row.checked" : "easyrollback.gui.row.unchecked"),
                            mouseX,
                            mouseY,
                            isChecked ? 0xDD8B2E2E : 0xCC262F3F,
                            isChecked ? 0xFFB91C1C : 0xCC3B485E,
                            isChecked ? 0xFFFFD0D0 : 0xFFE2E8F0);
                } else {
                    int rollbackX = getRollbackBtnX(hasRename);
                    int renameX = getRenameBtnX();
                    int deleteX = getDeleteBtnX();
                    GuiTheme.drawPillButton(
                            fontRendererObj,
                            rollbackX, btnY, ROLLBACK_BTN_W, ACTION_BTN_H,
                            ClientI18n.format("easyrollback.gui.row.rollback"),
                            mouseX, mouseY, 0xCC23533A, 0xEE2F7A52, 0xFFD1FAE5);
                    if (hasRename) {
                        GuiTheme.drawPillButton(
                                fontRendererObj,
                                renameX, btnY, RENAME_BTN_W, ACTION_BTN_H,
                                ClientI18n.format("easyrollback.gui.row.rename"),
                                mouseX, mouseY, 0xCC254570, 0xEE3563A1, 0xFFDBEAFE);
                    }
                    GuiTheme.drawPillButton(
                            fontRendererObj,
                            deleteX, btnY, DELETE_BTN_W, ACTION_BTN_H,
                            ClientI18n.format("easyrollback.gui.row.delete"),
                            mouseX, mouseY, 0xCC692828, 0xEE993535, 0xFFFEE2E2);
                }
            }

            GuiTheme.drawScrollbar(
                    listLeft + listWidth - 5,
                    listTop + 2,
                    listHeight - 4,
                    backups.size(),
                    visibleRows,
                    start);
        }

        // Status pill bar between list and bottom controls
        String status = ClientI18n.resolve(controller.getStatusMessage());
        if (status != null && !status.isEmpty()) {
            int statusY = listTop + listHeight + 4;
            Gui.drawRect(listLeft, statusY, listLeft + listWidth, statusY + 14, 0x8810141D);
            String statusText = fontRendererObj.trimStringToWidth(
                    ClientI18n.format("easyrollback.gui.status_prefix") + status,
                    listWidth - 8);
            drawString(fontRendererObj, statusText, listLeft + 4, statusY + 3, 0xFF86EFAC);
        }

        super.drawScreen(mouseX, mouseY, partialTicks);
    }

    @Override
    public boolean doesGuiPauseGame() {
        return false;
    }
}
