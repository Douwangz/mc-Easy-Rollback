package com.easyrollback.core.backup;

import com.easyrollback.core.config.StorageAndOffsiteConfig;
import com.easyrollback.core.model.BackupMetadata;
import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Comparator;
import java.util.Enumeration;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

/**
 * Asynchronous, low-priority background worker that exports standalone restorable
 * {@code .zip} world archives and optionally delivers them off-site via:
 * <ul>
 *   <li>{@code LOCAL_COPY}: secondary disk, NAS mount, or cloud sync directory (OneDrive/Jianguoyun/Baidu/Rclone)</li>
 *   <li>{@code WEBDAV}: pure-JDK streaming HTTP PUT with Basic Auth (Nextcloud, OwnCloud, Alist, Jianguoyun, Koofr)</li>
 *   <li>{@code CUSTOM_COMMAND}: arbitrary CLI hook ({@code rclone}, {@code ossutil}, {@code coscli}, {@code aws s3}, {@code scp})</li>
 * </ul>
 *
 * <p>Runs completely off the Minecraft server tick thread with streaming I/O so even
 * gigabyte-scale tech-modpack archives never spike server TPS or heap memory.
 */
public final class OffsiteArchiveService {

    public interface StatusLogger {
        void info(String message);

        void warn(String message);
    }

    private static final int BUFFER_SIZE = 65536;
    private static final String ARCHIVES_DIR = "archives";

    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor(new ThreadFactory() {
        @Override
        public Thread newThread(Runnable r) {
            Thread t = new Thread(r, "EasyRollback-OffsiteArchiveWorker");
            t.setDaemon(true);
            t.setPriority(Thread.MIN_PRIORITY);
            return t;
        }
    });

    private static final AtomicInteger AUTO_BACKUP_COUNTER = new AtomicInteger(0);
    private static final BackupArchiveLayout ARCHIVE_LAYOUT = new BackupArchiveLayout();
    private static final WholeWorldBackupEngine WHOLE_WORLD_ENGINE = new WholeWorldBackupEngine();

    private OffsiteArchiveService() {
    }

    /**
     * Evaluates the configured trigger policy and, if matched, enqueues an asynchronous
     * standalone {@code .zip} archive + off-site delivery job. Returns immediately.
     */
    public static void submitWholeWorldArchiveIfTriggered(
            final File backupRoot,
            final String worldName,
            final BackupMetadata metadata,
            final Collection<Integer> dimIds,
            final StorageAndOffsiteConfig config,
            final StatusLogger logger) {
        if (backupRoot == null || metadata == null || config == null || !config.isArchiveEnabled()) {
            return;
        }
        if (metadata.isPreRollbackBackup()) {
            // Do not waste bandwidth/disk archiving automatic pre-rollback safety snapshots.
            return;
        }
        if (!shouldTrigger(metadata.isAutoBackup(), config)) {
            return;
        }

        final List<Integer> dimsCopy = dimIds != null ? new ArrayList<Integer>(dimIds) : new ArrayList<Integer>();
        WORKER.submit(new Runnable() {
            @Override
            public void run() {
                runArchiveAndOffsiteJob(backupRoot, worldName, metadata, dimsCopy, config, logger);
            }
        });
    }

    private static boolean shouldTrigger(boolean isAutoBackup, StorageAndOffsiteConfig config) {
        StorageAndOffsiteConfig.ArchiveTrigger trigger = config.getArchiveTrigger();
        if (trigger == StorageAndOffsiteConfig.ArchiveTrigger.ALL) {
            return true;
        }
        if (!isAutoBackup) {
            return true;
        }
        if (trigger == StorageAndOffsiteConfig.ArchiveTrigger.EVERY_N_BACKUPS) {
            int count = AUTO_BACKUP_COUNTER.incrementAndGet();
            return count % config.getArchiveEveryNBackups() == 0;
        }
        return false;
    }

