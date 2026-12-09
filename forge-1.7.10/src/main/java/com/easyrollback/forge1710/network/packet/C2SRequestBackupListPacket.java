package com.easyrollback.forge1710.network.packet;

import com.easyrollback.core.i18n.LangText;
import com.easyrollback.core.model.BackupMetadata;
import com.easyrollback.core.model.RollbackResult;
import com.easyrollback.forge1710.EasyRollbackMod;
import com.easyrollback.forge1710.network.MainThreadScheduler;
import com.easyrollback.forge1710.network.NetworkHandler;
import com.easyrollback.forge1710.rollback.PermissionManager;
import cpw.mods.fml.common.network.simpleimpl.IMessage;
import cpw.mods.fml.common.network.simpleimpl.IMessageHandler;
import cpw.mods.fml.common.network.simpleimpl.MessageContext;
import io.netty.buffer.ByteBuf;
import java.util.List;
import net.minecraft.entity.player.EntityPlayerMP;

/**
 * Client -> Server request to fetch available backup metadata.
 */
public class C2SRequestBackupListPacket implements IMessage {

    private int dimensionId;
    private boolean allDimensions;

    public C2SRequestBackupListPacket() {
    }

    public C2SRequestBackupListPacket(int dimensionId, boolean allDimensions) {
        this.dimensionId = dimensionId;
        this.allDimensions = allDimensions;
    }

    @Override
    public void fromBytes(ByteBuf buf) {
        this.dimensionId = buf.readInt();
        this.allDimensions = buf.readBoolean();
    }

    @Override
    public void toBytes(ByteBuf buf) {
        buf.writeInt(dimensionId);
        buf.writeBoolean(allDimensions);
    }

    public static class Handler implements IMessageHandler<C2SRequestBackupListPacket, IMessage> {

        @Override
        public IMessage onMessage(final C2SRequestBackupListPacket message, final MessageContext ctx) {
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
                    List<BackupMetadata> backups = message.allDimensions
                            ? EasyRollbackMod.getBackend().listAllBackups()
                            : EasyRollbackMod.getBackend().listBackups(message.dimensionId);
                    NetworkHandler.INSTANCE.sendTo(
                            new S2CBackupListPacket(message.dimensionId, backups),
                            player);
                }
            });
            return null;
        }
    }
}
