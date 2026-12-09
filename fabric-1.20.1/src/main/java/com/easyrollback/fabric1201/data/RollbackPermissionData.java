package com.easyrollback.fabric1201.data;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

public class RollbackPermissionData extends SavedData {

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

    public RollbackPermissionData() {
    }

    public static RollbackPermissionData getOrCreate(ServerLevel overworld) {
        return overworld.getDataStorage().computeIfAbsent(
                RollbackPermissionData::load,
                () -> {
                    RollbackPermissionData created = new RollbackPermissionData();
                    created.setDirty();
                    return created;
                },
                DATA_NAME);
    }

    public static RollbackPermissionData load(CompoundTag nbt) {
        RollbackPermissionData data = new RollbackPermissionData();
        ListTag list = nbt.getList(KEY_ENTRIES, Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            CompoundTag tag = list.getCompound(i);
            String uuid = tag.getString(KEY_UUID);
            String name = tag.getString(KEY_NAME);
            if (!uuid.isEmpty() || !name.isEmpty()) {
                data.entries.add(new AuthorizedRecord(uuid, name));
            }
        }
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag nbt) {
        nbt.putInt(KEY_FORMAT_VERSION, 1);
        ListTag list = new ListTag();
        for (AuthorizedRecord rec : entries) {
            CompoundTag tag = new CompoundTag();
            tag.putString(KEY_UUID, rec.uuid);
            tag.putString(KEY_NAME, rec.name);
            list.add(tag);
        }
        nbt.put(KEY_ENTRIES, list);
        return nbt;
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
                setDirty();
                return;
            }
        }
        entries.add(new AuthorizedRecord(safeUuid, safeName));
        setDirty();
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
            setDirty();
        }
        return removed;
    }

    public synchronized List<AuthorizedRecord> getEntries() {
        return Collections.unmodifiableList(new ArrayList<AuthorizedRecord>(entries));
    }
}
