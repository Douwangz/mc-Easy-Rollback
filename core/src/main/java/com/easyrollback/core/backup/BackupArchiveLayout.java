package com.easyrollback.core.backup;

import com.easyrollback.core.model.BackupMetadata;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;

/**
 * Manages the on-disk differential archive layout under:
 * {@code <backupRoot>/dim_<dimId>/<backupId>/}.
 *
 * <p>Each snapshot stores:
 * <ul>
 *   <li>{@code region/r.<x>.<z>.mca}: raw byte-for-byte copies of changed MCA files,
 *       preserving all vanilla and third-party mod NBT tags intact.</li>
 *   <li>{@code manifest.properties}: snapshot metadata, file fingerprints, and a full
 *       pointer map ({@code source.<mca>=<sourceBackupId>}) so any snapshot can be
 *       restored directly without replaying a chain.</li>
 * </ul>
 */
public final class BackupArchiveLayout {

    private static final String MANIFEST_FILE = "manifest.properties";
    private static final String REGION_DIR = "region";
    private static final String PREFIX_SOURCE = "source.";
    private static final String PREFIX_FP = "fp.";
    public static final String GZIP_SUFFIX = ".gz";

    public File getDimensionBackupRoot(File backupRoot, int dimId) {
        return new File(backupRoot, "dim_" + dimId);
    }

    public File getSnapshotDir(File backupRoot, int dimId, String backupId) {
        return new File(getDimensionBackupRoot(backupRoot, dimId), backupId);
    }

    public File getSnapshotRegionDir(File backupRoot, int dimId, String backupId) {
        return new File(getSnapshotDir(backupRoot, dimId, backupId), REGION_DIR);
    }

    public Properties loadManifest(File backupRoot, int dimId, String backupId) throws IOException {
        Properties props = new Properties();
        if (backupRoot == null || backupId == null || backupId.isEmpty()) {
            return props;
        }
        File manifest = new File(getSnapshotDir(backupRoot, dimId, backupId), MANIFEST_FILE);
        if (!manifest.isFile()) {
            return props;
        }
        InputStreamReader reader = new InputStreamReader(new FileInputStream(manifest), StandardCharsets.UTF_8);
        try {
            props.load(reader);
        } finally {
            reader.close();
        }
        return props;
    }

    public Map<String, McaFileFingerprint> loadLatestFingerprints(File backupRoot, int dimId, String latestBackupId)
            throws IOException {
        Map<String, McaFileFingerprint> result = new LinkedHashMap<String, McaFileFingerprint>();
        Properties props = loadManifest(backupRoot, dimId, latestBackupId);
        for (String key : props.stringPropertyNames()) {
            if (!key.startsWith(PREFIX_FP)) {
                continue;
            }
            String mcaName = key.substring(PREFIX_FP.length());
            String raw = props.getProperty(key, "");
            String[] parts = raw.split("\\|", -1);
            if (parts.length == 3) {
                try {
                    long size = Long.parseLong(parts[0]);
                    long mtime = Long.parseLong(parts[1]);
                    String sha = parts[2];
                    result.put(mcaName, new McaFileFingerprint(mcaName, size, mtime, sha));
                } catch (NumberFormatException ignored) {
                    // Corrupted fingerprint entry will trigger clean re-hash.
                }
            }
        }
        return result;
    }

    public Map<String, String> loadMcaSourceMap(File backupRoot, int dimId, String backupId) throws IOException {
        Map<String, String> result = new LinkedHashMap<String, String>();
        Properties props = loadManifest(backupRoot, dimId, backupId);
        for (String key : props.stringPropertyNames()) {
            if (!key.startsWith(PREFIX_SOURCE)) {
                continue;
            }
            String mcaName = key.substring(PREFIX_SOURCE.length());
            String sourceBackupId = props.getProperty(key, "");
            if (!sourceBackupId.isEmpty()) {
                result.put(mcaName, sourceBackupId);
            }
        }
        return result;
    }

