package com.easyrollback.fabric1201.data;

import com.easyrollback.core.model.BackupMetadata;
import com.easyrollback.core.model.BackupScope;
import com.easyrollback.fabric1201.EasyRollbackFabricMod;
import com.easyrollback.fabric1201.backup.DimensionIdMapper;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

public class RollbackIndexData extends SavedData {

    public static final String DATA_NAME = "easyrollback_index";

    private static final String KEY_FORMAT_VERSION = "formatVersion";
    private static final String KEY_DIMENSION_ID = "dimensionId";
    private static final String KEY_BACKUPS = "backups";

    private static final String KEY_BACKUP_FORMAT_VERSION = "formatVersion";
    private static final String KEY_BACKUP_ID = "backupId";
    private static final String KEY_TIMESTAMP = "timestamp";
    private static final String KEY_COVERED_MCA = "coveredMcaFiles";
    private static final String KEY_NOTE = "note";
    private static final String KEY_AUTO = "autoBackup";
    private static final String KEY_SIZE_BYTES = "sizeBytes";
    private static final String KEY_SCOPE = "scope";
    private static final String KEY_MIN_CX = "minChunkX";
    private static final String KEY_MAX_CX = "maxChunkX";
    private static final String KEY_MIN_CZ = "minChunkZ";
    private static final String KEY_MAX_CZ = "maxChunkZ";

    private int formatVersion = BackupMetadata.CURRENT_FORMAT_VERSION;
    private int dimensionId = 0;
    private final List<BackupMetadata> backups = new ArrayList<BackupMetadata>();
    private boolean readOnlyFutureFormat = false;
    private CompoundTag preservedRawNbt = null;

    public RollbackIndexData() {
    }

    public static RollbackIndexData getOrCreate(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(
                RollbackIndexData::load,
                () -> {
                    RollbackIndexData created = new RollbackIndexData();
                    created.dimensionId = DimensionIdMapper.toInt(level.dimension());
                    created.setDirty();
                    return created;
                },
                DATA_NAME);
    }

    public static RollbackIndexData load(CompoundTag nbt) {
        RollbackIndexData data = new RollbackIndexData();
        data.readFromNbt(nbt);
        return data;
    }

    private void readFromNbt(CompoundTag nbt) {
        backups.clear();
        preservedRawNbt = nbt.copy();

        this.formatVersion = nbt.contains(KEY_FORMAT_VERSION, Tag.TAG_ANY_NUMERIC)
                ? nbt.getInt(KEY_FORMAT_VERSION)
                : 1;
        this.dimensionId = nbt.getInt(KEY_DIMENSION_ID);

        if (this.formatVersion > BackupMetadata.CURRENT_FORMAT_VERSION) {
            this.readOnlyFutureFormat = true;
            EasyRollbackFabricMod.LOGGER.warn(
                    "Detected newer backup index formatVersion={} (supported={}) in dim {}. Switching to read-only preservation mode.",
                    Integer.valueOf(this.formatVersion),
                    Integer.valueOf(BackupMetadata.CURRENT_FORMAT_VERSION),
                    Integer.valueOf(this.dimensionId));
            return;
        }
        this.readOnlyFutureFormat = false;

        ListTag list = nbt.getList(KEY_BACKUPS, Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            CompoundTag entry = list.getCompound(i);
            int entryFormat = entry.contains(KEY_BACKUP_FORMAT_VERSION, Tag.TAG_ANY_NUMERIC)
                    ? entry.getInt(KEY_BACKUP_FORMAT_VERSION)
                    : this.formatVersion;
            String backupId = entry.getString(KEY_BACKUP_ID);
            long timestamp = entry.getLong(KEY_TIMESTAMP);
            int entryDim = entry.contains(KEY_DIMENSION_ID, Tag.TAG_ANY_NUMERIC)
                    ? entry.getInt(KEY_DIMENSION_ID)
                    : this.dimensionId;
            String note = entry.getString(KEY_NOTE);
            boolean autoBackup = entry.getBoolean(KEY_AUTO);
            long sizeBytes = entry.getLong(KEY_SIZE_BYTES);
            BackupScope scope = entry.contains(KEY_SCOPE, Tag.TAG_STRING)
                    ? BackupScope.fromName(entry.getString(KEY_SCOPE))
                    : (entryDim == BackupMetadata.WHOLE_WORLD_DIM_ID
                            ? BackupScope.WHOLE_WORLD
                            : BackupScope.PER_DIMENSION);
            int minCx = entry.getInt(KEY_MIN_CX);
            int maxCx = entry.getInt(KEY_MAX_CX);
            int minCz = entry.getInt(KEY_MIN_CZ);
            int maxCz = entry.getInt(KEY_MAX_CZ);

            ListTag mcaListTag = entry.getList(KEY_COVERED_MCA, Tag.TAG_STRING);
            List<String> coveredMca = new ArrayList<String>(mcaListTag.size());
            for (int j = 0; j < mcaListTag.size(); j++) {
                coveredMca.add(mcaListTag.getString(j));
            }

            backups.add(new BackupMetadata(
                    entryFormat, backupId, timestamp, entryDim, coveredMca,
                    note, autoBackup, sizeBytes, scope, minCx, maxCx, minCz, maxCz));
        }
    }

