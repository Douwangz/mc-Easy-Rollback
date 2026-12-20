# Easy Rollback

> 无需输入任何指令，通过 ESC 暂停菜单中的 **回档管理** 按钮，即可在游戏中完成全游戏进程备份、局部区块备份、自动定时备份与**不重启、不踢出玩家**的热回档。
>
> *An in-game GUI world backup & hot-rollback mod for Minecraft Forge & Fabric — no commands required.*

---

## 支持版本与下载矩阵

请前往 GitHub **Releases** 页面下载对应游戏版本与加载器的 `.jar` 文件，放入 `mods/` 文件夹即可（双端均需安装）。

| Minecraft 版本 | 加载器 | 最低 Java | 额外依赖 | 发布文件 |
| --- | --- | --- | --- | --- |
| **1.7.10** | Forge 10.13.4+ | Java 8 | 无 | `easyrollback-forge-1.7.10-0.1.3.jar` |
| **1.12.2** | Forge 14.23.5+ | Java 8 | 无 | `easyrollback-forge-1.12.2-0.1.3.jar` |
| **1.16.5** | Forge 36.2+ | Java 8+ | 无 | `easyrollback-forge-1.16.5-0.1.3.jar` |
| **1.20.1** | Forge 47.1+ | Java 17 | 无 | `easyrollback-forge-1.20.1-0.1.3.jar` |
| **1.20.1** | Fabric | Java 17 | Fabric API | `easyrollback-fabric-1.20.1-0.1.3.jar` |

---

## 核心功能

- **ESC 暂停菜单直接打开**：自动将“回档管理”按钮注入暂停菜单（支持自定义快捷键，默认未绑定不冲突）。
- **手动备份（双模式）**：
  - **整个游戏存档（默认推荐）**：差异备份所有已加载维度的 `.mca` 区域、`level.dat`、离线 `playerdata/`、在线玩家完整 NBT（含模组扩展数据），1.20.1 额外覆盖 `entities/` 与 `poi/`。
  - **部分区块存档**：内置 **11×11 实时地形小地图选择器**，支持点击 / `WASD` / 方向键 / 右侧方向按钮移动选区与 `1x1` / `3x3` / `5x5` / `9x9` 范围切换（附带游戏平衡提示）。
- **撤销回档（防误操作）**：每次执行回档前自动在“自动备份”中保存一份 `[回档前]` 全服安全快照，误回档可一键撤回。
- **科技包 & 小服磁盘优化 + 异地云备份**：默认 GZIP 压缩差异 `.mca` 并 ZIP 打包 `world_extra` 模组/任务书数据、内置低磁盘熔断保护；支持后台异步导出独立 `.zip` 存档并通过 **本地同步目录 / WebDAV（坚果云、Alist、Nextcloud）/ 自定义命令（rclone、OSS、COS、S3）** 自动上传异地备份。
- **可视化管理面板**：
  - **手动备份 / 自动备份** 分栏显示。
  - 备份瞬间自动截取纯净世界视角作为 **32x32 缩略图** 预览。
  - 支持行内 **回档 / 重命名（仅手动备份）/ 删除**，以及右下角 **批量删除**。
- **服务器热回档（不重启、不踢人）**：
  - 回档前全服广播可配置的倒计时提醒。
  - 临时强加载并冻结受影响区块，安全释放 Windows `RegionFile` 文件锁，完整恢复方块、容器/方块实体（保留所有第三方模组 NBT）、实体与全部玩家背包状态；然后向客户端重发区块与方块实体同步包。
  - **防刷物品策略（Strategy A）**：对备份时间点之后才首次加入的新玩家，回档后重置至主世界出生点并清空其背包/末影箱/经验。
- **自动备份与保留策略**：
  - 默认 **无人在线不自动保存**，**自动保留最近 10 个**，备份前 10 秒聊天栏提示（支持自定义发送者名称与提示内容）。
- **权限管理与多语言**：
  - 初始仅房主/腐竹拥有备份与回档权限，支持游戏内图形化授权/撤销其他玩家。
  - 内置 `zh_cn`（简体中文）、`zh_tw`（繁体中文）、`en_us`（English），自动跟随游戏语言切换。

---

## 安装与权限说明

1. **单人 / 局域网联机**：将对应版本的 `.jar` 放入客户端 `mods/` 文件夹；房主默认拥有全部权限，其他玩家需要房主在“权限管理”面板中授权。
2. **独立服务器（Dedicated Server）**：服务端与客户端 `mods/` 均需放入对应版本的 `.jar`。服务端默认由 OP 等级 4 的管理员作为 Owner，也可在配置文件中指定 `ownerName`。
3. **配置文件位置**：
   - Forge 1.7.10 / 1.12.2：`config/easyrollback.cfg`
   - Forge 1.16.5 / 1.20.1：`config/easyrollback-common.toml`
   - Fabric 1.20.1：`config/easyrollback.properties`

---

## 仓库架构

```text
├── core/           # 纯 Java 8 版本无关核心（差异 MCA 引擎、保留策略、GUI 状态机、LangText）
├── forge-1.7.10/   # Minecraft 1.7.10 Forge 适配层
├── forge-1.12.2/   # Minecraft 1.12.2 Forge 适配层
├── forge-1.16.5/   # Minecraft 1.16.5 Forge 适配层
├── forge-1.20.1/   # Minecraft 1.20.1 Forge 适配层
└── fabric-1.20.1/  # Minecraft 1.20.1 Fabric 适配层
```

---

## 从源码构建

需要本机同时安装 **JDK 8**（用于 1.7.10 / 1.12.2 / 1.16.5 编译目标）与 **JDK 17**（用于运行 Gradle 8.5 及构建 1.20.1）。

```powershell
# 1.7.10 Forge (根工程)
.\gradlew.bat :forge-1.7.10:build

# 1.12.2 / 1.16.5 / 1.20.1 Forge & 1.20.1 Fabric (进入对应子目录执行)
cd forge-1.12.2 ; ..\gradlew.bat build
cd forge-1.16.5 ; ..\gradlew.bat build
cd forge-1.20.1 ; ..\gradlew.bat build
cd fabric-1.20.1 ; ..\gradlew.bat build
```

---

## 兼容性声明

- 备份与热回档均完整保留原版及第三方模组的方块实体、实体与玩家 NBT。
- **异步区块 / 多线程优化模组提示**：热回档依赖主线程刷新存档与释放 `RegionFile` 文件句柄；如果整合包中安装了深度修改区块 I/O 或多线程异步区块加载的模组（例如 Fabric 1.20.1 的 **C2ME**，或 1.7.10 / 1.12.2 的多线程 Tick / 异步区块补丁），可能与在线替换 `.mca` 文件产生锁或状态冲突。建议在正式服使用前先在测试环境验证整合包兼容性。

## License

[MIT License](LICENSE)
