package com.easyrollback.forge1122.network.packet;

import com.easyrollback.core.model.BackupMetadata;
import com.easyrollback.forge1122.EasyRollbackMod;
import com.easyrollback.forge1122.network.NetworkHandler;
import io.netty.buffer.ByteBuf;
import java.util.List;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraftforge.fml.common.network.simpleimpl.IMessage;
import net.minecraftforge.fml.common.network.simpleimpl.IMessageHandler;
import net.minecraftforge.fml.common.network.simpleimpl.MessageContext;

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
        public IMessage onMessage(final C2SRequestBackupListPacket message, MessageContext ctx) {
            final EntityPlayerMP player = ctx.getServerHandler().player;
            if (player == null) {
                return null;
            }
            player.getServerWorld().addScheduledTask(new Runnable() {
                @Override
                public void run() {
                    List<BackupMetadata> list = message.allDimensions
                            ? EasyRollbackMod.getBackend().listAllBackups()
                            : EasyRollbackMod.getBackend().listBackups(message.dimensionId);
                    NetworkHandler.INSTANCE.sendTo(new S2CBackupListPacket(message.dimensionId, list), player);
                }
            });
            return null;
        }
    }
}
