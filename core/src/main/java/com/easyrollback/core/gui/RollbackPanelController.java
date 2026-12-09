package com.easyrollback.core.gui;

import com.easyrollback.core.i18n.LangText;
import com.easyrollback.core.model.BackupMetadata;
import com.easyrollback.core.model.RollbackResult;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Pure-logic state controller for the rollback management GUI.
 *
 * <p>Contains zero Minecraft or Forge dependencies so GUI state transitions,
 * selection bounds, and scrolling can be reused across Minecraft versions.
 */
public final class RollbackPanelController {

    private List<BackupMetadata> backups = Collections.emptyList();
    private int selectedIndex = -1;
    private int scrollOffset = 0;
    private boolean loading = false;
    private String statusMessage = "";

    public void markLoading(String msg) {
        this.loading = true;
        this.statusMessage = msg != null ? msg : LangText.of("easyrollback.status.loading");
    }

    public void onBackupsUpdated(List<BackupMetadata> list) {
        if (list == null || list.isEmpty()) {
            this.backups = Collections.emptyList();
            this.selectedIndex = -1;
            this.scrollOffset = 0;
            this.statusMessage = LangText.of("easyrollback.status.empty_backups");
        } else {
            this.backups = Collections.unmodifiableList(new ArrayList<BackupMetadata>(list));
            if (this.selectedIndex >= this.backups.size()) {
                this.selectedIndex = this.backups.size() - 1;
            }
            if (this.scrollOffset >= this.backups.size()) {
                this.scrollOffset = Math.max(0, this.backups.size() - 1);
            }
            this.statusMessage = LangText.of("easyrollback.status.loaded_count", Integer.valueOf(this.backups.size()));
        }
        this.loading = false;
    }

    public void onRollbackResult(RollbackResult result) {
        this.loading = false;
        if (result == null) {
            this.statusMessage = LangText.of("easyrollback.status.empty_result");
            return;
        }
        this.statusMessage = result.getMessage();
    }

    public void setStatusMessage(String statusMessage) {
        this.statusMessage = statusMessage != null ? statusMessage : "";
    }

    public void selectIndex(int index) {
        if (index < 0 || index >= backups.size()) {
            this.selectedIndex = -1;
        } else {
            this.selectedIndex = index;
        }
    }

    public BackupMetadata getSelectedBackup() {
        if (selectedIndex < 0 || selectedIndex >= backups.size()) {
            return null;
        }
        return backups.get(selectedIndex);
    }

    public void scrollBy(int delta, int visibleRows) {
        if (backups.size() <= visibleRows) {
            this.scrollOffset = 0;
            return;
        }
        int maxOffset = Math.max(0, backups.size() - visibleRows);
        int next = this.scrollOffset + delta;
        if (next < 0) {
            next = 0;
        } else if (next > maxOffset) {
            next = maxOffset;
        }
        this.scrollOffset = next;
    }

    public List<BackupMetadata> getBackups() {
        return backups;
    }

    public int getSelectedIndex() {
        return selectedIndex;
    }

    public int getScrollOffset() {
        return scrollOffset;
    }

    public boolean isLoading() {
        return loading;
    }

    public String getStatusMessage() {
        return statusMessage;
    }
}
