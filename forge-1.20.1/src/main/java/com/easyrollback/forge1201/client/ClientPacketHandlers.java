package com.easyrollback.forge1201.client;

import com.easyrollback.core.config.AutoBackupConfig;
import com.easyrollback.core.model.BackupMetadata;
import com.easyrollback.core.model.PlayerPermissionEntry;
import com.easyrollback.core.model.RollbackResult;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;

public final class ClientPacketHandlers {

    private ClientPacketHandlers() {
    }

    public static void handleBackupList(int dimensionId, List<BackupMetadata> backups) {
        Screen screen = Minecraft.getInstance().screen;
        if (screen instanceof GuiRollbackPanel) {
            ((GuiRollbackPanel) screen).onBackupListReceived(dimensionId, backups);
        }
    }

    public static void handleRollbackResult(RollbackResult result) {
        Screen screen = Minecraft.getInstance().screen;
        if (screen instanceof GuiRollbackPanel) {
            ((GuiRollbackPanel) screen).onRollbackResultReceived(result);
        }
    }

    public static void handleAutoConfig(AutoBackupConfig config) {
        Screen screen = Minecraft.getInstance().screen;
        if (screen instanceof GuiAutoBackupSettingsScreen) {
            ((GuiAutoBackupSettingsScreen) screen).onConfigReceived(config);
        }
    }

    public static void handlePermissionList(boolean isOwner, List<PlayerPermissionEntry> entries) {
        Screen screen = Minecraft.getInstance().screen;
        if (screen instanceof GuiPermissionScreen) {
            ((GuiPermissionScreen) screen).onPermissionsReceived(isOwner, entries);
        }
    }
}
