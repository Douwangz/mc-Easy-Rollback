package com.easyrollback.core.model;

/**
 * Version-independent result of a rollback or backup-related operation.
 */
public final class RollbackResult {

    private final boolean success;
    private final String message;
    private final int affectedChunks;

    public RollbackResult(boolean success, String message, int affectedChunks) {
        this.success = success;
        this.message = message != null ? message : "";
        this.affectedChunks = Math.max(0, affectedChunks);
    }

    public static RollbackResult ok(String message, int affectedChunks) {
        return new RollbackResult(true, message, affectedChunks);
    }

    public static RollbackResult fail(String message) {
        return new RollbackResult(false, message, 0);
    }

    public boolean isSuccess() {
        return success;
    }

    public String getMessage() {
        return message;
    }

    public int getAffectedChunks() {
        return affectedChunks;
    }
}
