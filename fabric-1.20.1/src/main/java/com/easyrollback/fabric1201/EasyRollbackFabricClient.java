package com.easyrollback.fabric1201;

import com.easyrollback.fabric1201.client.BackupThumbnailManager;
import com.easyrollback.fabric1201.client.ClientNetworkHandler;
import com.easyrollback.fabric1201.client.PauseMenuGuiHandler;
import com.easyrollback.fabric1201.client.RollbackKeyHandler;
import net.fabricmc.api.ClientModInitializer;

public class EasyRollbackFabricClient implements ClientModInitializer {

    @Override
    public void onInitializeClient() {
        ClientNetworkHandler.registerClientReceivers();
        PauseMenuGuiHandler.register();
        BackupThumbnailManager.INSTANCE.register();
        RollbackKeyHandler.register();
    }
}
