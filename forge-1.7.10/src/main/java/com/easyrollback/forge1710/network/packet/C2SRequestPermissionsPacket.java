package com.easyrollback.forge1710.network.packet;

import com.easyrollback.core.model.PlayerPermissionEntry;
import com.easyrollback.forge1710.network.MainThreadScheduler;
import com.easyrollback.forge1710.network.NetworkHandler;
import com.easyrollback.forge1710.rollback.PermissionManager;
import cpw.mods.fml.common.network.simpleimpl.IMessage;
import cpw.mods.fml.common.network.simpleimpl.IMessageHandler;
import cpw.mods.fml.common.network.simpleimpl.MessageContext;
import io.netty.buffer.ByteBuf;
import java.util.Collections;
import java.util.List;
import net.minecraft.entity.player.EntityPlayerMP;

/**
 * Client -> Server request to fetch the permission management list (owner-only).
 */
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
        public IMessage onMessage(C2SRequestPermissionsPacket message, final MessageContext ctx) {
            final EntityPlayerMP player = ctx.getServerHandler().playerEntity;
            MainThreadScheduler.scheduleServer(new Runnable() {
                @Override
                public void run() {
                    if (player == null) {
                        return;
                    }
                    if (!PermissionManager.isOwner(player)) {
                        NetworkHandler.INSTANCE.sendTo(
                                new S2CPermissionListPacket(false, Collections.<PlayerPermissionEntry>emptyList()),
                                player);
                        return;
                    }
                    List<PlayerPermissionEntry> list = PermissionManager.buildPermissionListForOwner(player);
                    NetworkHandler.INSTANCE.sendTo(new S2CPermissionListPacket(true, list), player);
                }
            });
            return null;
        }
    }
}
