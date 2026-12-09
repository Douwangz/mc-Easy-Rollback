package com.easyrollback.forge1710.proxy;

import com.easyrollback.core.config.AutoBackupConfig;
import com.easyrollback.core.model.BackupMetadata;
import com.easyrollback.core.model.PlayerPermissionEntry;
import com.easyrollback.core.model.RollbackResult;
import com.easyrollback.forge1710.client.BackupThumbnailManager;
import com.easyrollback.forge1710.client.GuiAutoBackupSettingsScreen;
import com.easyrollback.forge1710.client.GuiPermissionScreen;
import com.easyrollback.forge1710.client.GuiRollbackPanel;
import com.easyrollback.forge1710.client.PauseMenuGuiHandler;
import com.easyrollback.forge1710.client.RollbackKeyHandler;
import com.easyrollback.forge1710.network.MainThreadScheduler;
import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.event.FMLInitializationEvent;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiScreen;
import net.minecraftforge.common.MinecraftForge;

/**
 * Client-side proxy registering GUI injection and client tick scheduling.
 */
public class ClientProxy extends CommonProxy {

    @Override
    public void init(FMLInitializationEvent event) {
        super.init(event);
        // GuiScreenEvent and RenderWorldLastEvent fire on MinecraftForge.EVENT_BUS in 1.7.10.
        MinecraftForge.EVENT_BUS.register(new PauseMenuGuiHandler());
        MinecraftForge.EVENT_BUS.register(BackupThumbnailManager.INSTANCE);
        // TickEvent.ClientTickEvent and InputEvent.KeyInputEvent fire on FMLCommonHandler.instance().bus() in 1.7.10.
        RollbackKeyHandler.registerKeyBinding();
        FMLCommonHandler.instance().bus().register(RollbackKeyHandler.INSTANCE);
        FMLCommonHandler.instance().bus().register(new MainThreadScheduler.ClientTickHandler());
    }

    @Override
    public void handleBackupListOnClient(final int dimensionId, final List<BackupMetadata> backups) {
        MainThreadScheduler.scheduleClient(new Runnable() {
            @Override
            public void run() {
                GuiScreen screen = Minecraft.getMinecraft().currentScreen;
                if (screen instanceof GuiRollbackPanel) {
                    ((GuiRollbackPanel) screen).onBackupListReceived(dimensionId, backups);
                }
            }
        });
    }

    @Override
    public void handleRollbackResultOnClient(final RollbackResult result) {
        MainThreadScheduler.scheduleClient(new Runnable() {
            @Override
            public void run() {
                GuiScreen screen = Minecraft.getMinecraft().currentScreen;
                if (screen instanceof GuiRollbackPanel) {
                    ((GuiRollbackPanel) screen).onRollbackResultReceived(result);
                }
            }
        });
    }

    @Override
    public void handleAutoConfigOnClient(final AutoBackupConfig config) {
        MainThreadScheduler.scheduleClient(new Runnable() {
            @Override
            public void run() {
                GuiScreen screen = Minecraft.getMinecraft().currentScreen;
                if (screen instanceof GuiAutoBackupSettingsScreen) {
                    ((GuiAutoBackupSettingsScreen) screen).onConfigReceived(config);
                }
            }
        });
    }

    @Override
    public void handlePermissionListOnClient(final boolean isOwner, final List<PlayerPermissionEntry> entries) {
        MainThreadScheduler.scheduleClient(new Runnable() {
            @Override
            public void run() {
                GuiScreen screen = Minecraft.getMinecraft().currentScreen;
                if (screen instanceof GuiPermissionScreen) {
                    ((GuiPermissionScreen) screen).onPermissionsReceived(isOwner, entries);
                }
            }
        });
    }
}
