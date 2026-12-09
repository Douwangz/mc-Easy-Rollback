package com.easyrollback.forge1201.client;

import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;

public final class ClientSetupHandler {

    private ClientSetupHandler() {
    }

    public static void register(IEventBus modBus) {
        modBus.addListener(RollbackKeyHandler::onRegisterKeyMappings);
        modBus.addListener(ClientSetupHandler::onClientSetup);
    }

    private static void onClientSetup(FMLClientSetupEvent event) {
        MinecraftForge.EVENT_BUS.register(new PauseMenuGuiHandler());
        MinecraftForge.EVENT_BUS.register(BackupThumbnailManager.INSTANCE);
        MinecraftForge.EVENT_BUS.register(RollbackKeyHandler.INSTANCE);
    }
}