    private static void runArchiveAndOffsiteJob(
            File backupRoot,
            String worldName,
            BackupMetadata metadata,
            List<Integer> dimIds,
            StorageAndOffsiteConfig config,
            StatusLogger logger) {
        long startMs = System.currentTimeMillis();
        File archiveDir = resolveArchiveOutputDir(backupRoot, config);
        if (!archiveDir.exists() && !archiveDir.mkdirs()) {
            logWarn(logger, "Failed to create archive output dir: " + archiveDir.getAbsolutePath());
            return;
        }

        String safeWorld = sanitizeFileName(worldName);
        String archiveName = safeWorld + "_" + metadata.getBackupId() + ".zip";
        File archiveFile = new File(archiveDir, archiveName);

        try {
            exportStandaloneZip(backupRoot, metadata.getBackupId(), dimIds, archiveFile, config.getCompressionLevel());
            long elapsedMs = System.currentTimeMillis() - startMs;
            logInfo(logger, String.format(Locale.ROOT,
                    "Exported standalone archive %s (%.2f MB in %.1fs)",
                    archiveName,
                    archiveFile.length() / (1024.0 * 1024.0),
                    elapsedMs / 1000.0));
        } catch (Exception e) {
            logWarn(logger, "Failed to export standalone archive " + archiveName + ": " + e.getMessage());
            archiveFile.delete();
            return;
        }

        boolean uploadSucceeded = false;
        StorageAndOffsiteConfig.OffsiteMode mode = config.getOffsiteMode();
        if (mode != StorageAndOffsiteConfig.OffsiteMode.DISABLED) {
            try {
                if (mode == StorageAndOffsiteConfig.OffsiteMode.LOCAL_COPY) {
                    uploadViaLocalCopy(archiveFile, config, logger);
                    uploadSucceeded = true;
                } else if (mode == StorageAndOffsiteConfig.OffsiteMode.WEBDAV) {
                    uploadViaWebDav(archiveFile, config, logger);
                    uploadSucceeded = true;
                } else if (mode == StorageAndOffsiteConfig.OffsiteMode.CUSTOM_COMMAND) {
                    uploadViaCustomCommand(archiveFile, config, logger);
                    uploadSucceeded = true;
                }
            } catch (Exception e) {
                logWarn(logger, "Off-site upload (" + mode.name() + ") failed for " + archiveName + ": " + e.getMessage());
            }
        }

        if (uploadSucceeded && config.isDeleteLocalArchiveAfterUpload()) {
            if (archiveFile.delete()) {
                logInfo(logger, "Deleted local archive after successful off-site upload: " + archiveName);
            }
        } else {
            pruneOldLocalArchives(archiveDir, config.getMaxLocalArchives());
        }
    }

