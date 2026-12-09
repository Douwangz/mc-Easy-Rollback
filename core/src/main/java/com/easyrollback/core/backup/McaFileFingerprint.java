package com.easyrollback.core.backup;

import java.util.Objects;

/**
 * Immutable fingerprint for a single {@code r.x.z.mca} region file.
 */
public final class McaFileFingerprint {

    private final String fileName;
    private final long sizeBytes;
    private final long lastModifiedMillis;
    private final String sha256Hex;

    public McaFileFingerprint(String fileName, long sizeBytes, long lastModifiedMillis, String sha256Hex) {
        this.fileName = fileName != null ? fileName : "";
        this.sizeBytes = Math.max(0L, sizeBytes);
        this.lastModifiedMillis = lastModifiedMillis;
        this.sha256Hex = sha256Hex != null ? sha256Hex : "";
    }

    public String getFileName() {
        return fileName;
    }

    public long getSizeBytes() {
        return sizeBytes;
    }

    public long getLastModifiedMillis() {
        return lastModifiedMillis;
    }

    public String getSha256Hex() {
        return sha256Hex;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof McaFileFingerprint)) {
            return false;
        }
        McaFileFingerprint that = (McaFileFingerprint) o;
        return sizeBytes == that.sizeBytes
                && lastModifiedMillis == that.lastModifiedMillis
                && fileName.equals(that.fileName)
                && sha256Hex.equals(that.sha256Hex);
    }

    @Override
    public int hashCode() {
        return Objects.hash(fileName, Long.valueOf(sizeBytes), Long.valueOf(lastModifiedMillis), sha256Hex);
    }
}
