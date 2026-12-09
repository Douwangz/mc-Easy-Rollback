package com.easyrollback.forge1165.network.packet;

import com.easyrollback.core.model.PlayerPermissionEntry;
import com.easyrollback.core.model.RollbackResult;
import com.easyrollback.forge1165.network.NetworkHandler;
import com.easyrollback.forge1165.rollback.PermissionManager;
import java.util.Collections;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.entity.player.ServerPlayerEntity;
import net.minecraft.network.PacketBuffer;
import net.minecraftforge.fml.network.NetworkEvent;

public class C2SModifyPermissionPacket {

    private final String targetUuid;
    private final String targetName;
    private final boolean grant;

    public C2SModifyPermissionPacket(String targetUuid, String targetName, boolean grant) {
        this.targetUuid = targetUuid != null ? targetUuid : "";
        this.targetName = targetName != null ? targetName : "";
        this.grant = grant;
    }

    public static void encode(C2SModifyPermissionPacket msg, PacketBuffer buf) {
        buf.writeUtf(msg.targetUuid, 32767);
        buf.writeUtf(msg.targetName, 32767);
        buf.writeBoolean(msg.grant);
    }

    public static C2SModifyPermissionPacket decode(PacketBuffer buf) {
        return new C2SModifyPermissionPacket(buf.readUtf(32767), buf.readUtf(32767), buf.readBoolean());
    }

    public static void handle(C2SModifyPermissionPacket msg, Supplier<NetworkEvent.Context> ctx) {
        NetworkEvent.Context c = ctx.get();
        c.enqueueWork(() -> {
            ServerPlayerEntity player = c.getSender();
            if (player == null) {
                return;
            }
            RollbackResult result = PermissionManager.modifyPermission(
                    player, msg.targetUuid, msg.targetName, msg.grant);
            boolean owner = PermissionManager.isOwner(player);
            List<PlayerPermissionEntry> list = owner
                    ? PermissionManager.buildPermissionListForOwner(player)
                    : Collections.<PlayerPermissionEntry>emptyList();
            NetworkHandler.sendToPlayer(new S2CPermissionListPacket(owner, list), player);
            NetworkHandler.sendToPlayer(new S2CRollbackResultPacket(result), player);
        });
        c.setPacketHandled(true);
    }
}
