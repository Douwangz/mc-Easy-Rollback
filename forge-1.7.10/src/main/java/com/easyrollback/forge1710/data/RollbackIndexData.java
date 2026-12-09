package com.easyrollback.forge1710.data;

import com.easyrollback.core.model.BackupMetadata;
import com.easyrollback.core.model.BackupScope;
import com.easyrollback.forge1710.EasyRollbackMod;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.nbt.NBTTagString;
import net.minecraft.world.WorldSavedData;
import net.minecraft.world.WorldServer;
import net.minecraftforge.common.util.Constants;

/**
 * Per-dimension backup index persisted via Forge 1.7.10 {@link WorldSavedData}.
 *
 * <p>1.7.10 constraints:
 * <ul>
 *   <li>Must expose a {@code public RollbackIndexData(String name)} constructor for
 *       {@code MapStorage.loadData(...)} reflection instantiation.</li>
 *   <li>Must use {@code world.perWorldStorage} (not {@code world.mapStorage}) so Overworld,
 *       Nether, and End keep isolated backup indices.</li>
 *   <li>Every mutation must call {@link #markDirty()} so Forge writes it during world save.</li>
 * </ul>
 */
public class RollbackIndexData extends WorldSavedData {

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
    private NBTTagCompound preservedRawNbt = null;

    /**
     * Required by {@link net.minecraft.world.storage.MapStorage#loadData(Class, String)}.
     */
    public RollbackIndexData(String name) {
        super(name);
    }

    public static RollbackIndexData getOrCreate(WorldServer world) {
        RollbackIndexData data = (RollbackIndexData) world.perWorldStorage.loadData(
                RollbackIndexData.class,
                DATA_NAME);
        if (data == null) {
            data = new RollbackIndexData(DATA_NAME);
            data.dimensionId = world.provider.dimensionId;
            world.perWorldStorage.setData(DATA_NAME, data);
            data.markDirty();
        }
        return data;
    }

    @Override
    public void readFromNBT(NBTTagCompound nbt) {
        backups.clear();
        preservedRawNbt = (NBTTagCompound) nbt.copy();

        this.formatVersion = nbt.hasKey(KEY_FORMAT_VERSION, Constants.NBT.TAG_ANY_NUMERIC)
                ? nbt.getInteger(KEY_FORMAT_VERSION)
                : 1;
        this.dimensionId = nbt.getInteger(KEY_DIMENSION_ID);

        if (this.formatVersion > BackupMetadata.CURRENT_FORMAT_VERSION) {
            this.readOnlyFutureFormat = true;
            EasyRollbackMod.LOGGER.warn(
                    "Detected newer backup index formatVersion={} (supported={}) in dim {}. Switching to read-only preservation mode.",
                    Integer.valueOf(this.formatVersion),
                    Integer.valueOf(BackupMetadata.CURRENT_FORMAT_VERSION),
                    Integer.valueOf(this.dimensionId));
            return;
        }
        this.readOnlyFutureFormat = false;

        NBTTagList list = nbt.getTagList(KEY_BACKUPS, Constants.NBT.TAG_COMPOUND);
        for (int i = 0; i < list.tagCount(); i++) {
            NBTTagCompound entry = list.getCompoundTagAt(i);
            int entryFormat = entry.hasKey(KEY_BACKUP_FORMAT_VERSION, Constants.NBT.TAG_ANY_NUMERIC)
                    ? entry.getInteger(KEY_BACKUP_FORMAT_VERSION)
                    : this.formatVersion;
            String backupId = entry.getString(KEY_BACKUP_ID);
            long timestamp = entry.getLong(KEY_TIMESTAMP);
            int entryDim = entry.hasKey(KEY_DIMENSION_ID, Constants.NBT.TAG_ANY_NUMERIC)
                    ? entry.getInteger(KEY_DIMENSION_ID)
                    : this.dimensionId;
            String note = entry.getString(KEY_NOTE);
            boolean autoBackup = entry.getBoolean(KEY_AUTO);
            long sizeBytes = entry.getLong(KEY_SIZE_BYTES);
            BackupScope scope = entry.hasKey(KEY_SCOPE, Constants.NBT.TAG_STRING)
                    ? BackupScope.fromName(entry.getString(KEY_SCOPE))
                    : (entryDim == BackupMetadata.WHOLE_WORLD_DIM_ID
                            ? BackupScope.WHOLE_WORLD
                            : BackupScope.PER_DIMENSION);
            int minCx = entry.getInteger(KEY_MIN_CX);
            int maxCx = entry.getInteger(KEY_MAX_CX);
            int minCz = entry.getInteger(KEY_MIN_CZ);
            int maxCz = entry.getInteger(KEY_MAX_CZ);

            NBTTagList mcaListTag = entry.getTagList(KEY_COVERED_MCA, Constants.NBT.TAG_STRING);
            List<String> coveredMca = new ArrayList<String>(mcaListTag.tagCount());
            for (int j = 0; j < mcaListTag.tagCount(); j++) {
                coveredMca.add(mcaListTag.getStringTagAt(j));
            }

            backups.add(new BackupMetadata(
                    entryFormat,
                    backupId,
                    timestamp,
                    entryDim,
                    coveredMca,
                    note,
                    autoBackup,
                    sizeBytes,
                    scope,
                    minCx,
                    maxCx,
                    minCz,
                    maxCz));
        }
    }

