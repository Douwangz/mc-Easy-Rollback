package com.easyrollback.core.api;

import com.easyrollback.core.model.BackupMetadata;
import com.easyrollback.core.model.RollbackRequest;
import com.easyrollback.core.model.RollbackResult;
import java.util.List;

/**
 * Version-agnostic backend contract for backup and rollback operations.
 *
 * <p>Each Minecraft/Forge version adapter (such as {@code forge-1.7.10}) implements
 * this interface using its own world storage, chunk loading, and networking APIs.
 *
 * <p><strong>Compatibility Disclaimer:</strong> Hot chunk replacement assumes
 * single-threaded server tick execution on the main server thread. Multithreaded
 * or asynchronous chunk-loading / tick-threading mods (e.g. TickThreading or custom
 * async world-I/O patches) may conflict with region file locking and chunk reload sync.
 */
public interface IRollbackBackend {

    int getSupportedFormatVersion();

    List<BackupMetadata> listBackups(int dimensionId);

    List<BackupMetadata> listAllBackups();

    BackupMetadata createManualBackup(int dimensionId, String note);

    BackupMetadata createPartialChunkBackup(
            int dimensionId,
            int minChunkX,
            int maxChunkX,
            int minChunkZ,
            int maxChunkZ,
            String note);

    BackupMetadata createAutoBackup(int dimensionId, String note);

    RollbackResult renameBackup(int dimensionId, String backupId, String newName);

    RollbackResult deleteBackup(String backupId);

    RollbackResult deleteBackups(List<String> backupIds);

    RollbackResult executeRollback(RollbackRequest request);
}
