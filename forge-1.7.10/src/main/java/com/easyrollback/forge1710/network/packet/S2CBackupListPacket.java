package com.easyrollback.forge1710.network.packet;

import com.easyrollback.core.model.BackupMetadata;
import com.easyrollback.core.model.BackupScope;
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
 * Server -> Client response carrying the backup metadata list.
 */
public class S2CBackupListPacket implements IMessage {

    private int dimensionId;
    private List<BackupMetadata> backups = Collections.emptyList();

    public S2CBackupListPacket() {
    }

    public S2CBackupListPacket(int dimensionId, List<BackupMetadata> backups) {
        this.dimensionId = dimensionId;
        this.backups = backups != null
                ? new ArrayList<BackupMetadata>(backups)
                : Collections.<BackupMetadata>emptyList();
    }

    @Override
    public void fromBytes(ByteBuf buf) {
        this.dimensionId = buf.readInt();
        int count = buf.readInt();
        List<BackupMetadata> loaded = new ArrayList<BackupMetadata>(Math.max(0, count));
        for (int i = 0; i < count; i++) {
            int formatVersion = buf.readInt();
            String backupId = ByteBufUtils.readUTF8String(buf);
            long timestamp = buf.readLong();
            int dimId = buf.readInt();
            String note = ByteBufUtils.readUTF8String(buf);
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
                mcaFiles.add(ByteBufUtils.readUTF8String(buf));
            }
            BackupScope scope = partialChunks
                    ? BackupScope.PARTIAL_CHUNKS
                    : (wholeWorld ? BackupScope.WHOLE_WORLD : BackupScope.PER_DIMENSION);
            loaded.add(new BackupMetadata(
                    formatVersion,
                    backupId,
                    timestamp,
                    dimId,
                    mcaFiles,
                    note,
                    autoBackup,
                    sizeBytes,
                    scope,
                    minCx,
                    maxCx,
                    minCz,
                    maxCz));
        }
        this.backups = loaded;
    }

    @Override
    public void toBytes(ByteBuf buf) {
        buf.writeInt(dimensionId);
        buf.writeInt(backups.size());
        for (BackupMetadata meta : backups) {
            buf.writeInt(meta.getFormatVersion());
            ByteBufUtils.writeUTF8String(buf, meta.getBackupId());
            buf.writeLong(meta.getTimestamp());
            buf.writeInt(meta.getDimensionId());
            ByteBufUtils.writeUTF8String(buf, meta.getNote());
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
                ByteBufUtils.writeUTF8String(buf, mca);
            }
        }
    }

    public static class Handler implements IMessageHandler<S2CBackupListPacket, IMessage> {

        @Override
        public IMessage onMessage(S2CBackupListPacket message, MessageContext ctx) {
            EasyRollbackMod.proxy.handleBackupListOnClient(message.dimensionId, message.backups);
            return null;
        }
    }
}
