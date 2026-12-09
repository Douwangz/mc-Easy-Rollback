package com.easyrollback.forge1165.network;

import com.easyrollback.forge1165.EasyRollbackMod;
import com.easyrollback.forge1165.network.packet.C2SBatchDeleteBackupsPacket;
import com.easyrollback.forge1165.network.packet.C2SDeleteBackupPacket;
import com.easyrollback.forge1165.network.packet.C2SExecuteRollbackPacket;
import com.easyrollback.forge1165.network.packet.C2SManualBackupPacket;
import com.easyrollback.forge1165.network.packet.C2SModifyPermissionPacket;
import com.easyrollback.forge1165.network.packet.C2SRenameBackupPacket;
import com.easyrollback.forge1165.network.packet.C2SRequestAutoConfigPacket;
import com.easyrollback.forge1165.network.packet.C2SRequestBackupListPacket;
import com.easyrollback.forge1165.network.packet.C2SRequestPermissionsPacket;
import com.easyrollback.forge1165.network.packet.C2SUpdateAutoConfigPacket;
import com.easyrollback.forge1165.network.packet.S2CAutoConfigPacket;
import com.easyrollback.forge1165.network.packet.S2CBackupListPacket;
import com.easyrollback.forge1165.network.packet.S2CPermissionListPacket;
import com.easyrollback.forge1165.network.packet.S2CRollbackResultPacket;
import net.minecraft.entity.player.ServerPlayerEntity;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.fml.network.NetworkDirection;
import net.minecraftforge.fml.network.NetworkRegistry;
import net.minecraftforge.fml.network.PacketDistributor;
import net.minecraftforge.fml.network.simple.SimpleChannel;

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
                .consumer(C2SRequestBackupListPacket::handle)
                .add();
        CHANNEL.messageBuilder(S2CBackupListPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(S2CBackupListPacket::encode)
                .decoder(S2CBackupListPacket::decode)
                .consumer(S2CBackupListPacket::handle)
                .add();
        CHANNEL.messageBuilder(C2SExecuteRollbackPacket.class, id++, NetworkDirection.PLAY_TO_SERVER)
                .encoder(C2SExecuteRollbackPacket::encode)
                .decoder(C2SExecuteRollbackPacket::decode)
                .consumer(C2SExecuteRollbackPacket::handle)
                .add();
        CHANNEL.messageBuilder(S2CRollbackResultPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(S2CRollbackResultPacket::encode)
                .decoder(S2CRollbackResultPacket::decode)
                .consumer(S2CRollbackResultPacket::handle)
                .add();
        CHANNEL.messageBuilder(C2SManualBackupPacket.class, id++, NetworkDirection.PLAY_TO_SERVER)
                .encoder(C2SManualBackupPacket::encode)
                .decoder(C2SManualBackupPacket::decode)
                .consumer(C2SManualBackupPacket::handle)
                .add();
        CHANNEL.messageBuilder(C2SRenameBackupPacket.class, id++, NetworkDirection.PLAY_TO_SERVER)
                .encoder(C2SRenameBackupPacket::encode)
                .decoder(C2SRenameBackupPacket::decode)
                .consumer(C2SRenameBackupPacket::handle)
                .add();
        CHANNEL.messageBuilder(C2SRequestAutoConfigPacket.class, id++, NetworkDirection.PLAY_TO_SERVER)
                .encoder(C2SRequestAutoConfigPacket::encode)
                .decoder(C2SRequestAutoConfigPacket::decode)
                .consumer(C2SRequestAutoConfigPacket::handle)
                .add();
        CHANNEL.messageBuilder(S2CAutoConfigPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(S2CAutoConfigPacket::encode)
                .decoder(S2CAutoConfigPacket::decode)
                .consumer(S2CAutoConfigPacket::handle)
                .add();
        CHANNEL.messageBuilder(C2SUpdateAutoConfigPacket.class, id++, NetworkDirection.PLAY_TO_SERVER)
                .encoder(C2SUpdateAutoConfigPacket::encode)
                .decoder(C2SUpdateAutoConfigPacket::decode)
                .consumer(C2SUpdateAutoConfigPacket::handle)
                .add();
        CHANNEL.messageBuilder(C2SDeleteBackupPacket.class, id++, NetworkDirection.PLAY_TO_SERVER)
                .encoder(C2SDeleteBackupPacket::encode)
                .decoder(C2SDeleteBackupPacket::decode)
                .consumer(C2SDeleteBackupPacket::handle)
                .add();
        CHANNEL.messageBuilder(C2SRequestPermissionsPacket.class, id++, NetworkDirection.PLAY_TO_SERVER)
                .encoder(C2SRequestPermissionsPacket::encode)
                .decoder(C2SRequestPermissionsPacket::decode)
                .consumer(C2SRequestPermissionsPacket::handle)
                .add();
        CHANNEL.messageBuilder(S2CPermissionListPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(S2CPermissionListPacket::encode)
                .decoder(S2CPermissionListPacket::decode)
                .consumer(S2CPermissionListPacket::handle)
                .add();
        CHANNEL.messageBuilder(C2SModifyPermissionPacket.class, id++, NetworkDirection.PLAY_TO_SERVER)
                .encoder(C2SModifyPermissionPacket::encode)
                .decoder(C2SModifyPermissionPacket::decode)
                .consumer(C2SModifyPermissionPacket::handle)
                .add();
        CHANNEL.messageBuilder(C2SBatchDeleteBackupsPacket.class, id++, NetworkDirection.PLAY_TO_SERVER)
                .encoder(C2SBatchDeleteBackupsPacket::encode)
                .decoder(C2SBatchDeleteBackupsPacket::decode)
                .consumer(C2SBatchDeleteBackupsPacket::handle)
                .add();
    }

    public static void sendToServer(Object packet) {
        CHANNEL.sendToServer(packet);
    }

    public static void sendToPlayer(Object packet, ServerPlayerEntity player) {
        if (player != null) {
            CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), packet);
        }
    }
}
