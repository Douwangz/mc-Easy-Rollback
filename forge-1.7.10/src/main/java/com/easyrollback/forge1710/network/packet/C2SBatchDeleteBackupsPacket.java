package com.easyrollback.forge1710.network.packet;

import com.easyrollback.core.i18n.LangText;
import com.easyrollback.core.model.BackupMetadata;
import com.easyrollback.core.model.RollbackResult;
import com.easyrollback.forge1710.EasyRollbackMod;
import com.easyrollback.forge1710.network.MainThreadScheduler;
import com.easyrollback.forge1710.network.NetworkHandler;
import com.easyrollback.forge1710.rollback.PermissionManager;
import cpw.mods.fml.common.network.ByteBufUtils;
import cpw.mods.fml.common.network.simpleimpl.IMessage;
import cpw.mods.fml.common.network.simpleimpl.IMessageHandler;
import cpw.mods.fml.common.network.simpleimpl.MessageContext;
import io.netty.buffer.ByteBuf;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import net.minecraft.entity.player.EntityPlayerMP;

/**
 * Client -> Server request to safely batch-delete multiple backup snapshots.
 */
public class C2SBatchDeleteBackupsPacket implements IMessage {

    private List<String> backupIds = Collections.emptyList();

    public C2SBatchDeleteBackupsPacket() {
    }

    public C2SBatchDeleteBackupsPacket(List<String> backupIds) {
        this.backupIds = backupIds != null
                ? new ArrayList<String>(backupIds)
                : Collections.<String>emptyList();
    }

    @Override
    public void fromBytes(ByteBuf buf) {
        int count = buf.readInt();
        List<String> ids = new ArrayList<String>(Math.max(0, count));
        for (int i = 0; i < count; i++) {
            ids.add(ByteBufUtils.readUTF8String(buf));
        }
        this.backupIds = ids;
    }

    @Override
    public void toBytes(ByteBuf buf) {
        buf.writeInt(backupIds.size());
        for (String id : backupIds) {
            ByteBufUtils.writeUTF8String(buf, id != null ? id : "");
        }
    }

    public static class Handler implements IMessageHandler<C2SBatchDeleteBackupsPacket, IMessage> {

        @Override
        public IMessage onMessage(final C2SBatchDeleteBackupsPacket message, final MessageContext ctx) {
            final EntityPlayerMP player = ctx.getServerHandler().playerEntity;
            MainThreadScheduler.scheduleServer(new Runnable() {
                @Override
                public void run() {
                    if (player == null) {
                        return;
                    }
                    if (!PermissionManager.hasBackupPermission(player)) {
                        NetworkHandler.INSTANCE.sendTo(
                                new S2CRollbackResultPacket(RollbackResult.fail(
                                        LangText.of("easyrollback.err.no_permission"))),
                                player);
                        return;
                    }

                    RollbackResult result = EasyRollbackMod.getBackend().deleteBackups(message.backupIds);
                    if (result.isSuccess()) {
                        List<BackupMetadata> updatedList = EasyRollbackMod.getBackend().listAllBackups();
                        NetworkHandler.INSTANCE.sendTo(
                                new S2CBackupListPacket(BackupMetadata.WHOLE_WORLD_DIM_ID, updatedList),
                                player);
                    }
                    NetworkHandler.INSTANCE.sendTo(new S2CRollbackResultPacket(result), player);
                }
            });
            return null;
        }
    }
}
