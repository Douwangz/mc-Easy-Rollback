package com.easyrollback.forge1710.data;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.world.WorldSavedData;
import net.minecraft.world.WorldServer;
import net.minecraftforge.common.util.Constants;

/**
 * Persists the list of players granted backup/rollback permissions by the host/owner.
 *
 * <p>1.7.10 constraint: must expose {@code public RollbackPermissionData(String name)}
 * for {@code MapStorage.loadData(...)} reflection instantiation.
 */
public class RollbackPermissionData extends WorldSavedData {

    public static final String DATA_NAME = "easyrollback_permissions";

    private static final String KEY_FORMAT_VERSION = "formatVersion";
    private static final String KEY_ENTRIES = "authorizedPlayers";
    private static final String KEY_UUID = "uuid";
    private static final String KEY_NAME = "name";

    public static final class AuthorizedRecord {
        public final String uuid;
        public final String name;

        public AuthorizedRecord(String uuid, String name) {
            this.uuid = uuid != null ? uuid : "";
            this.name = name != null ? name : "";
        }
    }

    private final List<AuthorizedRecord> entries = new ArrayList<AuthorizedRecord>();

    public RollbackPermissionData(String name) {
        super(name);
    }

    public static RollbackPermissionData getOrCreate(WorldServer overworld) {
        RollbackPermissionData data = (RollbackPermissionData) overworld.perWorldStorage.loadData(
                RollbackPermissionData.class,
                DATA_NAME);
        if (data == null) {
            data = new RollbackPermissionData(DATA_NAME);
            overworld.perWorldStorage.setData(DATA_NAME, data);
            data.markDirty();
        }
        return data;
    }

    @Override
    public void readFromNBT(NBTTagCompound nbt) {
        entries.clear();
        NBTTagList list = nbt.getTagList(KEY_ENTRIES, Constants.NBT.TAG_COMPOUND);
        for (int i = 0; i < list.tagCount(); i++) {
            NBTTagCompound tag = list.getCompoundTagAt(i);
            String uuid = tag.getString(KEY_UUID);
            String name = tag.getString(KEY_NAME);
            if (!uuid.isEmpty() || !name.isEmpty()) {
                entries.add(new AuthorizedRecord(uuid, name));
            }
        }
    }

    @Override
    public void writeToNBT(NBTTagCompound nbt) {
        nbt.setInteger(KEY_FORMAT_VERSION, 1);
        NBTTagList list = new NBTTagList();
        for (AuthorizedRecord rec : entries) {
            NBTTagCompound tag = new NBTTagCompound();
            tag.setString(KEY_UUID, rec.uuid);
            tag.setString(KEY_NAME, rec.name);
            list.appendTag(tag);
        }
        nbt.setTag(KEY_ENTRIES, list);
    }

    public synchronized boolean isAuthorized(String uuid, String name) {
        for (AuthorizedRecord rec : entries) {
            if (uuid != null && !uuid.isEmpty() && uuid.equalsIgnoreCase(rec.uuid)) {
                return true;
            }
            if (name != null && !name.isEmpty() && name.equalsIgnoreCase(rec.name)) {
                return true;
            }
        }
        return false;
    }

    public synchronized void grant(String uuid, String name) {
        String safeUuid = uuid != null ? uuid.trim() : "";
        String safeName = name != null ? name.trim() : "";
        if (safeUuid.isEmpty() && safeName.isEmpty()) {
            return;
        }
        for (int i = 0; i < entries.size(); i++) {
            AuthorizedRecord rec = entries.get(i);
            boolean sameUuid = !safeUuid.isEmpty() && safeUuid.equalsIgnoreCase(rec.uuid);
            boolean sameName = !safeName.isEmpty() && safeName.equalsIgnoreCase(rec.name);
            if (sameUuid || sameName) {
                entries.set(i, new AuthorizedRecord(
                        !safeUuid.isEmpty() ? safeUuid : rec.uuid,
                        !safeName.isEmpty() ? safeName : rec.name));
                markDirty();
                return;
            }
        }
        entries.add(new AuthorizedRecord(safeUuid, safeName));
        markDirty();
    }

    public synchronized boolean revoke(String uuid, String name) {
        String safeUuid = uuid != null ? uuid.trim() : "";
        String safeName = name != null ? name.trim() : "";
        boolean removed = false;
        for (int i = entries.size() - 1; i >= 0; i--) {
            AuthorizedRecord rec = entries.get(i);
            boolean sameUuid = !safeUuid.isEmpty() && safeUuid.equalsIgnoreCase(rec.uuid);
            boolean sameName = !safeName.isEmpty() && safeName.equalsIgnoreCase(rec.name);
            if (sameUuid || sameName) {
                entries.remove(i);
                removed = true;
            }
        }
        if (removed) {
            markDirty();
        }
        return removed;
    }

    public synchronized List<AuthorizedRecord> getEntries() {
        return Collections.unmodifiableList(new ArrayList<AuthorizedRecord>(entries));
    }
}
