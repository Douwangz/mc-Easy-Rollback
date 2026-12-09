package com.easyrollback.core.backup;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Detects changed {@code r.<x>.<z>.mca} files inside a dimension's {@code region/} directory.
 *
 * <p>Uses a fast size + lastModified check before falling back to SHA-256 hashing so
 * unmodified regions are skipped without unnecessary disk reads.
 */
public final class McaDiffDetector {

    private static final Pattern MCA_PATTERN = Pattern.compile("^r\\.-?\\d+\\.-?\\d+\\.mca$");
    private static final int BUFFER_SIZE = 65536;

    public static final class DiffResult {
        private final Map<String, McaFileFingerprint> currentFingerprints;
        private final List<File> changedFiles;

        public DiffResult(Map<String, McaFileFingerprint> currentFingerprints, List<File> changedFiles) {
            this.currentFingerprints = Collections.unmodifiableMap(currentFingerprints);
            this.changedFiles = Collections.unmodifiableList(changedFiles);
        }

        public Map<String, McaFileFingerprint> getCurrentFingerprints() {
            return currentFingerprints;
        }

        public List<File> getChangedFiles() {
            return changedFiles;
        }
    }

    public DiffResult detectChanges(File regionDir, Map<String, McaFileFingerprint> previousFingerprints)
            throws IOException {
        Map<String, McaFileFingerprint> current = new LinkedHashMap<String, McaFileFingerprint>();
        List<File> changed = new ArrayList<File>();

        if (regionDir == null || !regionDir.isDirectory()) {
            return new DiffResult(current, changed);
        }

        File[] files = regionDir.listFiles();
        if (files == null) {
            return new DiffResult(current, changed);
        }

        Map<String, McaFileFingerprint> prevMap = previousFingerprints != null
                ? previousFingerprints
                : Collections.<String, McaFileFingerprint>emptyMap();

        for (File file : files) {
            if (!file.isFile()) {
                continue;
            }
            String name = file.getName();
            if (!MCA_PATTERN.matcher(name).matches()) {
                continue;
            }

            long size = file.length();
            long mtime = file.lastModified();
            McaFileFingerprint prev = prevMap.get(name);

            if (prev != null && prev.getSizeBytes() == size && prev.getLastModifiedMillis() == mtime
                    && !prev.getSha256Hex().isEmpty()) {
                current.put(name, prev);
                continue;
            }

            String sha256 = computeSha256(file);
            McaFileFingerprint next = new McaFileFingerprint(name, size, mtime, sha256);
            current.put(name, next);

            if (prev == null || !sha256.equals(prev.getSha256Hex())) {
                changed.add(file);
            }
        }

        return new DiffResult(current, changed);
    }

    public static String computeSha256(File file) throws IOException {
        MessageDigest digest;
        try {
            digest = MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 algorithm unavailable", e);
        }

        byte[] buffer = new byte[BUFFER_SIZE];
        InputStream in = new FileInputStream(file);
        try {
            int read;
            while ((read = in.read(buffer)) != -1) {
                digest.update(buffer, 0, read);
            }
        } finally {
            in.close();
        }

        byte[] hash = digest.digest();
        StringBuilder sb = new StringBuilder(hash.length * 2);
        for (byte b : hash) {
            int v = b & 0xFF;
            if (v < 0x10) {
                sb.append('0');
            }
            sb.append(Integer.toHexString(v));
        }
        return sb.toString();
    }
}