    /**
     * Packages a complete, standalone Minecraft world snapshot (drag-and-drop restorable)
     * from the differential archive without keeping anything in RAM.
     */
    public static void exportStandaloneZip(
            File backupRoot,
            String backupId,
            List<Integer> dimIds,
            File destZipFile,
            int compressionLevel) throws IOException {
        File wholeWorldRoot = WHOLE_WORLD_ENGINE.getWholeWorldRoot(backupRoot);
        File metaDir = WHOLE_WORLD_ENGINE.getMetaSnapshotDir(backupRoot, backupId);
        File tmpZip = new File(destZipFile.getParentFile(), destZipFile.getName() + ".tmp");

        byte[] buffer = new byte[BUFFER_SIZE];
        ZipOutputStream zos = new ZipOutputStream(new BufferedOutputStream(new FileOutputStream(tmpZip), BUFFER_SIZE));
        zos.setLevel(Math.max(1, Math.min(9, compressionLevel)));

        try {
            // 1. level.dat
            File levelDat = new File(metaDir, "level.dat");
            if (levelDat.isFile()) {
                CompressionUtils.streamFileIntoZip(levelDat, "level.dat", zos, buffer);
            }

            // 2. playerdata/
            File playerDataDir = new File(metaDir, "playerdata");
            if (playerDataDir.isDirectory()) {
                addFolderRecursive(playerDataDir, "playerdata", zos, buffer);
            }

            // 3. world_extra (either new world_extra.zip or legacy world_extra/ folder)
            File worldExtraZip = new File(metaDir, WholeWorldBackupEngine.WORLD_EXTRA_ZIP_FILE);
            if (worldExtraZip.isFile()) {
                copyZipEntriesIntoZip(worldExtraZip, zos, buffer);
            } else {
                File legacyExtraDir = WHOLE_WORLD_ENGINE.getWorldExtraDir(metaDir);
                if (legacyExtraDir.isDirectory()) {
                    addFolderRecursive(legacyExtraDir, "", zos, buffer);
                }
            }

            // 4. Resolved MCA region files for all dimensions
            for (Integer dimObj : dimIds) {
                if (dimObj == null) {
                    continue;
                }
                int dimId = dimObj.intValue();
                Map<String, String> sourceMap = ARCHIVE_LAYOUT.loadMcaSourceMap(wholeWorldRoot, dimId, backupId);
                if (sourceMap.isEmpty()) {
                    continue;
                }
                String dimPrefix;
                if (dimId == 0) {
                    dimPrefix = "region/";
                } else {
                    dimPrefix = "DIM" + dimId + "/region/";
                }
                for (String mcaName : sourceMap.keySet()) {
                    File archivedMca = ARCHIVE_LAYOUT.resolveArchivedMcaFile(wholeWorldRoot, dimId, backupId, mcaName);
                    if (archivedMca != null && archivedMca.isFile()) {
                        // Stream decompressed raw .mca into the standalone zip under its standard MC path.
                        CompressionUtils.streamFileIntoZip(archivedMca, dimPrefix + mcaName, zos, buffer);
                    }
                }
            }
        } catch (IOException ex) {
            try {
                zos.close();
            } catch (IOException ignored) {
            }
            tmpZip.delete();
            throw ex;
        }
        zos.close();
        Files.move(tmpZip.toPath(), destZipFile.toPath(), StandardCopyOption.REPLACE_EXISTING);
    }

    private static void addFolderRecursive(File dir, String relPrefix, ZipOutputStream zos, byte[] buffer)
            throws IOException {
        File[] children = dir.listFiles();
        if (children == null) {
            return;
        }
        for (File child : children) {
            String childRel = relPrefix.isEmpty() ? child.getName() : (relPrefix + "/" + child.getName());
            if (child.isDirectory()) {
                addFolderRecursive(child, childRel, zos, buffer);
            } else if (child.isFile()) {
                CompressionUtils.streamFileIntoZip(child, childRel, zos, buffer);
            }
        }
    }

    private static void copyZipEntriesIntoZip(File srcZip, ZipOutputStream zos, byte[] buffer) throws IOException {
        ZipFile zf = new ZipFile(srcZip);
        try {
            Enumeration<? extends ZipEntry> entries = zf.entries();
            while (entries.hasMoreElements()) {
                ZipEntry srcEntry = entries.nextElement();
                if (srcEntry.isDirectory()) {
                    continue;
                }
                ZipEntry dstEntry = new ZipEntry(srcEntry.getName());
                dstEntry.setTime(srcEntry.getTime());
                zos.putNextEntry(dstEntry);
                InputStream in = zf.getInputStream(srcEntry);
                try {
                    int read;
                    while ((read = in.read(buffer)) != -1) {
                        zos.write(buffer, 0, read);
                    }
                } finally {
                    in.close();
                }
                zos.closeEntry();
            }
        } finally {
            zf.close();
        }
    }

