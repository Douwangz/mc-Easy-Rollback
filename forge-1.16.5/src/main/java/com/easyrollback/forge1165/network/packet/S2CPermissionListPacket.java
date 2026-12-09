package com.easyrollback.forge1165.network.packet;

import com.easyrollback.core.model.PlayerPermissionEntry;
import com.easyrollback.forge1165.client.ClientPacketHandlers;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.network.PacketBuffer;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.fml.network.NetworkEvent;

public class S2CPermissionListPacket {

    private final boolean isOwner;
    private final List<PlayerPermissionEntry> entries;

    public S2CPermissionListPacket(boolean isOwner, List<PlayerPermissionEntry> entries) {
        this.isOwner = isOwner;
        this.entries = entries != null
                ? new ArrayList<PlayerPermissionEntry>(entries)
                : Collections.<PlayerPermissionEntry>emptyList();
    }

    public static void encode(S2CPermissionListPacket msg, PacketBuffer buf) {
        buf.writeBoolean(msg.isOwner);
        buf.writeInt(msg.entries.size());
        for (PlayerPermissionEntry e : msg.entries) {
            buf.writeUtf(e.getUuid(), 32767);
            buf.writeUtf(e.getPlayerName(), 32767);
            buf.writeBoolean(e.isAuthorized());
            buf.writeBoolean(e.isOnline());
        }
    }

    public static S2CPermissionListPacket decode(PacketBuffer buf) {
        boolean isOwner = buf.readBoolean();
        int count = buf.readInt();
        List<PlayerPermissionEntry> loaded = new ArrayList<PlayerPermissionEntry>(Math.max(0, count));
        for (int i = 0; i < count; i++) {
            loaded.add(new PlayerPermissionEntry(
                    buf.readUtf(32767), buf.readUtf(32767), buf.readBoolean(), buf.readBoolean()));
        }
        return new S2CPermissionListPacket(isOwner, loaded);
    }

    public static void handle(S2CPermissionListPacket msg, Supplier<NetworkEvent.Context> ctx) {
        NetworkEvent.Context c = ctx.get();
        c.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(
                Dist.CLIENT,
                () -> () -> ClientPacketHandlers.handlePermissionList(msg.isOwner, msg.entries)));
        c.setPacketHandled(true);
    }
}
