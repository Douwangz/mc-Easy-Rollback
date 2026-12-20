# Changelog

All notable changes to **Easy Rollback** will be documented in this file.

## [0.1.3] - 2026-12-20

### Added
- **Undo Rollback via Pre-Rollback Safety Snapshot**:
  - Before executing any whole-world or partial-chunk rollback, the server automatically captures a full-world safety backup into the **Auto Backups** tab labeled `[回档前]` / `[回檔前]` / `[Pre-Rollback]` (protected from immediate retention pruning), allowing instant one-click undo if a rollback was triggered by mistake.
- **Interactive Visual Chunk Map Selector for Partial-Chunk Backups**:
  - Upgraded `GuiCreateBackupScreen` across all 5 versions (`Forge 1.7.10 / 1.12.2 / 1.16.5 / 1.20.1`, `Fabric 1.20.1`) with a live `11×11` top-down terrain minimap (`4×4` block samples per chunk using real `MapColor` / `MaterialColor` with elevation shading), cyan player position dot, `N` compass indicator, translucent green selected area + golden border, and live hover chunk coordinates.
  - Supports 3 effortless ways to shift the target area: **left-click any chunk** on the map, **`WASD` / Arrow keys** (`R` / `Space` to recenter), or the right-side **D-pad (`↑ ↓ ← →` + `回中`)**, with selectable sizes `1x1`, `3x3`, `5x5`, and `9x9` plus live block coordinate range readout.
- **Tech Modpack & Small Server Disk Compression Optimization** (enabled by default, 100% backwards-compatible):
  - Transparent GZIP compression for archived differential `.mca` files (`.mca.gz`, configurable deflate level `1–9`, default `4`) with automatic decompression on hot rollback.
  - Packs `world_extra/` mod/quest progression data into a single `world_extra.zip` (typically 80%–92% smaller than raw JSON/SNBT folders) while preserving legacy `world_extra/` restore compatibility.
  - Automatically excludes common modpack map/cache/other-backup bloat folders (`dynmap`, `bluemap`, `journeymap`, `xaero*`, `voxelmap`, `schematics`, `litematica`, `aroma1997backup`, etc.) + configurable `extraExcludedFolders`.
  - Low-disk-space guard (`minFreeDiskSpaceMB`, default `512` MB): triggers emergency auto-backup pruning before snapshotting and safely skips auto-backup if disk remains critically low.
- **Async Standalone `.zip` Archiving & Off-Site Cloud Backup** (zero external dependencies, low-priority background daemon thread):
  - Exports drag-and-drop restorable standalone `.zip` world archives on configurable triggers (`MANUAL_ONLY`, `ALL`, `EVERY_N_BACKUPS`).
  - Supports 3 off-site delivery modes: `LOCAL_COPY` (NAS / secondary disk / cloud sync folder), `WEBDAV` (pure-JDK streaming HTTP `PUT` with Basic Auth for Jianguoyun, Alist, Nextcloud, OwnCloud, Koofr), and `CUSTOM_COMMAND` (`rclone`, `ossutil`, `coscli`, `aws s3`, `scp` via `{file}` / `{name}` placeholders), plus optional `deleteLocalArchiveAfterUpload` for small VPS SSDs.
- **Automated GitHub Releases CI**:
  - Pushing any `v*` tag now automatically builds all 5 version jars, generates `SHA256SUMS.txt`, and publishes a GitHub Release with all assets attached.

## [0.1.2] - 2026-12-17

### Fixed
- **Quest Books, Advancements & Global Mod Progression True Hot Rollback**:
  - Added generic world-scoped progression & mod-state snapshotting (`world_extra/`) in `WholeWorldBackupEngine` covering `ftbquests/`, `ftbteams/`, `ftbchunks/`, `betterquesting/`, `HardcoreQuesting/`, `advancements/`, `stats/`, `data/*.dat`, `enderstorage/`, `AE2/`, `computer/`, etc., while strictly excluding region/dimension/backup/config directories and protecting `data/easyrollback_index.dat` & `data/easyrollback_permissions.dat`.
  - Added reflection-based `ModDataHotReloadBridge` across all 5 mod versions (`Forge 1.7.10`, `1.12.2`, `1.16.5`, `1.20.1`, `Fabric 1.20.1`) with zero hard dependencies:
    - Flushes `FTB Quests` (`saveNow()`), `FTB Teams`, `Better Questing` (`saveDatabases()`), `HQM`, Vanilla `Advancements`/`Stats`, and `WorldSavedData`/`SavedData` before creating a whole-world backup.
    - Hot-reloads restored quest progress and global world data in memory **after** `PlayerStateManager` finishes saving player NBT (preventing `playerList.saveAll()` from overwriting restored files), and pushes live client sync packets (`SyncQuestsMessage` + `SyncTeamDataMessage` for FTB Quests, `NetQuestSync` for Better Questing, and `PlayerAdvancements.reload` + `flushDirty` for Vanilla/modded advancements) so quest books reflect rolled-back progress immediately without restarting.

