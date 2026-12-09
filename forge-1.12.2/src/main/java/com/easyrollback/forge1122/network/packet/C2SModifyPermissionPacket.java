package com.easyrollback.forge1122.network.packet;

import com.easyrollback.core.model.PlayerPermissionEntry;
import com.easyrollback.core.model.RollbackResult;
import com.easyrollback.forge1122.network.NetworkHandler;
import com.easyrollback.forge1122.rollback.PermissionManager;
import io.netty.buffer.ByteBuf;
import java.util.Collections;
import java.util.List;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraftforge.fml.common.network.ByteBufUtils;
import net.minecraftforge.fml.common.network.simpleimpl.IMessage;
import net.minecraftforge.fml.common.network.simpleimpl.IMessageHandler;
import net.minecraftforge.fml.common.network.simpleimpl.MessageContext;

public class C2SModifyPermissionPacket implements IMessage {

    private String targetUuid = "";
    private String targetName = "";
    private boolean grant;

    public C2SModifyPermissionPacket() {
    }

    public C2SModifyPermissionPacket(String targetUuid, String targetName, boolean grant) {
        this.targetUuid = targetUuid != null ? targetUuid : "";
        this.targetName = targetName != null ? targetName : "";
        this.grant = grant;
    }

    @Override
    public void fromBytes(ByteBuf buf) {
        this.targetUuid = ByteBufUtils.readUTF8String(buf);
        this.targetName = ByteBufUtils.readUTF8String(buf);
        this.grant = buf.readBoolean();
    }

    @Override
    public void toBytes(ByteBuf buf) {
        ByteBufUtils.writeUTF8String(buf, targetUuid);
        ByteBufUtils.writeUTF8String(buf, targetName);
        buf.writeBoolean(grant);
    }

    public static class Handler implements IMessageHandler<C2SModifyPermissionPacket, IMessage> {

        @Override
        public IMessage onMessage(final C2SModifyPermissionPacket message, MessageContext ctx) {
            final EntityPlayerMP player = ctx.getServerHandler().player;
            if (player == null) {
                return null;
            }
            player.getServerWorld().addScheduledTask(new Runnable() {
                @Override
                public void run() {
                    RollbackResult result = PermissionManager.modifyPermission(
                            player, message.targetUuid, message.targetName, message.grant);
                    boolean owner = PermissionManager.isOwner(player);
                    List<PlayerPermissionEntry> list = owner
                            ? PermissionManager.buildPermissionListForOwner(player)
                            : Collections.<PlayerPermissionEntry>emptyList();
                    NetworkHandler.INSTANCE.sendTo(new S2CPermissionListPacket(owner, list), player);
                    NetworkHandler.INSTANCE.sendTo(new S2CRollbackResultPacket(result), player);
                }
            });
            return null;
        }
    }
}
