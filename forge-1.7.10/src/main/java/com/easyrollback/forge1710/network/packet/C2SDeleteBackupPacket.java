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
import java.util.List;
import net.minecraft.entity.player.EntityPlayerMP;

/**
 * Client -> Server request to safely delete a backup snapshot.
 */
public class C2SDeleteBackupPacket implements IMessage {

    private String backupId = "";

    public C2SDeleteBackupPacket() {
    }

    public C2SDeleteBackupPacket(String backupId) {
        this.backupId = backupId != null ? backupId : "";
    }

    @Override
    public void fromBytes(ByteBuf buf) {
        this.backupId = ByteBufUtils.readUTF8String(buf);
    }

    @Override
    public void toBytes(ByteBuf buf) {
        ByteBufUtils.writeUTF8String(buf, backupId);
    }

    public static class Handler implements IMessageHandler<C2SDeleteBackupPacket, IMessage> {

        @Override
        public IMessage onMessage(final C2SDeleteBackupPacket message, final MessageContext ctx) {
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

                    RollbackResult result = EasyRollbackMod.getBackend().deleteBackup(message.backupId);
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
