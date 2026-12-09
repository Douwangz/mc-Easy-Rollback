package com.easyrollback.forge1165.network.packet;

import com.easyrollback.core.i18n.LangText;
import com.easyrollback.core.model.RollbackRequest;
import com.easyrollback.core.model.RollbackResult;
import com.easyrollback.forge1165.network.NetworkHandler;
import com.easyrollback.forge1165.rollback.PendingRollbackScheduler;
import com.easyrollback.forge1165.rollback.PermissionManager;
import java.util.function.Supplier;
import net.minecraft.entity.player.ServerPlayerEntity;
import net.minecraft.network.PacketBuffer;
import net.minecraftforge.fml.network.NetworkEvent;

public class C2SExecuteRollbackPacket {

    private final RollbackRequest request;

    public C2SExecuteRollbackPacket(RollbackRequest request) {
        this.request = request;
    }

    public static void encode(C2SExecuteRollbackPacket msg, PacketBuffer buf) {
        RollbackRequest req = msg.request;
        buf.writeUtf(req != null ? req.getBackupId() : "", 32767);
        buf.writeInt(req != null ? req.getDimensionId() : 0);
        buf.writeInt(req != null ? req.getMinChunkX() : 0);
        buf.writeInt(req != null ? req.getMaxChunkX() : 0);
        buf.writeInt(req != null ? req.getMinChunkZ() : 0);
        buf.writeInt(req != null ? req.getMaxChunkZ() : 0);
        buf.writeBoolean(req != null && req.isFullDimension());
    }

    public static C2SExecuteRollbackPacket decode(PacketBuffer buf) {
        return new C2SExecuteRollbackPacket(new RollbackRequest(
                buf.readUtf(32767), buf.readInt(),
                buf.readInt(), buf.readInt(), buf.readInt(), buf.readInt(),
                buf.readBoolean()));
    }

    public static void handle(C2SExecuteRollbackPacket msg, Supplier<NetworkEvent.Context> ctx) {
        NetworkEvent.Context c = ctx.get();
        c.enqueueWork(() -> {
            ServerPlayerEntity player = c.getSender();
            if (player == null) {
                return;
            }
            if (!PermissionManager.hasBackupPermission(player)) {
                NetworkHandler.sendToPlayer(
                        new S2CRollbackResultPacket(RollbackResult.fail(
                                LangText.of("easyrollback.err.no_permission"))),
                        player);
                return;
            }
            RollbackResult result = PendingRollbackScheduler.INSTANCE.scheduleRollback(player, msg.request);
            NetworkHandler.sendToPlayer(new S2CRollbackResultPacket(result), player);
        });
        c.setPacketHandled(true);
    }
}
