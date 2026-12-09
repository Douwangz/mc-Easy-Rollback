package com.easyrollback.forge1710.network.packet;

import com.easyrollback.core.model.PlayerPermissionEntry;
import com.easyrollback.core.model.RollbackResult;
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
 * Client -> Server request to grant or revoke backup/rollback permission for a player.
 */
public class C2SModifyPermissionPacket implements IMessage {

    private String uuid = "";
    private String playerName = "";
    private boolean grant;

    public C2SModifyPermissionPacket() {
    }

    public C2SModifyPermissionPacket(String uuid, String playerName, boolean grant) {
        this.uuid = uuid != null ? uuid : "";
        this.playerName = playerName != null ? playerName : "";
        this.grant = grant;
    }

    @Override
    public void fromBytes(ByteBuf buf) {
        this.uuid = ByteBufUtils.readUTF8String(buf);
        this.playerName = ByteBufUtils.readUTF8String(buf);
        this.grant = buf.readBoolean();
    }

    @Override
    public void toBytes(ByteBuf buf) {
        ByteBufUtils.writeUTF8String(buf, uuid);
        ByteBufUtils.writeUTF8String(buf, playerName);
        buf.writeBoolean(grant);
    }

    public static class Handler implements IMessageHandler<C2SModifyPermissionPacket, IMessage> {

        @Override
        public IMessage onMessage(final C2SModifyPermissionPacket message, final MessageContext ctx) {
            final EntityPlayerMP player = ctx.getServerHandler().playerEntity;
            MainThreadScheduler.scheduleServer(new Runnable() {
                @Override
                public void run() {
                    if (player == null) {
                        return;
                    }
                    RollbackResult result = PermissionManager.modifyPermission(
                            player,
                            message.uuid,
                            message.playerName,
                            message.grant);
                    if (PermissionManager.isOwner(player)) {
                        List<PlayerPermissionEntry> list = PermissionManager.buildPermissionListForOwner(player);
                        NetworkHandler.INSTANCE.sendTo(new S2CPermissionListPacket(true, list), player);
                    }
                    NetworkHandler.INSTANCE.sendTo(new S2CRollbackResultPacket(result), player);
                }
            });
            return null;
        }
    }
}
