<p align="center">
  <img src="https://logistics.aisaveworld.tech/d/share/icon.png" width="180" height="180" alt="BandwidthOptimizer 图标">
</p>

<p align="center">
  <a href="README.md">English</a> | 简体中文
</p>

# BandwidthOptimizer

BandwidthOptimizer（带宽优化）通过流式 Zstd 压缩、数据包合批以及区块和配方缓存，减少 Minecraft 整合包服务器的网络流量。玩家重连或再次经过已访问的地形时，可以复用客户端已有的数据。

在支持 HUD 指令的版本上，进服后执行 `/bandwidthoptimizer hud`，可在左上角查看实时流量和节省量。网页报告可按数据包来源拆分流量。游戏内网络检测可测量延迟和吞吐量，并在受支持的平台上报告 TCP 重传。服务端和所有连接的客户端都需要安装匹配的 BO 版本。

<p align="center">
  <a href="https://discord.gg/qdMbM9Rq6B"><img src="https://img.shields.io/badge/Discord-反馈-5865F2?style=for-the-badge&logo=discord&logoColor=white" alt="Discord"></a>
  <a href="https://www.curseforge.com/minecraft/mc-mods/bandwidthoptimizer"><img src="https://img.shields.io/badge/CurseForge-下载-F16436?style=for-the-badge&logo=curseforge&logoColor=white" alt="CurseForge"></a>
  <a href="https://modrinth.com/mod/bandwidthoptimizer"><img src="https://img.shields.io/badge/Modrinth-下载-00AF5C?style=for-the-badge&logo=modrinth&logoColor=white" alt="Modrinth"></a>
</p>

