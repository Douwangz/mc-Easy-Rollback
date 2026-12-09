package com.easyrollback.forge1122.network.packet;

import com.easyrollback.forge1122.config.EasyRollbackConfig;
import com.easyrollback.forge1122.network.NetworkHandler;
import io.netty.buffer.ByteBuf;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraftforge.fml.common.network.simpleimpl.IMessage;
import net.minecraftforge.fml.common.network.simpleimpl.IMessageHandler;
import net.minecraftforge.fml.common.network.simpleimpl.MessageContext;

public class C2SRequestAutoConfigPacket implements IMessage {

    public C2SRequestAutoConfigPacket() {
    }

    @Override
    public void fromBytes(ByteBuf buf) {
    }

    @Override
    public void toBytes(ByteBuf buf) {
    }

    public static class Handler implements IMessageHandler<C2SRequestAutoConfigPacket, IMessage> {

        @Override
        public IMessage onMessage(C2SRequestAutoConfigPacket message, MessageContext ctx) {
            final EntityPlayerMP player = ctx.getServerHandler().player;
            if (player == null) {
                return null;
            }
            player.getServerWorld().addScheduledTask(new Runnable() {
                @Override
                public void run() {
                    NetworkHandler.INSTANCE.sendTo(
                            new S2CAutoConfigPacket(EasyRollbackConfig.get()), player);
                }
            });
            return null;
        }
    }
}
