package com.easyrollback.forge1710.network;

import com.easyrollback.forge1710.EasyRollbackMod;
import com.easyrollback.forge1710.network.packet.C2SBatchDeleteBackupsPacket;
import com.easyrollback.forge1710.network.packet.C2SDeleteBackupPacket;
import com.easyrollback.forge1710.network.packet.C2SExecuteRollbackPacket;
import com.easyrollback.forge1710.network.packet.C2SManualBackupPacket;
import com.easyrollback.forge1710.network.packet.C2SModifyPermissionPacket;
import com.easyrollback.forge1710.network.packet.C2SRenameBackupPacket;
import com.easyrollback.forge1710.network.packet.C2SRequestAutoConfigPacket;
import com.easyrollback.forge1710.network.packet.C2SRequestBackupListPacket;
import com.easyrollback.forge1710.network.packet.C2SRequestPermissionsPacket;
import com.easyrollback.forge1710.network.packet.C2SUpdateAutoConfigPacket;
import com.easyrollback.forge1710.network.packet.S2CAutoConfigPacket;
import com.easyrollback.forge1710.network.packet.S2CBackupListPacket;
import com.easyrollback.forge1710.network.packet.S2CPermissionListPacket;
import com.easyrollback.forge1710.network.packet.S2CRollbackResultPacket;
import cpw.mods.fml.common.network.NetworkRegistry;
import cpw.mods.fml.common.network.simpleimpl.SimpleNetworkWrapper;
import cpw.mods.fml.relauncher.Side;

/**
 * Registers all {@link SimpleNetworkWrapper} packets for Easy Rollback.
 */
public final class NetworkHandler {

    public static final SimpleNetworkWrapper INSTANCE =
            NetworkRegistry.INSTANCE.newSimpleChannel(EasyRollbackMod.MODID);

    private NetworkHandler() {
    }

    public static void registerPackets() {
        int id = 0;
        INSTANCE.registerMessage(
                C2SRequestBackupListPacket.Handler.class,
                C2SRequestBackupListPacket.class,
                id++,
                Side.SERVER);
        INSTANCE.registerMessage(
                S2CBackupListPacket.Handler.class,
                S2CBackupListPacket.class,
                id++,
                Side.CLIENT);
        INSTANCE.registerMessage(
                C2SExecuteRollbackPacket.Handler.class,
                C2SExecuteRollbackPacket.class,
                id++,
                Side.SERVER);
        INSTANCE.registerMessage(
                S2CRollbackResultPacket.Handler.class,
                S2CRollbackResultPacket.class,
                id++,
                Side.CLIENT);
        INSTANCE.registerMessage(
                C2SManualBackupPacket.Handler.class,
                C2SManualBackupPacket.class,
                id++,
                Side.SERVER);
        INSTANCE.registerMessage(
                C2SRenameBackupPacket.Handler.class,
                C2SRenameBackupPacket.class,
                id++,
                Side.SERVER);
        INSTANCE.registerMessage(
                C2SRequestAutoConfigPacket.Handler.class,
                C2SRequestAutoConfigPacket.class,
                id++,
                Side.SERVER);
        INSTANCE.registerMessage(
                S2CAutoConfigPacket.Handler.class,
                S2CAutoConfigPacket.class,
                id++,
                Side.CLIENT);
        INSTANCE.registerMessage(
                C2SUpdateAutoConfigPacket.Handler.class,
                C2SUpdateAutoConfigPacket.class,
                id++,
                Side.SERVER);
        INSTANCE.registerMessage(
                C2SDeleteBackupPacket.Handler.class,
                C2SDeleteBackupPacket.class,
                id++,
                Side.SERVER);
        INSTANCE.registerMessage(
                C2SRequestPermissionsPacket.Handler.class,
                C2SRequestPermissionsPacket.class,
                id++,
                Side.SERVER);
        INSTANCE.registerMessage(
                S2CPermissionListPacket.Handler.class,
                S2CPermissionListPacket.class,
                id++,
                Side.CLIENT);
        INSTANCE.registerMessage(
                C2SModifyPermissionPacket.Handler.class,
                C2SModifyPermissionPacket.class,
                id++,
                Side.SERVER);
        INSTANCE.registerMessage(
                C2SBatchDeleteBackupsPacket.Handler.class,
                C2SBatchDeleteBackupsPacket.class,
                id++,
                Side.SERVER);
    }
}