![BandwidthOptimizer 预览](https://logistics.aisaveworld.tech/p/share/function.gif)

## 主要功能

- 使用可恢复的跨帧流式 Zstd 压缩适合压缩的数据包流量。
- 通过同步的字面量与模板映射减少重复的数据包结构。
- 在不改变还原顺序的前提下批处理兼容的小数据包。
- 通过经过校验的 `full`、`ref` 与 `patch` 路径复用区块数据。
- 使用有界的客户端永久区块缓存，在重连或再次访问已接收地形时复用数据。
- 通过增量写入、分层淘汰、损坏校验和后台维护控制磁盘与内存压力。
- 在客户端轻度或深度挂机时减少仅影响显示的流量，并在恢复游玩时同步当前状态。
- 在协议切换和敏感数据包边界使用 flush、恢复或兼容路径保护原始语义。
- 提供游戏内 HUD、可上传网页报告、玩家流量历史、数据包来源归属和精确 packet-class 诊断。

## 传输设计

BandwidthOptimizer 在 Minecraft 或加载器完成数据包编码后观察完整字节。适合处理的数据包可以经过映射、批处理、压缩，或从已经验证的区块引用中复用。接收侧会在正常数据包解码前还原原始编码字节。

跨帧压缩受 sequence 和 epoch 校验保护。如果流边界缺失或无效，BO 会请求有界恢复数据并重新同步压缩流，而不是继续使用未知状态。

区块复用使用哈希校验。内存临时缓存负责单次会话内的重复流量，永久缓存则可以在重连后复用兼容的地形数据。缓存条目缺失、过期或损坏时会回退为完整数据包。

挂机流量控制分为两级。轻度挂机会在游戏仍处于前台时减少可以快速恢复的显示流量；深度挂机会在暂停、最小化或切到后台时进一步削减流量。玩家返回后，恢复策略会重新同步当前方块、实体、HUD 和已支持模组的状态。

## 性能表现

实际效果取决于整合包、玩家行为、代理结构以及主要数据包来源。旧版生产环境实测中，重型整合包的受管流量通常可以降低到原始大小的约 16-24%。

当前 5.10.30.99 架构的现有实测结果已经达到原始受管流量的约 3-11%。这比旧版基线有明显提升，但仍不代表所有服务器都能获得相同结果；最终比例取决于实际数据包构成和可复用流量占比。

已经压缩、加密、接近媒体数据或近似随机的数据可能几乎没有二次压缩空间。当继续处理收益很低或可能产生兼容风险时，BO 会优先保证数据包正确性。

部分整合包可能存在模组冲突并导致网络层异常发包。BO 无法保证削减这类异常流量，但服务器管理员可以执行 `/bandwidthoptimizer stats` 上传分析报告并定位异常来源。

## 支持版本

请下载与你的 Minecraft 版本和加载器同时匹配的构建。

| 加载器 | Minecraft | 状态 |
| --- | --- | --- |
| Forge | 1.18.2 | [Release](https://modrinth.com/mod/bandwidthoptimizer/version/UjqKykK3) |
| Forge | 1.19.2 | Release |
| Forge | 1.20.1 | Release |
| Fabric / Quilt | 1.20.1 | Release；需要 Fabric API |
| Fabric / Quilt | 1.21.1 | Release；需要 Fabric API |
| Fabric | 26.1.2 | Beta；需要 Fabric API |
| Fabric | 26.2 | Beta；需要 Fabric API |
| Fabric | 26.3 | Beta；需要 Fabric API |
| NeoForge | 1.21.1 | Release |
| NeoForge | 26.1.2 | Release |
| NeoForge | 26.2 | Beta |
| NeoForge | 26.3 | Beta |

## 安装

1. 下载与你的 Minecraft 版本和加载器匹配的 jar。
2. 将它放入服务端 `mods` 目录。
3. 在每个连接客户端安装相同版本的 BandwidthOptimizer。
4. 使用 Fabric 或 Quilt 构建时安装 Fabric API。
5. 重启服务端和客户端。

客户端与服务端必须使用兼容的 BO 网络协议，强烈建议两端始终安装完全相同的 BO 版本。

## 命令

| 命令 | 用途 |
| --- | --- |
| `/bandwidthoptimizer hud` | 开关本地客户端统计 HUD。 |
| `/bandwidthoptimizer stats` | 上传当前服务端报告并返回可点击的 BO Stats 链接，需要 OP 权限。 |
| `/bandwidthoptimizer debug` | 打开按需诊断工具，需要 OP 权限。 |

## 网页报告

使用 OP 身份执行 `/bandwidthoptimizer stats`。BO 会收集当前服务端总量、玩家与时间段流量历史、传输和缓存统计、挂机门控节省量、旁路明细以及数据包来源归属，然后返回一个可点击的 `bostats.torqueflux.com` 报告链接。

网页报告是分享带宽证据的首选方式。调查断连、解码错误或时序敏感的兼容问题时，仍然需要同时提供客户端、服务端和代理端日志。

## 配置

默认配置已经适合大多数服务器和整合包，建议先直接使用默认值。需要进阶调整的管理员，可以在完成前后对照测试后再修改自动生成的客户端和通用配置文件，并使用 BO Stats 比较结果。

通用配置位于 `config/bandwidthoptimizer-common.toml`。修改后重启，模板字典开关和容量限制请保持双端一致。Fabric 会保留现有文件，缺少的键使用默认值。

`[streaming-zstd]` 下的 `cross_frame_enabled` 默认为 `true`，控制新连接的出站压缩是否跨帧复用历史。设为 `false` 仍会逐帧压缩。`-Dbandwidthoptimizer.streamingZstd` 优先于此项。`batch_streaming_zstd_level` 默认为 4，可选 1 到 20。

旧的 `enable_batch_streaming_zstd` 默认值不代表实际运行状态，升级时不会沿用。旧版的单次压缩、引用去重、SHA-256 字典、异步编码和周期统计日志选项均已移除。旧文件中的对应键可删除。

Fabric 和 NeoForge 1.21.1 客户端在 `config/bandwidthoptimizer-client.toml` 的 `[client-chunk-cache]` 下读取缓存设置。内存预算默认 110 MiB，剩余不足 10 MiB 时开始回收。磁盘上限默认 256 MiB。旧版的缓存定时备份开关和间隔已移除。

### 配置升级

从 BO 5.11.36.179 起，所有支持的版本都可以保留客户端和服务端的现有配置升级。启动时，BO 会按默认顺序整理 `bandwidthoptimizer-common.toml` 的分组，把 `[debug]` 放在最后，并保留有效设置。顺序一致时跳过整理。NeoForge 1.21.1 从 5.11.36.178 起支持此功能。

从 5.10.35.170 升级时，NeoForge 会备份需要修正的 TOML 文件、移除废弃选项并补齐缺少的键。首次启动可能出现 `is not correct. Correcting` 提示。原配置的备份位于同一目录，例如 `bandwidthoptimizer-common-1.toml.bak`。聊天加密默认关闭。

### 聊天加密

服务器开启后，所有远程玩家都需要使用支持此功能的同版 BO。所有玩家共用一份服务器公钥。每次连接独立协商聊天密钥。

1. 服主在服务端 `config/bandwidthoptimizer-common.toml` 的 `[chat-encryption]` 段设置 `enabled = true`（默认关闭），重启服务端。
2. 首次启用会生成 `config/bandwidthoptimizer/server-private.key` 和 `config/bandwidthoptimizer/server-public.key`。**私钥仅存放在服务端，并妥善备份。** 通过可信的整合包或独立渠道分发公钥，首次安装和更换时都要核实来源。
3. 玩家将 `server-public.key` 原名放入专用客户端实例的 `config/bandwidthoptimizer/`，保留客户端 `clientEnabled = true`，重启游戏。该实例对所有远程连接都要求这份公钥。

入服默认静默。使用 `/bo chat status` 或 `/bandwidthoptimizer chat status` 查询当前连接的聊天加密状态。认证完成前发送的消息会被拦截，请在认证完成后重发。缺少公钥、身份不匹配或等待 15 秒仍未确认时，连接会断开。请向服主核实公钥和网络情况。确认目标服无需加密后，可在客户端主配置的 `[chat-encryption]` 段设置 `clientEnabled = false` ，保留公钥，重启游戏后重连。服务端设置 `enabled = false` 后重启即可关闭。

NeoForge 会从旧 `bandwidthoptimizer-chat.toml` 补齐主配置缺失的聊天选项。之后只需编辑主配置。

服务端重启会复用原身份。文件缺失一份或两者不匹配时，应恢复配套备份。需要轮换时，停服并安全移走两份文件，重启生成新身份，再向所有玩家分发新公钥。旧测试版的个人密钥不能用作公钥。升级时移出 `config/bandwidthoptimizer-chat-client.key`，安装服务器公钥。原 `players` 名单已取消，`enabled = true` 对全服生效。

BO 用 Ed25519 验证服务器身份，使用临时 X25519 密钥协商和双向 AES-GCM 保护 PLAY 阶段的原版玩家聊天。服务器可以读取和记录聊天。玩家身份认证、`/login` 等命令、系统消息和其他模组的数据包仍由原有机制处理。

## 兼容性

已测试整合包：

- Create Delight
- Brass Concerto
- Mechanomania

已单独验证兼容的模组：

- Create
- Aeronautics
- Cobblemon
- Voxy
- AutoFish

已验证的代理链路：

- Velocity

不兼容的网络优化模组：

- Not Enough Bandwidth（NEB）
- Not Enough Bandwidth Legacy（NEBL）
- Krypton Reno

这些模组与 BO 注入了相同的网络传输或压缩链路，功能相互重叠并产生冲突，不能同时安装。

这些结果适用于实际测试过的版本和链路，不代表覆盖所有可能的模组组合。

当某条优化路径无法安全维持原始语义时，BO 会使用经过校验的回退或恢复路径。提交兼容性报告时，请附上 Minecraft 版本、加载器、BO 版本、相关客户端/服务端/代理日志，以及可用的 BO Stats 报告链接。

## 从源码构建 NeoForge 1.21.1

这个目标把 TorqueAPI 运行库内嵌在 BO 中。玩家无需另装 TorqueAPI。其他模组已内嵌旧版 TorqueAPI 时，旧版仍会出现在模组列表里。

开发时先在 TorqueAPI 的 Gradle 8 工程执行 `:layer-neoforge-1.21.1:gameLibraryJar`，版本须与 [torqueVersion](project/neoforge/1.21.1/gradle.properties) 一致。然后在 BO 根目录运行以下命令，将路径替换为自己的 TorqueAPI 源码目录。

```powershell
.\gradlew.bat :neoforge-1.21.1:build -PtorqueRoot=E:/path/to/TorqueAPI
```

也可以设置环境变量 `TORQUE_API_ROOT`，或在 BO 根目录未纳入版本控制的 `local.properties` 中写入 `torqueRoot=E:/path/to/TorqueAPI`。构建会核对[受信任的 SHA-256](gradle/bo-trusted-dependencies.properties)。快照变更时，先复核新产物，再一起重新构建使用该快照的宿主模组。

## 许可证

本项目使用 GNU LGPL 2.1 或任何更高版本（`LGPL-2.1-or-later`）许可证。
