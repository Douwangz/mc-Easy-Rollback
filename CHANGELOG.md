# Changelog

All notable changes to **Easy Rollback** will be documented in this file.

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
