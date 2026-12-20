package com.easyrollback.core.backup;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.Enumeration;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

/**
 * Pure Java 8 streaming GZIP and ZIP utilities for shrinking differential MCA snapshots
 * and tech-modpack {@code world_extra/} progression/config data with minimal RAM usage.
 */
public final class CompressionUtils {

    private static final int BUFFER_SIZE = 65536;

    private CompressionUtils() {
    }

    private static final class ConfigurableGzipOutputStream extends GZIPOutputStream {
        ConfigurableGzipOutputStream(OutputStream out, int bufferSize, int level) throws IOException {
            super(out, bufferSize);
            this.def.setLevel(level);
        }
    }

    /**
     * Atomically GZIP-compresses {@code srcFile} into {@code destGzFile} using the given
     * deflate level (1-9). Returns the resulting compressed file size in bytes.
     */
    public static long gzipCompress(File srcFile, File destGzFile, int level) throws IOException {
        File parent = destGzFile.getParentFile();
        if (parent != null && !parent.exists() && !parent.mkdirs()) {
            throw new IOException("Failed to create parent dir for compressed file: " + parent.getAbsolutePath());
        }
        File tmpFile = new File(parent, destGzFile.getName() + ".tmp");
        byte[] buffer = new byte[BUFFER_SIZE];
        InputStream in = new BufferedInputStream(new FileInputStream(srcFile), BUFFER_SIZE);
        try {
            OutputStream out = new ConfigurableGzipOutputStream(
                    new BufferedOutputStream(new FileOutputStream(tmpFile), BUFFER_SIZE),
                    BUFFER_SIZE,
                    clampLevel(level));
            try {
                int read;
                while ((read = in.read(buffer)) != -1) {
                    out.write(buffer, 0, read);
                }
            } finally {
                out.close();
            }
        } catch (IOException ex) {
            tmpFile.delete();
            throw ex;
        } finally {
            in.close();
        }
        Files.move(tmpFile.toPath(), destGzFile.toPath(), StandardCopyOption.REPLACE_EXISTING);
        return destGzFile.length();
    }

    /**
     * Decompresses a GZIP-compressed file into {@code destFile}.
     */
    public static void gzipDecompress(File srcGzFile, File destFile) throws IOException {
        File parent = destFile.getParentFile();
        if (parent != null && !parent.exists() && !parent.mkdirs()) {
            throw new IOException("Failed to create parent dir for decompressed file: " + parent.getAbsolutePath());
        }
        byte[] buffer = new byte[BUFFER_SIZE];
        InputStream in = new GZIPInputStream(new BufferedInputStream(new FileInputStream(srcGzFile), BUFFER_SIZE), BUFFER_SIZE);
        try {
            OutputStream out = new BufferedOutputStream(new FileOutputStream(destFile), BUFFER_SIZE);
            try {
                int read;
                while ((read = in.read(buffer)) != -1) {
                    out.write(buffer, 0, read);
                }
            } finally {
                out.close();
            }
        } finally {
            in.close();
        }
    }

