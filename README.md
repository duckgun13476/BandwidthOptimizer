<p align="center">
  <img src="https://logistics.aisaveworld.tech/d/share/icon.png" width="180" height="180" alt="BandwidthOptimizer icon">
</p>

<p align="center">
  English | <a href="README.zh-CN.md">简体中文</a>
</p>

# BandwidthOptimizer

## Building

Use `build.cmd` on Windows or `./build.sh` on POSIX to package all supported
versions; both default to `packageAllVersions`. An optional owner-local config
at `~/.gradle/nexus-build.properties` may contain only:

```properties
baseUrl=https://nexus.example.org/repository
```

Without that file, the build uses the project's official repositories. A Nexus
dependency-transfer failure may fall back online once; `--offline` never goes
online. Use the native Gradle wrapper directly for `publish`, `run*`, or `test`
tasks. Nested Gradle processes require the owner's machine-level init bridge;
third-party checkouts without it are not promised full Nexus routing for child
processes. Per-repository routing requires Gradle 5.1+; older child wrappers
continue using their official repositories.

BandwidthOptimizer reduces network traffic on modded Minecraft servers with
streaming Zstd compression, packet batching, and chunk and recipe caching.
Revisiting terrain or reconnecting can reuse data already on the client.

On builds with the HUD command, run `/bandwidthoptimizer hud` after joining a
server to show live traffic and bandwidth savings in the upper-left corner.
Web reports break down traffic by packet source. The in-game network test measures latency and throughput and
reports TCP retransmissions where supported. Install matching BO builds on the
server and all connecting clients.

<p align="center">
  <a href="https://discord.gg/qdMbM9Rq6B"><img src="https://img.shields.io/badge/Discord-Feedback-5865F2?style=for-the-badge&logo=discord&logoColor=white" alt="Discord"></a>
  <a href="https://www.curseforge.com/minecraft/mc-mods/bandwidthoptimizer"><img src="https://img.shields.io/badge/CurseForge-Download-F16436?style=for-the-badge&logo=curseforge&logoColor=white" alt="CurseForge"></a>
  <a href="https://modrinth.com/mod/bandwidthoptimizer"><img src="https://img.shields.io/badge/Modrinth-Download-00AF5C?style=for-the-badge&logo=modrinth&logoColor=white" alt="Modrinth"></a>
</p>