    @Override
    public CompoundTag save(CompoundTag nbt) {
        if (readOnlyFutureFormat && preservedRawNbt != null) {
            for (String key : preservedRawNbt.getAllKeys()) {
                nbt.put(key, preservedRawNbt.get(key).copy());
            }
            return nbt;
        }

        nbt.putInt(KEY_FORMAT_VERSION, BackupMetadata.CURRENT_FORMAT_VERSION);
        nbt.putInt(KEY_DIMENSION_ID, dimensionId);

        ListTag list = new ListTag();
        for (BackupMetadata meta : backups) {
            CompoundTag entry = new CompoundTag();
            entry.putInt(KEY_BACKUP_FORMAT_VERSION, meta.getFormatVersion());
            entry.putString(KEY_BACKUP_ID, meta.getBackupId());
            entry.putLong(KEY_TIMESTAMP, meta.getTimestamp());
            entry.putInt(KEY_DIMENSION_ID, meta.getDimensionId());
            entry.putString(KEY_NOTE, meta.getNote());
            entry.putBoolean(KEY_AUTO, meta.isAutoBackup());
            entry.putLong(KEY_SIZE_BYTES, meta.getSizeBytes());
            entry.putString(KEY_SCOPE, meta.getScope().name());
            entry.putInt(KEY_MIN_CX, meta.getMinChunkX());
            entry.putInt(KEY_MAX_CX, meta.getMaxChunkX());
            entry.putInt(KEY_MIN_CZ, meta.getMinChunkZ());
            entry.putInt(KEY_MAX_CZ, meta.getMaxChunkZ());

            ListTag mcaListTag = new ListTag();
            for (String mca : meta.getCoveredMcaFiles()) {
                mcaListTag.add(StringTag.valueOf(mca));
            }
            entry.put(KEY_COVERED_MCA, mcaListTag);

            list.add(entry);
        }
        nbt.put(KEY_BACKUPS, list);
        return nbt;
    }

    public List<BackupMetadata> getBackups() {
        return Collections.unmodifiableList(new ArrayList<BackupMetadata>(backups));
    }

    public boolean addBackup(BackupMetadata metadata) {
        if (readOnlyFutureFormat || metadata == null) {
            return false;
        }
        backups.add(metadata);
        setDirty();
        return true;
    }

    public BackupMetadata renameBackup(String backupId, String newName) {
        if (readOnlyFutureFormat || backupId == null || backupId.isEmpty()) {
            return null;
        }
        for (int i = 0; i < backups.size(); i++) {
            BackupMetadata current = backups.get(i);
            if (backupId.equals(current.getBackupId())) {
                if (current.isAutoBackup()) {
                    return null;
                }
                BackupMetadata updated = current.withNote(newName);
                backups.set(i, updated);
                setDirty();
                return updated;
            }
        }
        return null;
    }

    public boolean removeBackup(String backupId) {
        if (readOnlyFutureFormat || backupId == null || backupId.isEmpty()) {
            return false;
        }
        for (int i = 0; i < backups.size(); i++) {
            if (backupId.equals(backups.get(i).getBackupId())) {
                backups.remove(i);
                setDirty();
                return true;
            }
        }
        return false;
    }

    public boolean isReadOnlyFutureFormat() {
        return readOnlyFutureFormat;
    }
}
