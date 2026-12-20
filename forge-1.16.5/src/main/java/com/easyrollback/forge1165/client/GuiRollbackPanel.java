package com.easyrollback.forge1165.client;

import com.easyrollback.core.gui.RollbackPanelController;
import com.easyrollback.core.i18n.LangText;
import com.easyrollback.core.model.BackupMetadata;
import com.easyrollback.core.model.RollbackResult;
import com.easyrollback.forge1165.network.NetworkHandler;
import com.easyrollback.forge1165.network.packet.C2SManualBackupPacket;
import com.easyrollback.forge1165.network.packet.C2SRequestBackupListPacket;
import com.mojang.blaze3d.matrix.MatrixStack;
import com.mojang.blaze3d.systems.RenderSystem;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.client.gui.AbstractGui;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.button.Button;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.text.StringTextComponent;
import net.minecraft.util.text.TranslationTextComponent;

public class GuiRollbackPanel extends Screen {

    private static final int ROW_HEIGHT = 38;
    private static final int THUMB_SIZE = 32;
    private static final int ACTION_BTN_H = 16;
    private static final int ACTION_GAP = 3;
    private static final int ROLLBACK_BTN_W = 34;
    private static final int RENAME_BTN_W = 42;
    private static final int DELETE_BTN_W = 34;
    private static final int CHECKBOX_BTN_W = 52;

    private final Screen parentScreen;
    private final RollbackPanelController controller = new RollbackPanelController();
    private List<BackupMetadata> allServerBackups = Collections.emptyList();
    private boolean showingAutoTab = false;
    private boolean batchDeleteMode = false;
    private final Set<String> batchSelectedIds = new LinkedHashSet<String>();

    private Button btnManualBackup;
    private Button btnRefreshList;
    private Button btnAutoSettings;
    private Button btnPermissions;
    private Button btnBatchMode;
    private Button btnBatchSelectAll;
    private Button btnBatchConfirm;
    private Button btnTabManual;
    private Button btnTabAuto;

    private int sidebarX;
    private int sidebarW;
    private int listLeft;
    private int listTop;
    private int listWidth;
    private int listHeight;
    private int visibleRows;
    private boolean awaitingNewManualBackup = false;

    public GuiRollbackPanel(Screen parentScreen) {
        super(new TranslationTextComponent("easyrollback.gui.panel.title"));
        this.parentScreen = parentScreen;
    }

    @Override
    protected void init() {
        super.init();
        int leftColumnX = 14;
        int buttonW = Math.min(106, Math.max(82, width / 4));
        int buttonH = 20;
        int topY = 40;

        sidebarX = leftColumnX - 4;
        sidebarW = buttonW + 8;

        btnManualBackup = addButton(new Button(
                leftColumnX, topY, buttonW, buttonH,
                new StringTextComponent(ClientI18n.format("easyrollback.gui.btn.manual_backup")),
                b -> minecraft.setScreen(new GuiCreateBackupScreen(this))));
        btnRefreshList = addButton(new Button(
                leftColumnX, topY + 26, buttonW, buttonH,
                new StringTextComponent(ClientI18n.format("easyrollback.gui.btn.refresh")),
                b -> requestBackupList()));
        btnAutoSettings = addButton(new Button(
                leftColumnX, topY + 52, buttonW, buttonH,
                new StringTextComponent(ClientI18n.format("easyrollback.gui.btn.auto_settings")),
                b -> minecraft.setScreen(new GuiAutoBackupSettingsScreen(this))));
        btnPermissions = addButton(new Button(
                leftColumnX, topY + 78, buttonW, buttonH,
                new StringTextComponent(ClientI18n.format("easyrollback.gui.btn.permissions")),
                b -> minecraft.setScreen(new GuiPermissionScreen(this))));
        addButton(new Button(
                leftColumnX, height - 28, buttonW, buttonH,
                new StringTextComponent(ClientI18n.format("easyrollback.gui.btn.back")),
                b -> minecraft.setScreen(parentScreen)));

        listLeft = sidebarX + sidebarW + 10;
        listTop = 64;
        listWidth = Math.max(200, width - listLeft - 14);
        listHeight = Math.max(ROW_HEIGHT * 2, height - 114);
        visibleRows = Math.max(1, listHeight / ROW_HEIGHT);

        int tabW = Math.max(80, (listWidth - 6) / 2);
        btnTabManual = addButton(new Button(
                listLeft, 40, tabW, 20,
                new StringTextComponent(ClientI18n.format("easyrollback.gui.btn.tab_manual")),
                b -> {
                    if (showingAutoTab) {
                        showingAutoTab = false;
                        batchSelectedIds.clear();
                        applyTabFilter();
                    }
                }));
        btnTabAuto = addButton(new Button(
                listLeft + tabW + 6, 40, tabW, 20,
                new StringTextComponent(ClientI18n.format("easyrollback.gui.btn.tab_auto")),
                b -> {
                    if (!showingAutoTab) {
                        showingAutoTab = true;
                        batchSelectedIds.clear();
                        applyTabFilter();
                    }
                }));

        int bottomY = height - 28;
        int rightEdge = listLeft + listWidth;
        btnBatchSelectAll = addButton(new Button(
                rightEdge - 66 - 4 - 88 - 4 - 72, bottomY, 72, 20,
                new StringTextComponent(""),
                b -> {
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
                }));
        btnBatchConfirm = addButton(new Button(
                rightEdge - 66 - 4 - 88, bottomY, 88, 20,
                new StringTextComponent(""),
                b -> {
                    if (!batchSelectedIds.isEmpty()) {
                        List<BackupMetadata> targets = new ArrayList<BackupMetadata>();
                        for (BackupMetadata meta : controller.getBackups()) {
                            if (batchSelectedIds.contains(meta.getBackupId())) {
                                targets.add(meta);
                            }
                        }
                        if (!targets.isEmpty()) {
                            minecraft.setScreen(new GuiConfirmBatchDeleteScreen(this, targets));
                        }
                    }
                }));
        btnBatchMode = addButton(new Button(
                rightEdge - 78, bottomY, 78, 20,
                new StringTextComponent(""),
                b -> {
                    batchDeleteMode = !batchDeleteMode;
                    batchSelectedIds.clear();
                    updateButtonStates();
                }));

        updateButtonStates();
        requestBackupList();
    }