![BandwidthOptimizer preview](https://logistics.aisaveworld.tech/p/share/function.gif)

## Main Features

- Compresses suitable packet traffic with recoverable cross-frame streaming
  Zstd.
- Reduces repeated packet structures through synchronized literal and template
  mapping.
- Batches compatible small packets without changing their restored order.
- Reuses chunk data through verified `full`, `ref`, and `patch` transport paths.
- Keeps a bounded persistent client chunk cache for reuse after reconnecting or
  revisiting previously received terrain.
- Uses incremental cache writes, tiered retention, corruption checks, and
  background maintenance to limit disk and memory pressure.
- Reduces presentation-only traffic while a client is lightly or deeply idle,
  then restores current state when play resumes.
- Preserves protocol transitions and sensitive packet boundaries through flush,
  recovery, or compatibility paths.
- Provides an in-game HUD, uploadable web reports, per-player traffic history,
  packet-source attribution, and exact packet-class diagnostics.

## Transport Design

BandwidthOptimizer observes complete packet bytes after Minecraft or the loader
has encoded them. Suitable packets may be mapped, batched, compressed, or served
from a verified chunk reference. On the receiving side, BO restores the original
encoded bytes before normal packet decoding continues.

Cross-frame compression is protected by sequence and epoch validation. If a
stream boundary is missing or invalid, BO requests a bounded recovery payload and
resynchronizes the stream instead of continuing with unknown state.

Chunk reuse is hash-verified. Temporary in-memory reuse handles repeated traffic
during a session, while the persistent cache can reuse compatible terrain data
after reconnecting. Invalid, missing, or stale cache entries fall back to a full
packet.

Idle traffic reduction has two states. Light idle reduces quickly recoverable
presentation traffic while the game remains in the foreground. Deep idle applies
stronger reduction when the game is paused, minimized, or left in the background,
with recovery policies restoring current block, entity, HUD, and supported mod
state when the player returns.

## Performance

Results depend on the modpack, player activity, proxy topology, and dominant
packet sources. Older production measurements commonly reduced managed traffic
to roughly 16-24% of its original size in heavily modded environments.

Current measurements for the 5.10.30.99 architecture have reduced managed
traffic to about 3-11% of its original size. This is a substantial improvement
over the older baseline, but it is not a guaranteed result for every server; the
final ratio depends on packet composition and the amount of reusable traffic.

Already-compressed, encrypted, media-like, or near-random payloads may have little
additional compression potential. BO prioritizes packet correctness when further
processing would provide little benefit or create compatibility risk.

Some modpacks may contain mod conflicts that cause abnormal network packets. BO
cannot guarantee meaningful reduction of this abnormal traffic, but server
operators can run `/bandwidthoptimizer stats` to upload an analysis report and
locate its source.

## Supported Versions

Choose the build matching both the Minecraft version and loader.

| Loader | Minecraft | Status |
| --- | --- | --- |
| Forge | 1.18.2 | [Release](https://modrinth.com/mod/bandwidthoptimizer/version/UjqKykK3) |
| Forge | 1.19.2 | Release |
| Forge | 1.20.1 | Release |
| Fabric / Quilt | 1.20.1 | Release; requires Fabric API |
| Fabric / Quilt | 1.21.1 | Release; requires Fabric API |
| Fabric | 26.1.2 | Beta; requires Fabric API |
| Fabric | 26.2 | Beta; requires Fabric API |
| Fabric | 26.3 | Beta; requires Fabric API |
| NeoForge | 1.21.1 | Release |
| NeoForge | 26.1.2 | Release |
| NeoForge | 26.2 | Beta |
| NeoForge | 26.3 | Beta |

## Installation

1. Download the jar matching your Minecraft version and loader.
2. Install it in the server `mods` directory.
3. Install the same BandwidthOptimizer version on every connecting client.
4. Install Fabric API when using a Fabric or Quilt build.
5. Restart the server and clients.

Client and server builds must use compatible BO network protocols. Keeping the
exact same BO version on both sides is strongly recommended.

## Commands

| Command | Purpose |
| --- | --- |
| `/bandwidthoptimizer hud` | Toggles the local client statistics HUD. |
| `/bandwidthoptimizer stats` | Uploads the current server report and returns a clickable BO Stats link. Requires OP permission. |
| `/bandwidthoptimizer debug` | Opens the on-demand diagnostic tools. Requires OP permission. |

## Web Reports

Run `/bandwidthoptimizer stats` as an operator. BO collects the current server
totals, player and time-period traffic history, transport and cache statistics,
idle-gate savings, bypass details, and packet-source attribution. The command
uploads the report and returns a clickable `bostats.torqueflux.com` viewer link.

The report page is the preferred way to share bandwidth evidence. Client, server,
and proxy logs are still required when investigating disconnects, decoder errors,
or timing-sensitive compatibility problems.

## Configuration

The default configuration is designed to be appropriate for most servers and
modpacks. Start with the defaults. Advanced administrators can tune the generated
client and common configuration files after comparing BO Stats reports before
and after a controlled test.

Restart after editing `config/bandwidthoptimizer-common.toml`. Match the template
dictionary switch and capacity limits on both endpoints. Fabric preserves existing
files and uses defaults for missing keys.

Under `[streaming-zstd]`, `cross_frame_enabled` defaults to `true` and controls
whether new connections reuse outbound compression history across frames. Set it
to `false` to compress each frame independently. The JVM property
`-Dbandwidthoptimizer.streamingZstd` takes precedence. The compression level
`batch_streaming_zstd_level` defaults to 4 and accepts values from 1 to 20.

The old `enable_batch_streaming_zstd` default did not reflect actual behavior,
so upgrades ignore it. You can remove that key and the obsolete one-shot Zstd,
reference deduplication, SHA-256 dictionary, asynchronous encoding and periodic
statistics logging options from older files.

Fabric and NeoForge 1.21.1 clients read `[client-chunk-cache]` in `config/bandwidthoptimizer-client.toml`.
The default memory budget is 110 MiB. Recycling starts when less than 10 MiB
remains. The disk budget defaults to 256 MiB. The periodic cache backup switch
and interval have been removed.

### Upgrading configuration

Starting with BO 5.11.36.179, keep your existing client and server configuration
on all supported versions. At startup, BO restores the default section order
in `bandwidthoptimizer-common.toml`, with `[debug]` last. It preserves valid
settings and skips sorting when the order already matches. NeoForge 1.21.1
has supported this since 5.11.36.178.

When upgrading from 5.10.35.170, NeoForge backs up TOML files that need
correction, removes obsolete options and fills in missing keys. You may see
`is not correct. Correcting` on the first startup. Look for the original
configuration in the same directory, for example in
`bandwidthoptimizer-common-1.toml.bak`. Chat encryption remains off by default.

### Optional chat encryption

When enabled, all remote players need the same compatible BO build. Everyone installs the same server public key. Each connection negotiates independent chat keys.

1. Set `enabled = true` under `[chat-encryption]` in the server's `config/bandwidthoptimizer-common.toml` (off by default) and restart the server.
2. The first enabled startup creates `config/bandwidthoptimizer/server-private.key` and `config/bandwidthoptimizer/server-public.key`. **Keep the private key on the server and back it up securely.** Distribute the public key through a trusted modpack or a separate trusted channel. Verify its source on first install and on every replacement.
3. Players put `server-public.key` in `config/bandwidthoptimizer/` in a dedicated client instance, leave `clientEnabled = true`, and restart the game. This instance requires that identity for all remote connections.

Joining is silent. Use `/bo chat status` or `/bandwidthoptimizer chat status` to check the current connection. Messages sent before authentication are blocked. Send them again once authentication completes. A missing public key, an identity mismatch or a 15-second authentication timeout disconnects the client. Check the public key and connection with the administrator. Once you confirm the server allows ordinary chat, set `clientEnabled = false` under `[chat-encryption]` in the client's `config/bandwidthoptimizer-common.toml`. Then restart the game and reconnect. Keep the public key. Server admins can disable encryption with `enabled = false` and a restart.

On NeoForge, BO imports missing chat settings from the old `bandwidthoptimizer-chat.toml`. Use the common config for subsequent edits.

The server reuses its identity on restart. Restore a matching backup if one file is missing or the pair is inconsistent. To rotate the identity, stop the server, securely move both files aside, restart and distribute the new public key to everyone. When upgrading from the personal-key test build, move `config/bandwidthoptimizer-chat-client.key` aside and install the server public key. The old `players` list is retired. Enabling encryption now covers the whole server.

BO authenticates the server with Ed25519 and uses ephemeral X25519 key agreement and directional AES-GCM encryption for vanilla player chat during PLAY. The server can read and log chat. Player authentication, commands such as `/login`, system messages and mod-specific packets retain their existing handling.

## Compatibility

Tested modpacks:

- Create Delight
- Brass Concerto
- Mechanomania

Individually verified mods:

- Create
- Aeronautics
- Cobblemon
- Voxy
- AutoFish

Verified proxy integration:

- Velocity

Incompatible network optimization mods:

- Not Enough Bandwidth (NEB)
- Not Enough Bandwidth Legacy (NEBL)
- Krypton Reno

These mods inject into the same network transport or compression chain as BO.
Their overlapping functionality conflicts and they must not be installed together.

These results apply to the tested versions and paths. They do not guarantee every
possible mod combination.

When BO cannot safely preserve an optimization path, it uses a verified fallback
or recovery path. Compatibility reports should include the Minecraft version,
loader, BO version, relevant client/server/proxy logs, and a BO Stats report link
when available.

## Building NeoForge 1.21.1 from source

BO embeds the TorqueAPI runtime on this target. Players need no separate installation. An older TorqueAPI mod bundled by another host can still appear in the mod list.

Run `:layer-neoforge-1.21.1:gameLibraryJar` in TorqueAPI’s Gradle 8 runner using the [pinned version](project/neoforge/1.21.1/gradle.properties). Then run this command from the BO root with the path to your TorqueAPI checkout.

```powershell
.\gradlew.bat :neoforge-1.21.1:build -PtorqueRoot=E:/path/to/TorqueAPI
```

You can also set `TORQUE_API_ROOT` or add `torqueRoot=E:/path/to/TorqueAPI` to the ignored `local.properties` file at the BO root. The build checks the [trusted SHA-256](gradle/bo-trusted-dependencies.properties). When a snapshot changes, review the new artifact and rebuild all hosts using that snapshot together.

## License

This project is licensed under GNU LGPL 2.1 or any later version
(`LGPL-2.1-or-later`).