    private static void uploadViaLocalCopy(File archiveFile, StorageAndOffsiteConfig config, StatusLogger logger)
            throws IOException {
        String targetPath = config.getLocalCopyTargetDir();
        if (targetPath.isEmpty()) {
            throw new IOException("localCopyTargetDir is empty");
        }
        File targetDir = new File(targetPath);
        if (!targetDir.exists() && !targetDir.mkdirs()) {
            throw new IOException("Cannot create localCopyTargetDir: " + targetDir.getAbsolutePath());
        }
        File tmpDest = new File(targetDir, archiveFile.getName() + ".tmp");
        File finalDest = new File(targetDir, archiveFile.getName());
        Files.copy(archiveFile.toPath(), tmpDest.toPath(), StandardCopyOption.REPLACE_EXISTING);
        Files.move(tmpDest.toPath(), finalDest.toPath(), StandardCopyOption.REPLACE_EXISTING);
        logInfo(logger, "Copied archive to off-site local dir: " + finalDest.getAbsolutePath());
    }

    private static void uploadViaWebDav(File archiveFile, StorageAndOffsiteConfig config, StatusLogger logger)
            throws IOException {
        String baseUrl = config.getWebdavUrl();
        if (baseUrl.isEmpty()) {
            throw new IOException("webdavUrl is empty");
        }
        if (!baseUrl.endsWith("/")) {
            baseUrl = baseUrl + "/";
        }
        String targetUrlStr = baseUrl + archiveFile.getName();

        IOException lastError = null;
        for (int attempt = 1; attempt <= 2; attempt++) {
            HttpURLConnection conn = null;
            try {
                URL url = new URL(targetUrlStr);
                conn = (HttpURLConnection) url.openConnection();
                conn.setRequestMethod("PUT");
                conn.setDoOutput(true);
                conn.setConnectTimeout(30000);
                conn.setReadTimeout(600000);
                conn.setFixedLengthStreamingMode(archiveFile.length());
                conn.setRequestProperty("Content-Type", "application/zip");

                String user = config.getWebdavUsername();
                if (!user.isEmpty()) {
                    String creds = user + ":" + config.getWebdavPassword();
                    String encoded = encodeBase64(creds.getBytes(StandardCharsets.UTF_8));
                    conn.setRequestProperty("Authorization", "Basic " + encoded);
                }

                byte[] buffer = new byte[BUFFER_SIZE];
                InputStream in = new BufferedInputStream(new FileInputStream(archiveFile), BUFFER_SIZE);
                try {
                    OutputStream out = new BufferedOutputStream(conn.getOutputStream(), BUFFER_SIZE);
                    try {
                        int read;
                        while ((read = in.read(buffer)) != -1) {
                            out.write(buffer, 0, read);
                        }
                        out.flush();
                    } finally {
                        out.close();
                    }
                } finally {
                    in.close();
                }

                int status = conn.getResponseCode();
                if (status >= 200 && status < 300) {
                    logInfo(logger, "Uploaded archive via WebDAV (HTTP " + status + "): " + archiveFile.getName());
                    return;
                }
                lastError = new IOException("WebDAV server returned HTTP " + status + " for " + targetUrlStr);
            } catch (IOException ex) {
                lastError = ex;
            } finally {
                if (conn != null) {
                    conn.disconnect();
                }
            }
        }
        throw lastError != null ? lastError : new IOException("WebDAV upload failed");
    }

