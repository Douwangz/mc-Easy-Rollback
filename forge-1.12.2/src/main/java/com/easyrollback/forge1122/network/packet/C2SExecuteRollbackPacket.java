package com.easyrollback.forge1122.network.packet;

import com.easyrollback.core.i18n.LangText;
import com.easyrollback.core.model.RollbackRequest;
import com.easyrollback.core.model.RollbackResult;
import com.easyrollback.forge1122.network.NetworkHandler;
import com.easyrollback.forge1122.rollback.PendingRollbackScheduler;
import com.easyrollback.forge1122.rollback.PermissionManager;
import io.netty.buffer.ByteBuf;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraftforge.fml.common.network.ByteBufUtils;
import net.minecraftforge.fml.common.network.simpleimpl.IMessage;
import net.minecraftforge.fml.common.network.simpleimpl.IMessageHandler;
import net.minecraftforge.fml.common.network.simpleimpl.MessageContext;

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
        return new RollbackRequest(backupId, dimensionId, minChunkX, maxChunkX, minChunkZ, maxChunkZ, fullDimension);
    }

    public static class Handler implements IMessageHandler<C2SExecuteRollbackPacket, IMessage> {

        @Override
        public IMessage onMessage(final C2SExecuteRollbackPacket message, MessageContext ctx) {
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
                    RollbackResult result = PendingRollbackScheduler.INSTANCE.scheduleRollback(
                            player, message.toRequest());
                    NetworkHandler.INSTANCE.sendTo(new S2CRollbackResultPacket(result), player);
                }
            });
            return null;
        }
    }
}
