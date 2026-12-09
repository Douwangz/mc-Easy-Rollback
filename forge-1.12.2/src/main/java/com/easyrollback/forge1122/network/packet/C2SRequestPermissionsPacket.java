package com.easyrollback.forge1122.network.packet;

import com.easyrollback.core.model.PlayerPermissionEntry;
import com.easyrollback.forge1122.network.NetworkHandler;
import com.easyrollback.forge1122.rollback.PermissionManager;
import io.netty.buffer.ByteBuf;
import java.util.Collections;
import java.util.List;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraftforge.fml.common.network.simpleimpl.IMessage;
import net.minecraftforge.fml.common.network.simpleimpl.IMessageHandler;
import net.minecraftforge.fml.common.network.simpleimpl.MessageContext;

public class C2SRequestPermissionsPacket implements IMessage {

    public C2SRequestPermissionsPacket() {
    }

    @Override
    public void fromBytes(ByteBuf buf) {
    }

    @Override
    public void toBytes(ByteBuf buf) {
    }

    public static class Handler implements IMessageHandler<C2SRequestPermissionsPacket, IMessage> {

        @Override
        public IMessage onMessage(C2SRequestPermissionsPacket message, MessageContext ctx) {
            final EntityPlayerMP player = ctx.getServerHandler().player;
            if (player == null) {
                return null;
            }
            player.getServerWorld().addScheduledTask(new Runnable() {
                @Override
                public void run() {
                    boolean owner = PermissionManager.isOwner(player);
                    List<PlayerPermissionEntry> list = owner
                            ? PermissionManager.buildPermissionListForOwner(player)
                            : Collections.<PlayerPermissionEntry>emptyList();
                    NetworkHandler.INSTANCE.sendTo(new S2CPermissionListPacket(owner, list), player);
                }
            });
            return null;
        }
    }
}
