package com.easyrollback.forge1201.network.packet;

import com.easyrollback.core.model.BackupMetadata;
import com.easyrollback.forge1201.EasyRollbackMod;
import com.easyrollback.forge1201.network.NetworkHandler;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

public class C2SRequestBackupListPacket {

    private final int dimensionId;
    private final boolean allDimensions;

    public C2SRequestBackupListPacket(int dimensionId, boolean allDimensions) {
        this.dimensionId = dimensionId;
        this.allDimensions = allDimensions;
    }

    public static void encode(C2SRequestBackupListPacket msg, FriendlyByteBuf buf) {
        buf.writeInt(msg.dimensionId);
        buf.writeBoolean(msg.allDimensions);
    }

    public static C2SRequestBackupListPacket decode(FriendlyByteBuf buf) {
        return new C2SRequestBackupListPacket(buf.readInt(), buf.readBoolean());
    }

    public static void handle(C2SRequestBackupListPacket msg, Supplier<NetworkEvent.Context> ctx) {
        NetworkEvent.Context c = ctx.get();
        ServerPlayer player = c.getSender();
        if (player != null) {
            List<BackupMetadata> list = msg.allDimensions
                    ? EasyRollbackMod.getBackend().listAllBackups()
                    : EasyRollbackMod.getBackend().listBackups(msg.dimensionId);
            NetworkHandler.sendToPlayer(new S2CBackupListPacket(msg.dimensionId, list), player);
        }
        c.setPacketHandled(true);
    }
}