    public void writeManifest(
            File backupRoot,
            BackupMetadata metadata,
            Map<String, McaFileFingerprint> fingerprints,
            Map<String, String> mcaSourceMap) throws IOException {
        File snapshotDir = getSnapshotDir(backupRoot, metadata.getDimensionId(), metadata.getBackupId());
        if (!snapshotDir.exists() && !snapshotDir.mkdirs()) {
            throw new IOException("Failed to create snapshot directory: " + snapshotDir.getAbsolutePath());
        }

        Properties props = new Properties();
        props.setProperty("formatVersion", Integer.toString(metadata.getFormatVersion()));
        props.setProperty("backupId", metadata.getBackupId());
        props.setProperty("dimensionId", Integer.toString(metadata.getDimensionId()));
        props.setProperty("timestamp", Long.toString(metadata.getTimestamp()));
        props.setProperty("autoBackup", Boolean.toString(metadata.isAutoBackup()));
        props.setProperty("note", metadata.getNote());
        props.setProperty("sizeBytes", Long.toString(metadata.getSizeBytes()));
        props.setProperty("changedFiles", joinComma(metadata.getCoveredMcaFiles()));

        if (fingerprints != null) {
            for (McaFileFingerprint fp : fingerprints.values()) {
                props.setProperty(
                        PREFIX_FP + fp.getFileName(),
                        fp.getSizeBytes() + "|" + fp.getLastModifiedMillis() + "|" + fp.getSha256Hex());
            }
        }

        if (mcaSourceMap != null) {
            for (Map.Entry<String, String> entry : mcaSourceMap.entrySet()) {
                props.setProperty(PREFIX_SOURCE + entry.getKey(), entry.getValue());
            }
        }

        File manifest = new File(snapshotDir, MANIFEST_FILE);
        OutputStreamWriter writer = new OutputStreamWriter(new FileOutputStream(manifest), StandardCharsets.UTF_8);
        try {
            props.store(writer, "Easy Rollback differential snapshot manifest");
        } finally {
            writer.close();
        }
    }

    /**
     * Safely deletes a snapshot while promoting any {@code .mca} files it owns to the
     * earliest remaining snapshot that still references {@code deleteBackupId}.
     */
    public void promoteAndDeleteSnapshot(
            File backupRoot,
            int dimId,
            String deleteBackupId,
            List<String> remainingBackupIdsOldestFirst) throws IOException {
        if (backupRoot == null || deleteBackupId == null || deleteBackupId.isEmpty()) {
            return;
        }

        if (remainingBackupIdsOldestFirst != null && !remainingBackupIdsOldestFirst.isEmpty()) {
            Map<String, String> promotedHosts = new HashMap<String, String>();
            Map<String, Properties> loadedManifests = new LinkedHashMap<String, Properties>();

            for (String remId : remainingBackupIdsOldestFirst) {
                if (deleteBackupId.equals(remId)) {
                    continue;
                }
                Properties props = loadManifest(backupRoot, dimId, remId);
                loadedManifests.put(remId, props);

                for (String key : props.stringPropertyNames()) {
                    if (!key.startsWith(PREFIX_SOURCE)) {
                        continue;
                    }
                    String mcaName = key.substring(PREFIX_SOURCE.length());
                    if (!deleteBackupId.equals(props.getProperty(key))) {
                        continue;
                    }
                    if (!promotedHosts.containsKey(mcaName)) {
                        File oldRegionDir = getSnapshotRegionDir(backupRoot, dimId, deleteBackupId);
                        File oldMca = findStoredMcaFile(oldRegionDir, mcaName);
                        if (oldMca.isFile()) {
                            File hostRegionDir = getSnapshotRegionDir(backupRoot, dimId, remId);
                            if (!hostRegionDir.exists() && !hostRegionDir.mkdirs()) {
                                throw new IOException("Failed to create host region dir: "
                                        + hostRegionDir.getAbsolutePath());
                            }
                            File destMca = new File(hostRegionDir, oldMca.getName());
                            Files.copy(oldMca.toPath(), destMca.toPath(), StandardCopyOption.REPLACE_EXISTING);
                            promotedHosts.put(mcaName, remId);
                        }
                    }
                }
            }

            // Rewrite source.<mca> pointers in all remaining snapshots that referenced deleteBackupId.
            for (Map.Entry<String, Properties> entry : loadedManifests.entrySet()) {
                String remId = entry.getKey();
                Properties props = entry.getValue();
                boolean modified = false;
                for (Map.Entry<String, String> promoted : promotedHosts.entrySet()) {
                    String propKey = PREFIX_SOURCE + promoted.getKey();
                    if (deleteBackupId.equals(props.getProperty(propKey))) {
                        props.setProperty(propKey, promoted.getValue());
                        modified = true;
                    }
                }
                if (modified) {
                    File manifest = new File(getSnapshotDir(backupRoot, dimId, remId), MANIFEST_FILE);
                    OutputStreamWriter writer = new OutputStreamWriter(
                            new FileOutputStream(manifest), StandardCharsets.UTF_8);
                    try {
                        props.store(writer, "Easy Rollback differential snapshot manifest");
                    } finally {
                        writer.close();
                    }
                }
            }
        }

        deleteRecursively(getSnapshotDir(backupRoot, dimId, deleteBackupId));
    }

