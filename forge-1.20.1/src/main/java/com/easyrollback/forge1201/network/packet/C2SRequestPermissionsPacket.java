package com.easyrollback.forge1201.network.packet;

import com.easyrollback.core.model.PlayerPermissionEntry;
import com.easyrollback.forge1201.network.NetworkHandler;
import com.easyrollback.forge1201.rollback.PermissionManager;
import java.util.Collections;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

public class C2SRequestPermissionsPacket {

    public C2SRequestPermissionsPacket() {
    }

    public static void encode(C2SRequestPermissionsPacket msg, FriendlyByteBuf buf) {
    }

    public static C2SRequestPermissionsPacket decode(FriendlyByteBuf buf) {
        return new C2SRequestPermissionsPacket();
    }

    public static void handle(C2SRequestPermissionsPacket msg, Supplier<NetworkEvent.Context> ctx) {
        NetworkEvent.Context c = ctx.get();
        ServerPlayer player = c.getSender();
        if (player != null) {
            boolean owner = PermissionManager.isOwner(player);
            List<PlayerPermissionEntry> list = owner
                    ? PermissionManager.buildPermissionListForOwner(player)
                    : Collections.<PlayerPermissionEntry>emptyList();
            NetworkHandler.sendToPlayer(new S2CPermissionListPacket(owner, list), player);
        }
        c.setPacketHandled(true);
    }
}