    /**
     * Copies raw or GZIP-compressed {@code srcFile} directly into an open {@link ZipOutputStream}
     * entry without creating any intermediate temporary files on disk.
     */
    public static void streamFileIntoZip(File srcFile, String entryName, ZipOutputStream zos, byte[] buffer)
            throws IOException {
        ZipEntry entry = new ZipEntry(entryName.replace('\\', '/'));
        entry.setTime(srcFile.lastModified());
        zos.putNextEntry(entry);
        InputStream rawIn = new BufferedInputStream(new FileInputStream(srcFile), BUFFER_SIZE);
        InputStream in = srcFile.getName().toLowerCase(Locale.ROOT).endsWith(".gz")
                ? new GZIPInputStream(rawIn, BUFFER_SIZE)
                : rawIn;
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

    /**
     * Packs all eligible world-root mod/progression folders into a single compressed ZIP archive.
     * Typically achieves 80%-92% size reduction on JSON/SNBT/NBT mod data (FTB Quests, BetterQuesting,
     * EnderStorage, AE2, advancements, stats, data/*.dat).
     */
    public static long zipWorldExtraFolders(
            File worldRootDir,
            File destZipFile,
            int level,
            Set<String> extraExcludedFolders) throws IOException {
        if (worldRootDir == null || !worldRootDir.isDirectory() || destZipFile == null) {
            return 0L;
        }
        File[] children = worldRootDir.listFiles();
        if (children == null || children.length == 0) {
            return 0L;
        }
        File parent = destZipFile.getParentFile();
        if (parent != null && !parent.exists() && !parent.mkdirs()) {
            throw new IOException("Failed to create dir for world_extra.zip: " + parent.getAbsolutePath());
        }

        File tmpZip = new File(parent, destZipFile.getName() + ".tmp");
        byte[] buffer = new byte[BUFFER_SIZE];
        int addedFiles = 0;

        ZipOutputStream zos = new ZipOutputStream(new BufferedOutputStream(new FileOutputStream(tmpZip), BUFFER_SIZE));
        zos.setLevel(clampLevel(level));
        boolean success = false;
        try {
            for (File child : children) {
                String name = child.getName();
                if (!child.isDirectory() || WholeWorldBackupEngine.isExcludedWorldRootFolder(name, extraExcludedFolders)) {
                    continue;
                }
                addedFiles += addDirectoryToZip(child, name, zos, buffer);
            }
            success = true;
        } finally {
            try {
                zos.close();
            } catch (IOException ignored) {
            }
            if (!success) {
                tmpZip.delete();
            }
        }

        if (addedFiles == 0) {
            tmpZip.delete();
            return 0L;
        }
        Files.move(tmpZip.toPath(), destZipFile.toPath(), StandardCopyOption.REPLACE_EXISTING);
        return destZipFile.length();
    }

    private static int addDirectoryToZip(File dir, String relPrefix, ZipOutputStream zos, byte[] buffer) {
        File[] children = dir.listFiles();
        if (children == null || children.length == 0) {
            return 0;
        }
        int count = 0;
        for (File child : children) {
            String childName = child.getName();
            String childRel = relPrefix + "/" + childName;
            if (child.isDirectory()) {
                count += addDirectoryToZip(child, childRel, zos, buffer);
            } else if (child.isFile() && !WholeWorldBackupEngine.isProtectedOrTransientFile(childRel, childName)) {
                try {
                    ZipEntry entry = new ZipEntry(childRel);
                    entry.setTime(child.lastModified());
                    zos.putNextEntry(entry);
                    InputStream in = new BufferedInputStream(new FileInputStream(child), BUFFER_SIZE);
                    try {
                        int read;
                        while ((read = in.read(buffer)) != -1) {
                            zos.write(buffer, 0, read);
                        }
                    } finally {
                        in.close();
                    }
                    zos.closeEntry();
                    count++;
                } catch (IOException ignored) {
                    // Skip transient locked files without aborting backup.
                }
            }
        }
        return count;
    }

    /**
     * Restores a {@code world_extra.zip} archive back into {@code worldRootDir}, pruning
     * post-backup files inside the archived root folders while strictly protecting
     * Easy Rollback's own index/permission files and blocking Zip Slip traversal.
     */
    public static int unzipWorldExtraFolders(
            File srcZipFile,
            File worldRootDir,
            Set<String> extraExcludedFolders) {
        if (srcZipFile == null || !srcZipFile.isFile() || worldRootDir == null || !worldRootDir.isDirectory()) {
            return 0;
        }
        int restored = 0;
        byte[] buffer = new byte[BUFFER_SIZE];
        try {
            String canonicalRoot = worldRootDir.getCanonicalPath();
            if (!canonicalRoot.endsWith(File.separator)) {
                canonicalRoot = canonicalRoot + File.separator;
            }

            ZipFile zipFile = new ZipFile(srcZipFile);
            try {
                Set<String> archivedRootFolders = new HashSet<String>();
                Set<String> archivedRelFiles = new HashSet<String>();

                Enumeration<? extends ZipEntry> scan = zipFile.entries();
                while (scan.hasMoreElements()) {
                    ZipEntry entry = scan.nextElement();
                    if (entry.isDirectory()) {
                        continue;
                    }
                    String rel = normalizeZipPath(entry.getName());
                    int slash = rel.indexOf('/');
                    if (slash <= 0) {
                        continue;
                    }
                    String rootFolder = rel.substring(0, slash);
                    if (WholeWorldBackupEngine.isExcludedWorldRootFolder(rootFolder, extraExcludedFolders)) {
                        continue;
                    }
                    archivedRootFolders.add(rootFolder);
                    archivedRelFiles.add(rel.toLowerCase(Locale.ROOT));
                }

                // Prune files created after the backup inside mirrored root folders.
                for (String rootFolder : archivedRootFolders) {
                    pruneDirAgainstSet(new File(worldRootDir, rootFolder), rootFolder, archivedRelFiles);
                }

                // Extract all archived entries safely.
                Enumeration<? extends ZipEntry> entries = zipFile.entries();
                while (entries.hasMoreElements()) {
                    ZipEntry entry = entries.nextElement();
                    if (entry.isDirectory()) {
                        continue;
                    }
                    String rel = normalizeZipPath(entry.getName());
                    int slash = rel.indexOf('/');
                    if (slash <= 0) {
                        continue;
                    }
                    String rootFolder = rel.substring(0, slash);
                    String fileName = rel.substring(rel.lastIndexOf('/') + 1);
                    if (WholeWorldBackupEngine.isExcludedWorldRootFolder(rootFolder, extraExcludedFolders)
                            || WholeWorldBackupEngine.isProtectedOrTransientFile(rel, fileName)) {
                        continue;
                    }

                    File outFile = new File(worldRootDir, rel);
                    String canonicalOut = outFile.getCanonicalPath();
                    if (!canonicalOut.startsWith(canonicalRoot)) {
                        // Zip Slip guard.
                        continue;
                    }

                    File parent = outFile.getParentFile();
                    if (parent != null && !parent.exists() && !parent.mkdirs()) {
                        continue;
                    }
                    try {
                        InputStream in = zipFile.getInputStream(entry);
                        try {
                            OutputStream out = new BufferedOutputStream(new FileOutputStream(outFile), BUFFER_SIZE);
                            try {
                                int read;
                                while ((read = in.read(buffer)) != -1) {
                                    out.write(buffer, 0, read);
                                }
                            } finally {
                                out.close();
                            }
                        } finally {
                            in.close();
                        }
                        restored++;
                    } catch (IOException ignored) {
                        // Best-effort per-file restore.
                    }
                }
            } finally {
                zipFile.close();
            }
        } catch (IOException ignored) {
            // Non-fatal; caller handles remaining restore steps.
        }
        return restored;
    }

    private static void pruneDirAgainstSet(File dir, String relPrefix, Set<String> archivedRelLower) {
        if (dir == null || !dir.isDirectory()) {
            return;
        }
        File[] children = dir.listFiles();
        if (children == null) {
            return;
        }
        for (File child : children) {
            String childName = child.getName();
            String childRel = relPrefix + "/" + childName;
            if (WholeWorldBackupEngine.isProtectedOrTransientFile(childRel, childName)) {
                continue;
            }
            if (child.isDirectory()) {
                pruneDirAgainstSet(child, childRel, archivedRelLower);
                File[] rem = child.listFiles();
                if (rem != null && rem.length == 0) {
                    child.delete();
                }
            } else if (child.isFile()) {
                if (!archivedRelLower.contains(childRel.toLowerCase(Locale.ROOT))) {
                    child.delete();
                }
            }
        }
    }

    private static String normalizeZipPath(String raw) {
        String s = raw.replace('\\', '/');
        while (s.startsWith("/")) {
            s = s.substring(1);
        }
        return s;
    }

    private static int clampLevel(int level) {
        if (level < 1) {
            return 1;
        }
        return Math.min(level, 9);
    }
}
