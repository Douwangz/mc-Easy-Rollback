package com.easyrollback.forge1710.network.packet;

import com.easyrollback.core.model.PlayerPermissionEntry;
import com.easyrollback.forge1710.EasyRollbackMod;
import cpw.mods.fml.common.network.ByteBufUtils;
import cpw.mods.fml.common.network.simpleimpl.IMessage;
import cpw.mods.fml.common.network.simpleimpl.IMessageHandler;
import cpw.mods.fml.common.network.simpleimpl.MessageContext;
import io.netty.buffer.ByteBuf;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Server -> Client response carrying owner status and player permission list.
 */
public class S2CPermissionListPacket implements IMessage {

    private boolean isOwner;
    private List<PlayerPermissionEntry> entries = Collections.emptyList();

    public S2CPermissionListPacket() {
    }

    public S2CPermissionListPacket(boolean isOwner, List<PlayerPermissionEntry> entries) {
        this.isOwner = isOwner;
        this.entries = entries != null
                ? new ArrayList<PlayerPermissionEntry>(entries)
                : Collections.<PlayerPermissionEntry>emptyList();
    }

    @Override
    public void fromBytes(ByteBuf buf) {
        this.isOwner = buf.readBoolean();
        int count = buf.readInt();
        List<PlayerPermissionEntry> loaded = new ArrayList<PlayerPermissionEntry>(Math.max(0, count));
        for (int i = 0; i < count; i++) {
            String uuid = ByteBufUtils.readUTF8String(buf);
            String name = ByteBufUtils.readUTF8String(buf);
            boolean authorized = buf.readBoolean();
            boolean online = buf.readBoolean();
            loaded.add(new PlayerPermissionEntry(uuid, name, authorized, online));
        }
        this.entries = loaded;
    }

    @Override
    public void toBytes(ByteBuf buf) {
        buf.writeBoolean(isOwner);
        buf.writeInt(entries.size());
        for (PlayerPermissionEntry entry : entries) {
            ByteBufUtils.writeUTF8String(buf, entry.getUuid());
            ByteBufUtils.writeUTF8String(buf, entry.getPlayerName());
            buf.writeBoolean(entry.isAuthorized());
            buf.writeBoolean(entry.isOnline());
        }
    }

    public static class Handler implements IMessageHandler<S2CPermissionListPacket, IMessage> {

        @Override
        public IMessage onMessage(S2CPermissionListPacket message, MessageContext ctx) {
            EasyRollbackMod.proxy.handlePermissionListOnClient(message.isOwner, message.entries);
            return null;
        }
    }
}
