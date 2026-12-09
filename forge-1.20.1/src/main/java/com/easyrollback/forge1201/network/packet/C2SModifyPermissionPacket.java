package com.easyrollback.forge1201.network.packet;

import com.easyrollback.core.model.PlayerPermissionEntry;
import com.easyrollback.core.model.RollbackResult;
import com.easyrollback.forge1201.network.NetworkHandler;
import com.easyrollback.forge1201.rollback.PermissionManager;
import java.util.Collections;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

public class C2SModifyPermissionPacket {

    private final String targetUuid;
    private final String targetName;
    private final boolean grant;

    public C2SModifyPermissionPacket(String targetUuid, String targetName, boolean grant) {
        this.targetUuid = targetUuid != null ? targetUuid : "";
        this.targetName = targetName != null ? targetName : "";
        this.grant = grant;
    }

    public static void encode(C2SModifyPermissionPacket msg, FriendlyByteBuf buf) {
        buf.writeUtf(msg.targetUuid, 32767);
        buf.writeUtf(msg.targetName, 32767);
        buf.writeBoolean(msg.grant);
    }

    public static C2SModifyPermissionPacket decode(FriendlyByteBuf buf) {
        return new C2SModifyPermissionPacket(buf.readUtf(32767), buf.readUtf(32767), buf.readBoolean());
    }

    public static void handle(C2SModifyPermissionPacket msg, Supplier<NetworkEvent.Context> ctx) {
        NetworkEvent.Context c = ctx.get();
        ServerPlayer player = c.getSender();
        if (player != null) {
            RollbackResult result = PermissionManager.modifyPermission(
                    player, msg.targetUuid, msg.targetName, msg.grant);
            boolean owner = PermissionManager.isOwner(player);
            List<PlayerPermissionEntry> list = owner
                    ? PermissionManager.buildPermissionListForOwner(player)
                    : Collections.<PlayerPermissionEntry>emptyList();
            NetworkHandler.sendToPlayer(new S2CPermissionListPacket(owner, list), player);
            NetworkHandler.sendToPlayer(new S2CRollbackResultPacket(result), player);
        }
        c.setPacketHandled(true);
    }
}
