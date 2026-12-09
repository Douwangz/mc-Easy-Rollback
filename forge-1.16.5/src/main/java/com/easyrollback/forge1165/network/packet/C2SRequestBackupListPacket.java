package com.easyrollback.forge1165.network.packet;

import com.easyrollback.core.model.BackupMetadata;
import com.easyrollback.forge1165.EasyRollbackMod;
import com.easyrollback.forge1165.network.NetworkHandler;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.entity.player.ServerPlayerEntity;
import net.minecraft.network.PacketBuffer;
import net.minecraftforge.fml.network.NetworkEvent;

public class C2SRequestBackupListPacket {

    private final int dimensionId;
    private final boolean allDimensions;

    public C2SRequestBackupListPacket(int dimensionId, boolean allDimensions) {
        this.dimensionId = dimensionId;
        this.allDimensions = allDimensions;
    }

    public static void encode(C2SRequestBackupListPacket msg, PacketBuffer buf) {
        buf.writeInt(msg.dimensionId);
        buf.writeBoolean(msg.allDimensions);
    }

    public static C2SRequestBackupListPacket decode(PacketBuffer buf) {
        return new C2SRequestBackupListPacket(buf.readInt(), buf.readBoolean());
    }

    public static void handle(C2SRequestBackupListPacket msg, Supplier<NetworkEvent.Context> ctx) {
        NetworkEvent.Context c = ctx.get();
        c.enqueueWork(() -> {
            ServerPlayerEntity player = c.getSender();
            if (player == null) {
                return;
            }
            List<BackupMetadata> list = msg.allDimensions
                    ? EasyRollbackMod.getBackend().listAllBackups()
                    : EasyRollbackMod.getBackend().listBackups(msg.dimensionId);
            NetworkHandler.sendToPlayer(new S2CBackupListPacket(msg.dimensionId, list), player);
        });
        c.setPacketHandled(true);
    }
}