    private void requestBackupList() {
        controller.markLoading(LangText.of("easyrollback.status.requesting_list"));
        updateButtonStates();
        NetworkHandler.sendToServer(new C2SRequestBackupListPacket(BackupMetadata.WHOLE_WORLD_DIM_ID, false));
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
            btnTabManual.active = !loading && showingAutoTab;
            btnTabManual.setMessage(new StringTextComponent(ClientI18n.format(
                    !showingAutoTab ? "easyrollback.gui.btn.tab_manual_active" : "easyrollback.gui.btn.tab_manual")));
        }
        if (btnTabAuto != null) {
            btnTabAuto.active = !loading && !showingAutoTab;
            btnTabAuto.setMessage(new StringTextComponent(ClientI18n.format(
                    showingAutoTab ? "easyrollback.gui.btn.tab_auto_active" : "easyrollback.gui.btn.tab_auto")));
        }
        if (btnManualBackup != null) {
            btnManualBackup.active = !loading;
        }
        if (btnRefreshList != null) {
            btnRefreshList.active = !loading;
        }

        int rightEdge = listLeft + listWidth;
        if (btnBatchMode != null) {
            btnBatchMode.active = !loading;
            if (batchDeleteMode) {
                btnBatchMode.setWidth(66);
                btnBatchMode.x = rightEdge - 66;
                btnBatchMode.setMessage(new StringTextComponent(ClientI18n.format("easyrollback.gui.btn.batch_exit")));
            } else {
                btnBatchMode.setWidth(78);
                btnBatchMode.x = rightEdge - 78;
                btnBatchMode.setMessage(new StringTextComponent(ClientI18n.format("easyrollback.gui.btn.batch_mode")));
            }
        }
        if (btnBatchSelectAll != null) {
            btnBatchSelectAll.visible = batchDeleteMode;
            List<BackupMetadata> visible = controller.getBackups();
            boolean allSelected = !visible.isEmpty() && batchSelectedIds.size() >= visible.size();
            btnBatchSelectAll.active = !loading && !visible.isEmpty();
            btnBatchSelectAll.setMessage(new StringTextComponent(ClientI18n.format(
                    allSelected ? "easyrollback.gui.btn.batch_deselect_all" : "easyrollback.gui.btn.batch_select_all")));
        }
        if (btnBatchConfirm != null) {
            btnBatchConfirm.visible = batchDeleteMode;
            btnBatchConfirm.active = !loading && !batchSelectedIds.isEmpty();
            btnBatchConfirm.setMessage(new StringTextComponent(ClientI18n.format(
                    "easyrollback.gui.btn.batch_delete_n", Integer.valueOf(batchSelectedIds.size()))));
        }
    }

    public void onBackupListReceived(int dimensionId, List<BackupMetadata> backups) {
        this.allServerBackups = backups != null ? backups : Collections.<BackupMetadata>emptyList();
        if (awaitingNewManualBackup) {
            awaitingNewManualBackup = false;
            for (BackupMetadata meta : this.allServerBackups) {
                if (!meta.isAutoBackup()) {
                    BackupThumbnailManager.INSTANCE.bindPendingThumbnail(
                            BackupMetadata.WHOLE_WORLD_DIM_ID, meta.getBackupId());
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
            final boolean partialChunks, final int dimId,
            final int minCx, final int maxCx, final int minCz, final int maxCz) {
        showingAutoTab = false;
        batchDeleteMode = false;
        batchSelectedIds.clear();
        controller.markLoading(LangText.of("easyrollback.status.capturing_backup"));
        updateButtonStates();
        awaitingNewManualBackup = true;
        BackupThumbnailManager.INSTANCE.requestCapture(() -> {
            if (partialChunks) {
                NetworkHandler.sendToServer(
                        new C2SManualBackupPacket(dimId, minCx, maxCx, minCz, maxCz, ""));
            } else {
                NetworkHandler.sendToServer(
                        new C2SManualBackupPacket(BackupMetadata.WHOLE_WORLD_DIM_ID, ""));
            }
        });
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
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (super.mouseClicked(mouseX, mouseY, button)) {
            return true;
        }
        if (button != 0) {
            return false;
        }
        if (mouseX >= listLeft && mouseX <= listLeft + listWidth
                && mouseY >= listTop && mouseY <= listTop + listHeight) {
            int row = (int) ((mouseY - listTop) / ROW_HEIGHT);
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
                    return true;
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
                        minecraft.setScreen(new GuiConfirmRollbackScreen(this, meta));
                        return true;
                    }
                    if (hasRename && mouseX >= renameX && mouseX <= renameX + RENAME_BTN_W) {
                        controller.selectIndex(index);
                        minecraft.setScreen(new GuiRenameBackupScreen(this, meta));
                        return true;
                    }
                    if (mouseX >= deleteX && mouseX <= deleteX + DELETE_BTN_W) {
                        controller.selectIndex(index);
                        minecraft.setScreen(new GuiConfirmDeleteScreen(this, meta));
                        return true;
                    }
                }
                controller.selectIndex(index);
                updateButtonStates();
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
        if (delta != 0.0) {
            controller.scrollBy(delta > 0 ? -1 : 1, visibleRows);
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, delta);
    }

    @Override
    public void render(MatrixStack ms, int mouseX, int mouseY, float partialTicks) {
        renderBackground(ms);

        GuiTheme.drawHeaderBar(ms, width, 30);
        drawCenteredString(ms, font, ClientI18n.format("easyrollback.gui.panel.title"), width / 2, 11, 0xFFFFFFFF);

        GuiTheme.drawPanelBox(ms, sidebarX, 36, sidebarW, 110);
        GuiTheme.drawPanelBox(ms, listLeft, listTop, listWidth, listHeight);

        List<BackupMetadata> backups = controller.getBackups();
        if (backups.isEmpty()) {
            String emptyText = controller.isLoading()
                    ? ClientI18n.format("easyrollback.status.loading")
                    : ClientI18n.format(showingAutoTab
                            ? "easyrollback.status.empty_auto"
                            : "easyrollback.status.empty_manual");
            drawCenteredString(ms, font, emptyText, listLeft + listWidth / 2, listTop + listHeight / 2 - 4, 0xFF94A3B8);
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
                    fill(ms, listLeft + 1, rowY + 1, listLeft + listWidth - 1, rowY + ROW_HEIGHT - 1, GuiTheme.ROW_BATCH_CHECKED);
                    fill(ms, listLeft + 1, rowY + 1, listLeft + 3, rowY + ROW_HEIGHT - 1, GuiTheme.ACCENT_RED);
                } else if (selected) {
                    fill(ms, listLeft + 1, rowY + 1, listLeft + listWidth - 1, rowY + ROW_HEIGHT - 1, GuiTheme.ROW_SELECTED);
                    fill(ms, listLeft + 1, rowY + 1, listLeft + 3, rowY + ROW_HEIGHT - 1, GuiTheme.ACCENT_BLUE);
                } else if (hoveredRow) {
                    fill(ms, listLeft + 1, rowY + 1, listLeft + listWidth - 1, rowY + ROW_HEIGHT - 1, GuiTheme.ROW_HOVER);
                }

                if (i < end - 1) {
                    fill(ms, listLeft + 6, rowY + ROW_HEIGHT - 1, listLeft + listWidth - 6, rowY + ROW_HEIGHT, GuiTheme.DIVIDER);
                }

                int thumbX = listLeft + 6;
                int thumbY = rowY + (ROW_HEIGHT - THUMB_SIZE) / 2;
                GuiTheme.drawBorder(ms, thumbX - 1, thumbY - 1, THUMB_SIZE + 2, THUMB_SIZE + 2, GuiTheme.BORDER_THUMB);
                ResourceLocation thumb = BackupThumbnailManager.INSTANCE.getThumbnail(
                        BackupMetadata.WHOLE_WORLD_DIM_ID, meta.getBackupId());
                if (thumb != null) {
                    RenderSystem.enableBlend();
                    RenderSystem.color4f(1.0F, 1.0F, 1.0F, 1.0F);
                    minecraft.getTextureManager().bind(thumb);
                    AbstractGui.blit(ms, thumbX, thumbY, 0.0F, 0.0F, THUMB_SIZE, THUMB_SIZE, THUMB_SIZE, THUMB_SIZE);
                } else {
                    fill(ms, thumbX, thumbY, thumbX + THUMB_SIZE, thumbY + THUMB_SIZE, 0xFF1A202C);
                    drawCenteredString(ms, font, ClientI18n.format("easyrollback.gui.row.no_thumb"),
                            thumbX + THUMB_SIZE / 2, thumbY + 12, 0xFF64748B);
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
                String titleLine = font.plainSubstrByWidth(typeTag + meta.getDisplayName(), maxTextW);
                String subRaw = meta.isPartialChunks()
                        ? ClientI18n.format("easyrollback.gui.row.sub_line_partial",
                                Integer.valueOf(meta.getDimensionId()),
                                Integer.valueOf(meta.getChunkWidth()),
                                Integer.valueOf(meta.getChunkDepth()),
                                meta.getFormattedTimestamp())
                        : ClientI18n.format("easyrollback.gui.row.sub_line",
                                Integer.valueOf(meta.getCoveredMcaFiles().size()),
                                meta.getFormattedTimestamp());
                String subLine = font.plainSubstrByWidth(subRaw, maxTextW);

                drawString(ms, font, titleLine, textX, rowY + 7, (isChecked || selected) ? 0xFFFDE68A : 0xFFF1F5F9);
                drawString(ms, font, subLine, textX, rowY + 21, 0xFF94A3B8);

                if (batchDeleteMode) {
                    GuiTheme.drawPillButton(
                            ms, font, rightReserveX, btnY, CHECKBOX_BTN_W, ACTION_BTN_H,
                            ClientI18n.format(isChecked ? "easyrollback.gui.row.checked" : "easyrollback.gui.row.unchecked"),
                            mouseX, mouseY,
                            isChecked ? 0xDD8B2E2E : 0xCC262F3F,
                            isChecked ? 0xFFB91C1C : 0xCC3B485E,
                            isChecked ? 0xFFFFD0D0 : 0xFFE2E8F0);
                } else {
                    GuiTheme.drawPillButton(
                            ms, font, getRollbackBtnX(hasRename), btnY, ROLLBACK_BTN_W, ACTION_BTN_H,
                            ClientI18n.format("easyrollback.gui.row.rollback"),
                            mouseX, mouseY, 0xCC23533A, 0xEE2F7A52, 0xFFD1FAE5);
                    if (hasRename) {
                        GuiTheme.drawPillButton(
                                ms, font, getRenameBtnX(), btnY, RENAME_BTN_W, ACTION_BTN_H,
                                ClientI18n.format("easyrollback.gui.row.rename"),
                                mouseX, mouseY, 0xCC254570, 0xEE3563A1, 0xFFDBEAFE);
                    }
                    GuiTheme.drawPillButton(
                            ms, font, getDeleteBtnX(), btnY, DELETE_BTN_W, ACTION_BTN_H,
                            ClientI18n.format("easyrollback.gui.row.delete"),
                            mouseX, mouseY, 0xCC692828, 0xEE993535, 0xFFFEE2E2);
                }
            }

            GuiTheme.drawScrollbar(ms, listLeft + listWidth - 5, listTop + 2, listHeight - 4,
                    backups.size(), visibleRows, start);
        }

        String status = ClientI18n.resolve(controller.getStatusMessage());
        if (status != null && !status.isEmpty()) {
            int statusY = listTop + listHeight + 4;
            fill(ms, listLeft, statusY, listLeft + listWidth, statusY + 14, 0x8810141D);
            String statusText = font.plainSubstrByWidth(
                    ClientI18n.format("easyrollback.gui.status_prefix") + status, listWidth - 8);
            drawString(ms, font, statusText, listLeft + 4, statusY + 3, 0xFF86EFAC);
        }

        super.render(ms, mouseX, mouseY, partialTicks);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
