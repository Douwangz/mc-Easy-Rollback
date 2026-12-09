package com.easyrollback.forge1165.network.packet;

import com.easyrollback.core.model.PlayerPermissionEntry;
import com.easyrollback.forge1165.network.NetworkHandler;
import com.easyrollback.forge1165.rollback.PermissionManager;
import java.util.Collections;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.entity.player.ServerPlayerEntity;
import net.minecraft.network.PacketBuffer;
import net.minecraftforge.fml.network.NetworkEvent;

public class C2SRequestPermissionsPacket {

    public C2SRequestPermissionsPacket() {
    }

    public static void encode(C2SRequestPermissionsPacket msg, PacketBuffer buf) {
    }

    public static C2SRequestPermissionsPacket decode(PacketBuffer buf) {
        return new C2SRequestPermissionsPacket();
    }

    public static void handle(C2SRequestPermissionsPacket msg, Supplier<NetworkEvent.Context> ctx) {
        NetworkEvent.Context c = ctx.get();
        c.enqueueWork(() -> {
            ServerPlayerEntity player = c.getSender();
            if (player == null) {
                return;
            }
            boolean owner = PermissionManager.isOwner(player);
            List<PlayerPermissionEntry> list = owner
                    ? PermissionManager.buildPermissionListForOwner(player)
                    : Collections.<PlayerPermissionEntry>emptyList();
            NetworkHandler.sendToPlayer(new S2CPermissionListPacket(owner, list), player);
        });
        c.setPacketHandled(true);
    }
}