    @Override
    public void writeToNBT(NBTTagCompound nbt) {
        if (readOnlyFutureFormat && preservedRawNbt != null) {
            // Preserve unknown future NBT untouched to avoid data loss.
            @SuppressWarnings("unchecked")
            java.util.Set<String> keys = preservedRawNbt.func_150296_c();
            for (String key : keys) {
                nbt.setTag(key, preservedRawNbt.getTag(key).copy());
            }
            return;
        }

        nbt.setInteger(KEY_FORMAT_VERSION, BackupMetadata.CURRENT_FORMAT_VERSION);
        nbt.setInteger(KEY_DIMENSION_ID, dimensionId);

        NBTTagList list = new NBTTagList();
        for (BackupMetadata meta : backups) {
            NBTTagCompound entry = new NBTTagCompound();
            entry.setInteger(KEY_BACKUP_FORMAT_VERSION, meta.getFormatVersion());
            entry.setString(KEY_BACKUP_ID, meta.getBackupId());
            entry.setLong(KEY_TIMESTAMP, meta.getTimestamp());
            entry.setInteger(KEY_DIMENSION_ID, meta.getDimensionId());
            entry.setString(KEY_NOTE, meta.getNote());
            entry.setBoolean(KEY_AUTO, meta.isAutoBackup());
            entry.setLong(KEY_SIZE_BYTES, meta.getSizeBytes());
            entry.setString(KEY_SCOPE, meta.getScope().name());
            entry.setInteger(KEY_MIN_CX, meta.getMinChunkX());
            entry.setInteger(KEY_MAX_CX, meta.getMaxChunkX());
            entry.setInteger(KEY_MIN_CZ, meta.getMinChunkZ());
            entry.setInteger(KEY_MAX_CZ, meta.getMaxChunkZ());

            NBTTagList mcaListTag = new NBTTagList();
            for (String mca : meta.getCoveredMcaFiles()) {
                mcaListTag.appendTag(new NBTTagString(mca));
            }
            entry.setTag(KEY_COVERED_MCA, mcaListTag);

            list.appendTag(entry);
        }
        nbt.setTag(KEY_BACKUPS, list);
    }

    public int getFormatVersion() {
        return formatVersion;
    }

    public int getDimensionId() {
        return dimensionId;
    }

    public void setDimensionId(int dimensionId) {
        if (readOnlyFutureFormat) {
            return;
        }
        this.dimensionId = dimensionId;
        markDirty();
    }

    public List<BackupMetadata> getBackups() {
        return Collections.unmodifiableList(new ArrayList<BackupMetadata>(backups));
    }

    public boolean addBackup(BackupMetadata metadata) {
        if (readOnlyFutureFormat || metadata == null) {
            return false;
        }
        backups.add(metadata);
        markDirty();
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
                markDirty();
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
                markDirty();
                return true;
            }
        }
        return false;
    }

    public boolean isReadOnlyFutureFormat() {
        return readOnlyFutureFormat;
    }
}
