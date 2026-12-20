## Easy Rollback v0.1.3

本次更新重点面向**科技整合包与小型服务器**，新增**撤销回档、可视化区块选择地图、磁盘透明压缩与防爆盘保护、后台独立 `.zip` 归档及异地云备份**，全 5 个平台同步发布。

### 新功能与优化

1. **撤销回档（防误操作安全网）**
   - 每次执行全服或部分区块回档前，自动在「自动备份」栏生成一份带有 `[回档前]` / `[Pre-Rollback]` 标记的全服安全快照（受保留策略保护），回档错时间点可直接一键撤回。
2. **部分区块备份 — 实时可视化地形小地图**
   - 新增 `11×11` 实时俯视地形小地图，直观显示玩家当前位置（青色圆点）、正北方向与绿色选区框。
   - 支持 **鼠标左键点击区块**、**`WASD` / 方向键**（`R` / `Space` 快速回中）或右侧 **方向按钮** 自由移动选区；支持 `1x1` / `3x3` / `5x5` / `9x9` 尺寸切换与实时方块坐标范围显示。
3. **科技包 & 小服磁盘占用大幅优化（默认开启，100% 兼容旧存档）**
   - 差异 `.mca` 区域文件自动 GZIP 压缩为 `.mca.gz`（回档时透明解压），`world_extra/` 模组与任务书数据打包压缩为 `world_extra.zip`（体积通常缩小 80%–92%）。
   - 自动排除常见地图/缓存/其他备份模组目录（`dynmap`、`bluemap`、`journeymap`、`xaero*`、`voxelmap`、`schematics`、`litematica`、`aroma1997backup` 等），支持配置追加 `extraExcludedFolders`。
   - 新增 **低磁盘空间熔断保护**（`minFreeDiskSpaceMB`，默认 512 MB），防止小容量云服务器爆盘导致存档损坏。
4. **后台异步 `.zip` 归档 + 异地云备份（零依赖、不卡服）**
   - 低优先级后台线程流式打包独立可还原 `.zip` 存档（支持 `MANUAL_ONLY` / `ALL` / `EVERY_N_BACKUPS` 触发）。
   - 内置三种异地传输模式：`LOCAL_COPY`（NAS / 网盘同步目录）、`WEBDAV`（坚果云 / Alist / Nextcloud / OwnCloud 原生流式直传）、`CUSTOM_COMMAND`（支持 `rclone` / `ossutil` / `coscli` / `aws s3` / `scp`），可选上传后自动删除本地 `.zip`。

### 下载说明（客户端与服务端均需安装）

| Minecraft 版本 | 加载器 | 文件名 |
| --- | --- | --- |
| **1.7.10** | Forge 10.13.4+ | `easyrollback-forge-1.7.10-0.1.3.jar` |
| **1.12.2** | Forge 14.23.5+ | `easyrollback-forge-1.12.2-0.1.3.jar` |
| **1.16.5** | Forge 36.2+ | `easyrollback-forge-1.16.5-0.1.3.jar` |
| **1.20.1** | Forge 47.1+ | `easyrollback-forge-1.20.1-0.1.3.jar` |
| **1.20.1** | Fabric (+ Fabric API) | `easyrollback-fabric-1.20.1-0.1.3.jar` |

完整 SHA-256 校验值见附件 `SHA256SUMS.txt`。
