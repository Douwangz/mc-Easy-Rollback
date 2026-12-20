package com.easyrollback.core.backup;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Performs transactional replacement of {@code .mca} files in a target {@code region/}
 * directory using temporary staging files and rollback backups.
 *
 * <p>Callers must flush pending world writes and release any open region file handles
 * before invoking {@link #replaceFiles(File, Map)}.
 */
public final class McaSafeReplacer {

    private static final String TMP_SUFFIX = ".er_tmp";
    private static final String PRE_BAK_SUFFIX = ".er_pre_bak";

    private static final class ReplacedEntry {
        final Path targetPath;
        final Path preBakPath;
        final boolean hadExistingTarget;

        ReplacedEntry(Path targetPath, Path preBakPath, boolean hadExistingTarget) {
            this.targetPath = targetPath;
            this.preBakPath = preBakPath;
            this.hadExistingTarget = hadExistingTarget;
        }
    }

    public void replaceFiles(File targetRegionDir, Map<String, File> sourceMcaFiles) throws IOException {
        if (targetRegionDir == null) {
            throw new IOException("Target region directory is null");
        }
        if (!targetRegionDir.exists() && !targetRegionDir.mkdirs()) {
            throw new IOException("Cannot create target region directory: " + targetRegionDir.getAbsolutePath());
        }
        if (sourceMcaFiles == null || sourceMcaFiles.isEmpty()) {
            return;
        }

        // Pre-validate all source files before mutating anything in targetRegionDir.
        for (Map.Entry<String, File> entry : sourceMcaFiles.entrySet()) {
            File src = entry.getValue();
            if (src == null || !src.isFile() || !src.canRead()) {
                throw new IOException("Missing or unreadable backup MCA file for " + entry.getKey()
                        + ": " + (src != null ? src.getAbsolutePath() : "null"));
            }
        }

        List<ReplacedEntry> applied = new ArrayList<ReplacedEntry>(sourceMcaFiles.size());
        List<Path> tempPaths = new ArrayList<Path>(sourceMcaFiles.size());

        try {
            for (Map.Entry<String, File> entry : sourceMcaFiles.entrySet()) {
                String mcaName = entry.getKey();
                Path srcPath = entry.getValue().toPath();
                Path targetPath = new File(targetRegionDir, mcaName).toPath();
                Path tmpPath = new File(targetRegionDir, mcaName + TMP_SUFFIX).toPath();
                Path preBakPath = new File(targetRegionDir, mcaName + PRE_BAK_SUFFIX).toPath();

                tempPaths.add(tmpPath);
                if (entry.getValue().getName().endsWith(BackupArchiveLayout.GZIP_SUFFIX)) {
                    CompressionUtils.gzipDecompress(entry.getValue(), tmpPath.toFile());
                } else {
                    Files.copy(srcPath, tmpPath, StandardCopyOption.REPLACE_EXISTING);
                }

                boolean existed = Files.exists(targetPath);
                if (existed) {
                    Files.move(targetPath, preBakPath, StandardCopyOption.REPLACE_EXISTING);
                }

                // Record before moving tmp -> target so rollback handles partial state cleanly.
                applied.add(new ReplacedEntry(targetPath, preBakPath, existed));
                Files.move(tmpPath, targetPath, StandardCopyOption.REPLACE_EXISTING);
            }

            // All replacements succeeded; clean up pre-rollback backups.
            for (ReplacedEntry item : applied) {
                if (item.hadExistingTarget) {
                    Files.deleteIfExists(item.preBakPath);
                }
            }
        } catch (IOException ex) {
            rollbackApplied(applied, tempPaths);
            throw ex;
        }
    }

    private static void rollbackApplied(List<ReplacedEntry> applied, List<Path> tempPaths) {
        for (Path tmp : tempPaths) {
            try {
                Files.deleteIfExists(tmp);
            } catch (IOException ignored) {
                // Best-effort cleanup.
            }
        }
        for (int i = applied.size() - 1; i >= 0; i--) {
            ReplacedEntry item = applied.get(i);
            try {
                if (item.hadExistingTarget && Files.exists(item.preBakPath)) {
                    Files.move(item.preBakPath, item.targetPath, StandardCopyOption.REPLACE_EXISTING);
                } else {
                    Files.deleteIfExists(item.targetPath);
                }
            } catch (IOException ignored) {
                // Best-effort rollback.
            }
        }
    }
}
