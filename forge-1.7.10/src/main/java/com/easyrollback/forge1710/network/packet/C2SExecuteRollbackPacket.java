package com.easyrollback.forge1710.network.packet;

import com.easyrollback.core.i18n.LangText;
import com.easyrollback.core.model.RollbackRequest;
import com.easyrollback.core.model.RollbackResult;
import com.easyrollback.forge1710.network.MainThreadScheduler;
import com.easyrollback.forge1710.network.NetworkHandler;
import com.easyrollback.forge1710.rollback.PendingRollbackScheduler;
import com.easyrollback.forge1710.rollback.PermissionManager;
import cpw.mods.fml.common.network.ByteBufUtils;
import cpw.mods.fml.common.network.simpleimpl.IMessage;
import cpw.mods.fml.common.network.simpleimpl.IMessageHandler;
import cpw.mods.fml.common.network.simpleimpl.MessageContext;
import io.netty.buffer.ByteBuf;
import net.minecraft.entity.player.EntityPlayerMP;

/**
 * Client -> Server request to execute a rollback on the server.
 */
public class C2SExecuteRollbackPacket implements IMessage {

    private String backupId = "";
    private int dimensionId;
    private int minChunkX;
    private int maxChunkX;
    private int minChunkZ;
    private int maxChunkZ;
    private boolean fullDimension;

    public C2SExecuteRollbackPacket() {
    }

    public C2SExecuteRollbackPacket(RollbackRequest request) {
        if (request != null) {
            this.backupId = request.getBackupId();
            this.dimensionId = request.getDimensionId();
            this.minChunkX = request.getMinChunkX();
            this.maxChunkX = request.getMaxChunkX();
            this.minChunkZ = request.getMinChunkZ();
            this.maxChunkZ = request.getMaxChunkZ();
            this.fullDimension = request.isFullDimension();
        }
    }

    @Override
    public void fromBytes(ByteBuf buf) {
        this.backupId = ByteBufUtils.readUTF8String(buf);
        this.dimensionId = buf.readInt();
        this.minChunkX = buf.readInt();
        this.maxChunkX = buf.readInt();
        this.minChunkZ = buf.readInt();
        this.maxChunkZ = buf.readInt();
        this.fullDimension = buf.readBoolean();
    }

    @Override
    public void toBytes(ByteBuf buf) {
        ByteBufUtils.writeUTF8String(buf, backupId);
        buf.writeInt(dimensionId);
        buf.writeInt(minChunkX);
        buf.writeInt(maxChunkX);
        buf.writeInt(minChunkZ);
        buf.writeInt(maxChunkZ);
        buf.writeBoolean(fullDimension);
    }

    public RollbackRequest toRequest() {
        return new RollbackRequest(
                backupId,
                dimensionId,
                minChunkX,
                maxChunkX,
                minChunkZ,
                maxChunkZ,
                fullDimension);
    }

    public static class Handler implements IMessageHandler<C2SExecuteRollbackPacket, IMessage> {

        @Override
        public IMessage onMessage(final C2SExecuteRollbackPacket message, final MessageContext ctx) {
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
                    RollbackResult result = PendingRollbackScheduler.INSTANCE.scheduleRollback(
                            player,
                            message.toRequest());
                    NetworkHandler.INSTANCE.sendTo(new S2CRollbackResultPacket(result), player);
                }
            });
            return null;
        }
    }
}
