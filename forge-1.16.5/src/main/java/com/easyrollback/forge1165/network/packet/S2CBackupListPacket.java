package com.easyrollback.forge1165.network.packet;

import com.easyrollback.core.model.BackupMetadata;
import com.easyrollback.core.model.BackupScope;
import com.easyrollback.forge1165.client.ClientPacketHandlers;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.network.PacketBuffer;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.fml.network.NetworkEvent;

public class S2CBackupListPacket {

    private final int dimensionId;
    private final List<BackupMetadata> backups;

    public S2CBackupListPacket(int dimensionId, List<BackupMetadata> backups) {
        this.dimensionId = dimensionId;
        this.backups = backups != null
                ? new ArrayList<BackupMetadata>(backups)
                : Collections.<BackupMetadata>emptyList();
    }

    public static void encode(S2CBackupListPacket msg, PacketBuffer buf) {
        buf.writeInt(msg.dimensionId);
        buf.writeInt(msg.backups.size());
        for (BackupMetadata meta : msg.backups) {
            buf.writeInt(meta.getFormatVersion());
            buf.writeUtf(meta.getBackupId(), 32767);
            buf.writeLong(meta.getTimestamp());
            buf.writeInt(meta.getDimensionId());
            buf.writeUtf(meta.getNote(), 32767);
            buf.writeBoolean(meta.isAutoBackup());
            buf.writeLong(meta.getSizeBytes());
            buf.writeBoolean(meta.isWholeWorld());
            buf.writeBoolean(meta.isPartialChunks());
            buf.writeInt(meta.getMinChunkX());
            buf.writeInt(meta.getMaxChunkX());
            buf.writeInt(meta.getMinChunkZ());
            buf.writeInt(meta.getMaxChunkZ());

            List<String> mcaFiles = meta.getCoveredMcaFiles();
            buf.writeInt(mcaFiles.size());
            for (String mca : mcaFiles) {
                buf.writeUtf(mca, 32767);
            }
        }
    }

    public static S2CBackupListPacket decode(PacketBuffer buf) {
        int dimensionId = buf.readInt();
        int count = buf.readInt();
        List<BackupMetadata> loaded = new ArrayList<BackupMetadata>(Math.max(0, count));
        for (int i = 0; i < count; i++) {
            int formatVersion = buf.readInt();
            String backupId = buf.readUtf(32767);
            long timestamp = buf.readLong();
            int dimId = buf.readInt();
            String note = buf.readUtf(32767);
            boolean autoBackup = buf.readBoolean();
            long sizeBytes = buf.readLong();
            boolean wholeWorld = buf.readBoolean();
            boolean partialChunks = buf.readBoolean();
            int minCx = buf.readInt();
            int maxCx = buf.readInt();
            int minCz = buf.readInt();
            int maxCz = buf.readInt();

            int mcaCount = buf.readInt();
            List<String> mcaFiles = new ArrayList<String>(Math.max(0, mcaCount));
            for (int j = 0; j < mcaCount; j++) {
                mcaFiles.add(buf.readUtf(32767));
            }
            BackupScope scope = partialChunks
                    ? BackupScope.PARTIAL_CHUNKS
                    : (wholeWorld ? BackupScope.WHOLE_WORLD : BackupScope.PER_DIMENSION);
            loaded.add(new BackupMetadata(
                    formatVersion, backupId, timestamp, dimId, mcaFiles,
                    note, autoBackup, sizeBytes, scope, minCx, maxCx, minCz, maxCz));
        }
        return new S2CBackupListPacket(dimensionId, loaded);
    }

    public static void handle(S2CBackupListPacket msg, Supplier<NetworkEvent.Context> ctx) {
        NetworkEvent.Context c = ctx.get();
        c.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(
                Dist.CLIENT,
                () -> () -> ClientPacketHandlers.handleBackupList(msg.dimensionId, msg.backups)));
        c.setPacketHandled(true);
    }
}