    private static void uploadViaCustomCommand(File archiveFile, StorageAndOffsiteConfig config, StatusLogger logger)
            throws IOException {
        String template = config.getCustomUploadCommand();
        if (template.isEmpty()) {
            throw new IOException("customUploadCommand is empty");
        }
        String resolved = template
                .replace("{file}", archiveFile.getAbsolutePath())
                .replace("{name}", archiveFile.getName());

        boolean isWindows = System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win");
        ProcessBuilder pb = isWindows
                ? new ProcessBuilder("cmd.exe", "/c", resolved)
                : new ProcessBuilder("/bin/sh", "-c", resolved);
        pb.redirectErrorStream(true);

        Process proc = pb.start();
        // Drain output to prevent process buffer deadlock.
        InputStream out = proc.getInputStream();
        byte[] buf = new byte[4096];
        try {
            while (out.read(buf) != -1) {
                // discard or keep minimal
            }
            boolean finished = proc.waitFor(10L, TimeUnit.MINUTES);
            if (!finished) {
                proc.destroyForcibly();
                throw new IOException("Custom upload command timed out after 10 minutes");
            }
            int code = proc.exitValue();
            if (code != 0) {
                throw new IOException("Custom upload command exited with code " + code);
            }
            logInfo(logger, "Custom off-site upload command succeeded for " + archiveFile.getName());
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
            proc.destroyForcibly();
            throw new IOException("Custom upload command interrupted", ie);
        } finally {
            try {
                out.close();
            } catch (IOException ignored) {
            }
        }
    }

    private static File resolveArchiveOutputDir(File backupRoot, StorageAndOffsiteConfig config) {
        if (!config.getArchiveOutputDir().isEmpty()) {
            return new File(config.getArchiveOutputDir());
        }
        return new File(backupRoot, ARCHIVES_DIR);
    }

    private static void pruneOldLocalArchives(File archiveDir, int maxKeep) {
        File[] files = archiveDir.listFiles();
        if (files == null || files.length <= maxKeep) {
            return;
        }
        List<File> zips = new ArrayList<File>();
        for (File f : files) {
            if (f.isFile() && f.getName().toLowerCase(Locale.ROOT).endsWith(".zip")) {
                zips.add(f);
            }
        }
        if (zips.size() <= maxKeep) {
            return;
        }
        File[] arr = zips.toArray(new File[zips.size()]);
        Arrays.sort(arr, new Comparator<File>() {
            @Override
            public int compare(File a, File b) {
                return Long.compare(a.lastModified(), b.lastModified());
            }
        });
        int toDelete = arr.length - maxKeep;
        for (int i = 0; i < toDelete; i++) {
            arr[i].delete();
        }
    }

    private static String sanitizeFileName(String raw) {
        if (raw == null || raw.trim().isEmpty()) {
            return "world";
        }
        String cleaned = raw.trim().replaceAll("[^a-zA-Z0-9._-]", "_");
        return cleaned.isEmpty() ? "world" : cleaned;
    }

    private static void logInfo(StatusLogger logger, String msg) {
        if (logger != null) {
            logger.info(msg);
        }
    }

    private static void logWarn(StatusLogger logger, String msg) {
        if (logger != null) {
            logger.warn(msg);
        }
    }

    /**
     * Pure Java 8 Base64 encoder (avoids {@code java.util.Base64} vs legacy API edge cases).
     */
    private static String encodeBase64(byte[] data) {
        final char[] alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/".toCharArray();
        StringBuilder sb = new StringBuilder(((data.length + 2) / 3) * 4);
        int i = 0;
        while (i < data.length) {
            int b0 = data[i++] & 0xFF;
            int b1 = (i < data.length) ? (data[i++] & 0xFF) : -1;
            int b2 = (i < data.length) ? (data[i++] & 0xFF) : -1;

            sb.append(alphabet[b0 >> 2]);
            if (b1 == -1) {
                sb.append(alphabet[(b0 & 0x03) << 4]);
                sb.append("==");
            } else if (b2 == -1) {
                sb.append(alphabet[((b0 & 0x03) << 4) | (b1 >> 4)]);
                sb.append(alphabet[(b1 & 0x0F) << 2]);
                sb.append('=');
            } else {
                sb.append(alphabet[((b0 & 0x03) << 4) | (b1 >> 4)]);
                sb.append(alphabet[((b1 & 0x0F) << 2) | (b2 >> 6)]);
                sb.append(alphabet[b2 & 0x3F]);
            }
        }
        return sb.toString();
    }
}