    private static void deleteRecursively(File target) throws IOException {
        if (target == null || !target.exists()) {
            return;
        }
        if (target.isDirectory()) {
            File[] children = target.listFiles();
            if (children != null) {
                for (File child : children) {
                    deleteRecursively(child);
                }
            }
        }
        Files.deleteIfExists(target.toPath());
    }

    public File resolveArchivedMcaFile(File backupRoot, int dimId, String backupId, String mcaFileName)
            throws IOException {
        Map<String, String> sourceMap = loadMcaSourceMap(backupRoot, dimId, backupId);
        String sourceBackupId = sourceMap.get(mcaFileName);
        if (sourceBackupId == null || sourceBackupId.isEmpty()) {
            sourceBackupId = backupId;
        }
        File regionDir = getSnapshotRegionDir(backupRoot, dimId, sourceBackupId);
        return findStoredMcaFile(regionDir, mcaFileName);
    }

    /**
     * Resolves an archived region file in {@code regionDir}, preferring an uncompressed
     * {@code .mca} (legacy backups) and transparently falling back to GZIP-compressed {@code .mca.gz}.
     */
    public static File findStoredMcaFile(File regionDir, String mcaFileName) {
        File plain = new File(regionDir, mcaFileName);
        if (plain.isFile()) {
            return plain;
        }
        File gz = new File(regionDir, mcaFileName + GZIP_SUFFIX);
        if (gz.isFile()) {
            return gz;
        }
        return plain;
    }

    public void updateManifestNote(File backupRoot, int dimId, String backupId, String newNote) throws IOException {
        File manifest = new File(getSnapshotDir(backupRoot, dimId, backupId), MANIFEST_FILE);
        if (!manifest.isFile()) {
            return;
        }
        Properties props = loadManifest(backupRoot, dimId, backupId);
        props.setProperty("note", newNote != null ? newNote : "");
        OutputStreamWriter writer = new OutputStreamWriter(new FileOutputStream(manifest), StandardCharsets.UTF_8);
        try {
            props.store(writer, "Easy Rollback differential snapshot manifest");
        } finally {
            writer.close();
        }
    }

    private static String joinComma(List<String> items) {
        if (items == null || items.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < items.size(); i++) {
            if (i > 0) {
                sb.append(',');
            }
            sb.append(items.get(i));
        }
        return sb.toString();
    }
}