## [0.1.1] - 2026-12-10

### Fixed
- **AE2 & Multi-Mod Power/Network Grid Hot Rollback**:
  - Refactored all 5 hot-rollback engines (`Forge 1.7.10`, `1.12.2`, `1.16.5`, `1.20.1`, and `Fabric 1.20.1`) to a **Three-Phase Atomic Commit** (`Unload All` -> `Write All Blocks/Lighting/ForgeCaps` -> `Register All TileEntities/Entities/TileTicks + ChunkEvent.Load`), preventing cross-chunk ME cable/power networks from disconnecting or colliding with stale `TileEntity` instances at the same coordinates.
  - Fixed `1.20.1` (`Forge` & `Fabric`) `BlockEntity` registration during hot rollback by using `LevelChunk.addAndRegisterBlockEntity` instead of `setBlockEntity`, restoring `BlockEntityTicker`s, `GameEventListener`s, and `BlockEntity.onLoad()` hooks required by AE2, Mekanism, Create, Thermal, Powah, etc.
  - Expanded `1.16.5` and `1.20.1` loaded-chunk scanning across all `ChunkHolder` maps (`updatingChunkMap`, `visibleChunkMap`, `pendingUnloads`) to include non-ticking `FULL` border chunks between simulation distance and render distance.
  - Added `T+0`, `T+2`, and `T+10` post-rollback neighbor block handshakes and client `BlockEntity` re-sync passes so external energy cables and AE2 `TickHandler.onReady()` grid nodes connect reliably and refresh client channel/power indicators.
  - Fixed `1.12.2` (`removeEntityDangerously`) and `1.16.5` (`despawn`) entity cleanup to immediately free `entitiesByUuid` without death drops so same-UUID archived entities (villagers, item frames, Immersive Engineering wires, contraptions) respawn cleanly on the same tick.
  - Added force-loaded chunk snapshot persistence (`forced_chunks.properties`) to wake remote chunk-loaded power plants after `.mca` restoration.

## [0.1.0] - 2026-12-09

### Added
- **Multi-version architecture**:
  - Pure Java 8 `core/` module (`IRollbackBackend`, differential MCA backup engine, whole-world & partial-chunk snapshot engines, retention policy, GUI state controller, and `LangText` i18n transport).
  - Version adapters for **Minecraft 1.7.10 (Forge)**, **1.12.2 (Forge)**, **1.16.5 (Forge)**, **1.20.1 (Forge)**, and **1.20.1 (Fabric)**.
- **In-game Pause Menu GUI**:
  - Collision-safe injection of the **Rollback Manager** button into the ESC pause screen (swapped cleanly above "Save and Quit") plus an optional unbound hotkey.
  - Polished dark slate-glass UI with separate **Manual Backups** and **Auto Backups** tabs, 32x32 world-view FBO thumbnails, inline `[回档]` `[重命名]` `[删除]`, bottom-right batch-delete controls, and scrollbar.
- **Whole-World & Partial-Chunk Backup / Hot Rollback**:
  - Whole-world differential `.mca` backups covering all loaded dimensions, `level.dat`, `playerdata/`, online player NBT snapshots, and (on 1.20.1) `entities/*.mca` & `poi/*.mca`.
  - Partial-chunk backups (`3x3`, `5x5`, `9x9`) around the player with prominent game-balance warnings.
  - Hot rollback without restarting the server or kicking players: temporary chunk force-loading, safe disk flush & Windows `RegionFile` handle release, intact raw NBT restoration (preserving third-party mod TileEntity/Entity/Player NBT), client chunk + block-entity resync packets, and pre-rollback server-wide chat countdown.
  - **Strategy A** anti-duplication guard for post-backup brand-new players (resets them to Overworld spawn with cleared inventory/ender-chest/XP and prunes post-backup offline `.dat` files).
- **Auto-Backup, Permissions & Localization**:
  - `ServerTick` scheduled auto-backups (defaults: skip when empty = ON, max backups = 10, 10s pre-backup chat warning with editable sender prefix & message).
  - Host/owner-only initial permissions with in-game grant/revoke management (`GuiPermissionScreen`).
  - Crash-safe `WorldSavedData`/`SavedData` persistence (`formatVersion = 1` read-only guard) + atomic manifest commits and startup disk recovery.
  - Full localization following game language (`en_us`, `zh_cn`, `zh_tw`).
