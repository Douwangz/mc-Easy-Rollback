package com.easyrollback.forge1122.network.packet;

import com.easyrollback.core.i18n.LangText;
import com.easyrollback.core.model.BackupMetadata;
import com.easyrollback.core.model.RollbackResult;
import com.easyrollback.forge1122.EasyRollbackMod;
import com.easyrollback.forge1122.network.NetworkHandler;
import com.easyrollback.forge1122.rollback.PermissionManager;
import io.netty.buffer.ByteBuf;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraftforge.fml.common.network.ByteBufUtils;
import net.minecraftforge.fml.common.network.simpleimpl.IMessage;
import net.minecraftforge.fml.common.network.simpleimpl.IMessageHandler;
import net.minecraftforge.fml.common.network.simpleimpl.MessageContext;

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
        public IMessage onMessage(final C2SBatchDeleteBackupsPacket message, MessageContext ctx) {
            final EntityPlayerMP player = ctx.getServerHandler().player;
            if (player == null) {
                return null;
            }
            player.getServerWorld().addScheduledTask(new Runnable() {
                @Override
                public void run() {
                    if (!PermissionManager.hasBackupPermission(player)) {
                        NetworkHandler.INSTANCE.sendTo(
                                new S2CRollbackResultPacket(RollbackResult.fail(
                                        LangText.of("easyrollback.err.no_permission"))),
                                player);
                        return;
                    }
                    RollbackResult result = EasyRollbackMod.getBackend().deleteBackups(message.backupIds);
                    NetworkHandler.INSTANCE.sendTo(new S2CRollbackResultPacket(result), player);
                    if (result.isSuccess()) {
                        List<BackupMetadata> list = EasyRollbackMod.getBackend().listAllBackups();
                        NetworkHandler.INSTANCE.sendTo(
                                new S2CBackupListPacket(BackupMetadata.WHOLE_WORLD_DIM_ID, list),
                                player);
                    }
                }
            });
            return null;
        }
    }
}
