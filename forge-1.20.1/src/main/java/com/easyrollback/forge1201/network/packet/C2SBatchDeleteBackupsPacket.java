package com.easyrollback.forge1201.network.packet;

import com.easyrollback.core.i18n.LangText;
import com.easyrollback.core.model.BackupMetadata;
import com.easyrollback.core.model.RollbackResult;
import com.easyrollback.forge1201.EasyRollbackMod;
import com.easyrollback.forge1201.network.NetworkHandler;
import com.easyrollback.forge1201.rollback.PermissionManager;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

public class C2SBatchDeleteBackupsPacket {

    private final List<String> backupIds;

    public C2SBatchDeleteBackupsPacket(List<String> backupIds) {
        this.backupIds = backupIds != null
                ? new ArrayList<String>(backupIds)
                : Collections.<String>emptyList();
    }

    public static void encode(C2SBatchDeleteBackupsPacket msg, FriendlyByteBuf buf) {
        buf.writeInt(msg.backupIds.size());
        for (String id : msg.backupIds) {
            buf.writeUtf(id != null ? id : "", 32767);
        }
    }

    public static C2SBatchDeleteBackupsPacket decode(FriendlyByteBuf buf) {
        int count = buf.readInt();
        List<String> ids = new ArrayList<String>(Math.max(0, count));
        for (int i = 0; i < count; i++) {
            ids.add(buf.readUtf(32767));
        }
        return new C2SBatchDeleteBackupsPacket(ids);
    }

    public static void handle(C2SBatchDeleteBackupsPacket msg, Supplier<NetworkEvent.Context> ctx) {
        NetworkEvent.Context c = ctx.get();
        ServerPlayer player = c.getSender();
        if (player != null) {
            if (!PermissionManager.hasBackupPermission(player)) {
                NetworkHandler.sendToPlayer(
                        new S2CRollbackResultPacket(RollbackResult.fail(
                                LangText.of("easyrollback.err.no_permission"))),
                        player);
                c.setPacketHandled(true);
                return;
            }
            RollbackResult result = EasyRollbackMod.getBackend().deleteBackups(msg.backupIds);
            NetworkHandler.sendToPlayer(new S2CRollbackResultPacket(result), player);
            if (result.isSuccess()) {
                List<BackupMetadata> list = EasyRollbackMod.getBackend().listAllBackups();
                NetworkHandler.sendToPlayer(
                        new S2CBackupListPacket(BackupMetadata.WHOLE_WORLD_DIM_ID, list), player);
            }
        }
        c.setPacketHandled(true);
    }
}
