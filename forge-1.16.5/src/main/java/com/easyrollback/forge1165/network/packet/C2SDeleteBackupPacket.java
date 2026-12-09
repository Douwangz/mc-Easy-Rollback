package com.easyrollback.forge1165.network.packet;

import com.easyrollback.core.i18n.LangText;
import com.easyrollback.core.model.BackupMetadata;
import com.easyrollback.core.model.RollbackResult;
import com.easyrollback.forge1165.EasyRollbackMod;
import com.easyrollback.forge1165.network.NetworkHandler;
import com.easyrollback.forge1165.rollback.PermissionManager;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.entity.player.ServerPlayerEntity;
import net.minecraft.network.PacketBuffer;
import net.minecraftforge.fml.network.NetworkEvent;

public class C2SDeleteBackupPacket {

    private final String backupId;

    public C2SDeleteBackupPacket(String backupId) {
        this.backupId = backupId != null ? backupId : "";
    }

    public static void encode(C2SDeleteBackupPacket msg, PacketBuffer buf) {
        buf.writeUtf(msg.backupId, 32767);
    }

    public static C2SDeleteBackupPacket decode(PacketBuffer buf) {
        return new C2SDeleteBackupPacket(buf.readUtf(32767));
    }

    public static void handle(C2SDeleteBackupPacket msg, Supplier<NetworkEvent.Context> ctx) {
        NetworkEvent.Context c = ctx.get();
        c.enqueueWork(() -> {
            ServerPlayerEntity player = c.getSender();
            if (player == null) {
                return;
            }
            if (!PermissionManager.hasBackupPermission(player)) {
                NetworkHandler.sendToPlayer(
                        new S2CRollbackResultPacket(RollbackResult.fail(
                                LangText.of("easyrollback.err.no_permission"))),
                        player);
                return;
            }
            RollbackResult result = EasyRollbackMod.getBackend().deleteBackup(msg.backupId);
            NetworkHandler.sendToPlayer(new S2CRollbackResultPacket(result), player);
            if (result.isSuccess()) {
                List<BackupMetadata> list = EasyRollbackMod.getBackend().listAllBackups();
                NetworkHandler.sendToPlayer(
                        new S2CBackupListPacket(BackupMetadata.WHOLE_WORLD_DIM_ID, list), player);
            }
        });
        c.setPacketHandled(true);
    }
}
