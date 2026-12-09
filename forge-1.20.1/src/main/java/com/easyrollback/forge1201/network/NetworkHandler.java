package com.easyrollback.forge1201.network;

import com.easyrollback.forge1201.EasyRollbackMod;
import com.easyrollback.forge1201.network.packet.C2SBatchDeleteBackupsPacket;
import com.easyrollback.forge1201.network.packet.C2SDeleteBackupPacket;
import com.easyrollback.forge1201.network.packet.C2SExecuteRollbackPacket;
import com.easyrollback.forge1201.network.packet.C2SManualBackupPacket;
import com.easyrollback.forge1201.network.packet.C2SModifyPermissionPacket;
import com.easyrollback.forge1201.network.packet.C2SRenameBackupPacket;
import com.easyrollback.forge1201.network.packet.C2SRequestAutoConfigPacket;
import com.easyrollback.forge1201.network.packet.C2SRequestBackupListPacket;
import com.easyrollback.forge1201.network.packet.C2SRequestPermissionsPacket;
import com.easyrollback.forge1201.network.packet.C2SUpdateAutoConfigPacket;
import com.easyrollback.forge1201.network.packet.S2CAutoConfigPacket;
import com.easyrollback.forge1201.network.packet.S2CBackupListPacket;
import com.easyrollback.forge1201.network.packet.S2CPermissionListPacket;
import com.easyrollback.forge1201.network.packet.S2CRollbackResultPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

public final class NetworkHandler {

    private static final String PROTOCOL_VERSION = "1";

    public static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            new ResourceLocation(EasyRollbackMod.MODID, "main"),
            () -> PROTOCOL_VERSION,
            PROTOCOL_VERSION::equals,
            PROTOCOL_VERSION::equals);

    private NetworkHandler() {
    }

    public static void registerPackets() {
        int id = 0;
        CHANNEL.messageBuilder(C2SRequestBackupListPacket.class, id++, NetworkDirection.PLAY_TO_SERVER)
                .encoder(C2SRequestBackupListPacket::encode)
                .decoder(C2SRequestBackupListPacket::decode)
                .consumerMainThread(C2SRequestBackupListPacket::handle)
                .add();
        CHANNEL.messageBuilder(S2CBackupListPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(S2CBackupListPacket::encode)
                .decoder(S2CBackupListPacket::decode)
                .consumerMainThread(S2CBackupListPacket::handle)
                .add();
        CHANNEL.messageBuilder(C2SExecuteRollbackPacket.class, id++, NetworkDirection.PLAY_TO_SERVER)
                .encoder(C2SExecuteRollbackPacket::encode)
                .decoder(C2SExecuteRollbackPacket::decode)
                .consumerMainThread(C2SExecuteRollbackPacket::handle)
                .add();
        CHANNEL.messageBuilder(S2CRollbackResultPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(S2CRollbackResultPacket::encode)
                .decoder(S2CRollbackResultPacket::decode)
                .consumerMainThread(S2CRollbackResultPacket::handle)
                .add();
        CHANNEL.messageBuilder(C2SManualBackupPacket.class, id++, NetworkDirection.PLAY_TO_SERVER)
                .encoder(C2SManualBackupPacket::encode)
                .decoder(C2SManualBackupPacket::decode)
                .consumerMainThread(C2SManualBackupPacket::handle)
                .add();
        CHANNEL.messageBuilder(C2SRenameBackupPacket.class, id++, NetworkDirection.PLAY_TO_SERVER)
                .encoder(C2SRenameBackupPacket::encode)
                .decoder(C2SRenameBackupPacket::decode)
                .consumerMainThread(C2SRenameBackupPacket::handle)
                .add();
        CHANNEL.messageBuilder(C2SRequestAutoConfigPacket.class, id++, NetworkDirection.PLAY_TO_SERVER)
                .encoder(C2SRequestAutoConfigPacket::encode)
                .decoder(C2SRequestAutoConfigPacket::decode)
                .consumerMainThread(C2SRequestAutoConfigPacket::handle)
                .add();
        CHANNEL.messageBuilder(S2CAutoConfigPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(S2CAutoConfigPacket::encode)
                .decoder(S2CAutoConfigPacket::decode)
                .consumerMainThread(S2CAutoConfigPacket::handle)
                .add();
        CHANNEL.messageBuilder(C2SUpdateAutoConfigPacket.class, id++, NetworkDirection.PLAY_TO_SERVER)
                .encoder(C2SUpdateAutoConfigPacket::encode)
                .decoder(C2SUpdateAutoConfigPacket::decode)
                .consumerMainThread(C2SUpdateAutoConfigPacket::handle)
                .add();
        CHANNEL.messageBuilder(C2SDeleteBackupPacket.class, id++, NetworkDirection.PLAY_TO_SERVER)
                .encoder(C2SDeleteBackupPacket::encode)
                .decoder(C2SDeleteBackupPacket::decode)
                .consumerMainThread(C2SDeleteBackupPacket::handle)
                .add();
        CHANNEL.messageBuilder(C2SRequestPermissionsPacket.class, id++, NetworkDirection.PLAY_TO_SERVER)
                .encoder(C2SRequestPermissionsPacket::encode)
                .decoder(C2SRequestPermissionsPacket::decode)
                .consumerMainThread(C2SRequestPermissionsPacket::handle)
                .add();
        CHANNEL.messageBuilder(S2CPermissionListPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(S2CPermissionListPacket::encode)
                .decoder(S2CPermissionListPacket::decode)
                .consumerMainThread(S2CPermissionListPacket::handle)
                .add();
        CHANNEL.messageBuilder(C2SModifyPermissionPacket.class, id++, NetworkDirection.PLAY_TO_SERVER)
                .encoder(C2SModifyPermissionPacket::encode)
                .decoder(C2SModifyPermissionPacket::decode)
                .consumerMainThread(C2SModifyPermissionPacket::handle)
                .add();
        CHANNEL.messageBuilder(C2SBatchDeleteBackupsPacket.class, id++, NetworkDirection.PLAY_TO_SERVER)
                .encoder(C2SBatchDeleteBackupsPacket::encode)
                .decoder(C2SBatchDeleteBackupsPacket::decode)
                .consumerMainThread(C2SBatchDeleteBackupsPacket::handle)
                .add();
    }

    public static void sendToServer(Object packet) {
        CHANNEL.sendToServer(packet);
    }

    public static void sendToPlayer(Object packet, ServerPlayer player) {
        if (player != null) {
            CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), packet);
        }
    }
}
