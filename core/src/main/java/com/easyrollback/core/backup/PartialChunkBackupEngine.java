package com.easyrollback.core.backup;

import com.easyrollback.core.model.BackupMetadata;
import com.easyrollback.core.model.BackupScope;
import com.easyrollback.core.rollback.RollbackAreaCalculator;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Properties;
import java.util.Set;

/**
 * Handles self-contained partial-chunk snapshots stored under
 * {@code <backupRoot>/partial_chunks/<backupId>/}.
 */
public final class PartialChunkBackupEngine {

    private static final String PARTIAL_DIR = "partial_chunks";
    private static final String REGION_DIR = "region";
    private static final String MANIFEST_FILE = "partial_manifest.properties";

    public File getPartialRoot(File backupRoot) {
        return new File(backupRoot, PARTIAL_DIR);
    }

    public File getSnapshotDir(File backupRoot, String backupId) {
        return new File(getPartialRoot(backupRoot), backupId);
    }

    public BackupMetadata createPartialBackup(
            File backupRoot,
            int dimensionId,
            File sourceRegionDir,
            int minChunkX,
            int maxChunkX,
            int minChunkZ,
            int maxChunkZ,
            String note) throws IOException {
        long now = System.currentTimeMillis();
        String backupId = "P_" + new SimpleDateFormat("yyyyMMdd_HHmmss_SSS").format(new Date(now));

        File snapshotDir = getSnapshotDir(backupRoot, backupId);
        File snapshotRegionDir = new File(snapshotDir, REGION_DIR);
        if (!snapshotRegionDir.exists() && !snapshotRegionDir.mkdirs()) {
            throw new IOException("Failed to create partial snapshot region dir: "
                    + snapshotRegionDir.getAbsolutePath());
        }

        int x0 = Math.min(minChunkX, maxChunkX);
        int x1 = Math.max(minChunkX, maxChunkX);
        int z0 = Math.min(minChunkZ, maxChunkZ);
        int z1 = Math.max(minChunkZ, maxChunkZ);

        Set<String> neededMca = new LinkedHashSet<String>();
        for (int cx = x0; cx <= x1; cx++) {
            for (int cz = z0; cz <= z1; cz++) {
                neededMca.add(RollbackAreaCalculator.getMcaFileName(cx, cz));
            }
        }

        List<String> archivedNames = new ArrayList<String>();
        long totalBytes = 0L;
        if (sourceRegionDir != null && sourceRegionDir.isDirectory()) {
            for (String mcaName : neededMca) {
                File src = new File(sourceRegionDir, mcaName);
                if (src.isFile()) {
                    File dest = new File(snapshotRegionDir, mcaName);
                    Files.copy(src.toPath(), dest.toPath(), StandardCopyOption.REPLACE_EXISTING);
                    archivedNames.add(mcaName);
                    totalBytes += dest.length();
                }
            }
        }

        Properties props = new Properties();
        props.setProperty("backupId", backupId);
        props.setProperty("timestamp", Long.toString(now));
        props.setProperty("dimensionId", Integer.toString(dimensionId));
        props.setProperty("minChunkX", Integer.toString(x0));
        props.setProperty("maxChunkX", Integer.toString(x1));
        props.setProperty("minChunkZ", Integer.toString(z0));
        props.setProperty("maxChunkZ", Integer.toString(z1));
        props.setProperty("note", note != null ? note : "");
        props.setProperty("sizeBytes", Long.toString(totalBytes));
        props.setProperty("changedFiles", joinComma(archivedNames));
        writeManifestAtomically(snapshotDir, props);

        return new BackupMetadata(
                BackupMetadata.CURRENT_FORMAT_VERSION,
                backupId,
                now,
                dimensionId,
                archivedNames,
                note,
                false,
                totalBytes,
                BackupScope.PARTIAL_CHUNKS,
                x0,
                x1,
                z0,
                z1);
    }

    public void updateNote(File backupRoot, String backupId, String newNote) throws IOException {
        File snapshotDir = getSnapshotDir(backupRoot, backupId);
        File manifest = new File(snapshotDir, MANIFEST_FILE);
        if (!manifest.isFile()) {
            return;
        }
        Properties props = new Properties();
        InputStreamReader reader = new InputStreamReader(new FileInputStream(manifest), StandardCharsets.UTF_8);
        try {
            props.load(reader);
        } finally {
            reader.close();
        }
        props.setProperty("note", newNote != null ? newNote : "");
        writeManifestAtomically(snapshotDir, props);
    }

    public void deleteSnapshot(File backupRoot, String backupId) throws IOException {
        deleteRecursively(getSnapshotDir(backupRoot, backupId));
    }

    public List<BackupMetadata> scanCommittedSnapshots(File backupRoot) {
        List<BackupMetadata> result = new ArrayList<BackupMetadata>();
        if (backupRoot == null) {
            return result;
        }
        File partialRoot = getPartialRoot(backupRoot);
        if (!partialRoot.isDirectory()) {
            return result;
        }
        File[] dirs = partialRoot.listFiles();
        if (dirs == null) {
            return result;
        }
        for (File dir : dirs) {
            if (!dir.isDirectory()) {
                continue;
            }
            File manifest = new File(dir, MANIFEST_FILE);
            if (!manifest.isFile()) {
                continue;
            }
            try {
                Properties props = new Properties();
                InputStreamReader reader = new InputStreamReader(new FileInputStream(manifest), StandardCharsets.UTF_8);
                try {
                    props.load(reader);
                } finally {
                    reader.close();
                }
                String backupId = props.getProperty("backupId", dir.getName());
                long timestamp = Long.parseLong(props.getProperty("timestamp", "0"));
                int dimId = Integer.parseInt(props.getProperty("dimensionId", "0"));
                int minCx = Integer.parseInt(props.getProperty("minChunkX", "0"));
                int maxCx = Integer.parseInt(props.getProperty("maxChunkX", "0"));
                int minCz = Integer.parseInt(props.getProperty("minChunkZ", "0"));
                int maxCz = Integer.parseInt(props.getProperty("maxChunkZ", "0"));
                String note = props.getProperty("note", "");
                long sizeBytes = Long.parseLong(props.getProperty("sizeBytes", "0"));
                String changedRaw = props.getProperty("changedFiles", "");
                List<String> covered = new ArrayList<String>();
                if (!changedRaw.isEmpty()) {
                    for (String p : changedRaw.split(",")) {
                        if (!p.isEmpty()) {
                            covered.add(p);
                        }
                    }
                }
                result.add(new BackupMetadata(
                        BackupMetadata.CURRENT_FORMAT_VERSION,
                        backupId,
                        timestamp,
                        dimId,
                        covered,
                        note,
                        false,
                        sizeBytes,
                        BackupScope.PARTIAL_CHUNKS,
                        minCx,
                        maxCx,
                        minCz,
                        maxCz));
            } catch (Exception ignored) {
                // Skip malformed partial manifest.
            }
        }
        return result;
    }

    private static void writeManifestAtomically(File snapshotDir, Properties props) throws IOException {
        File tmp = new File(snapshotDir, MANIFEST_FILE + ".tmp");
        File manifest = new File(snapshotDir, MANIFEST_FILE);
        OutputStreamWriter writer = new OutputStreamWriter(new FileOutputStream(tmp), StandardCharsets.UTF_8);
        try {
            props.store(writer, "Easy Rollback partial-chunk snapshot manifest");
        } finally {
            writer.close();
        }
        Files.move(tmp.toPath(), manifest.toPath(), StandardCopyOption.REPLACE_EXISTING);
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

    private static String joinComma(List<String> items) {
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
