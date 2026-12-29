#### v5.11.37.190-release

1. Fixed the BO HUD disappearing when RPG-HUD replaces the hotbar. Use `/bandwidthoptimizer hud` to show the panel above other HUD elements or hide it again.
2. On Android launchers such as FCL, BO now loads the matching Zstd native library from the launcher's private cache when available.
3. If BO's network transport fails to initialize, multiplayer login now stops with a message identifying the affected side and explaining how to report the problem.
4. Corrected resource pack metadata on Fabric 26.3 and resource and data pack metadata on NeoForge 26.1.2, 26.2, and 26.3.
5. On NeoForge 1.21.1, BO now bundles TorqueAPI without adding a separate mod list entry. Other mods can still provide an older TorqueAPI version.

#### v5.11.36.185-release

1. Fixed missing block updates after returning from background idle on Fabric 1.21.1, 26.1.2, 26.2, and 26.3. Players now see the latest blocks without reconnecting.
2. Reduced memory allocations during streaming Zstd compression and decompression.
3. Batched chunk acknowledgements on streaming connections to send fewer network frames.
4. Added eight missing Brazilian Portuguese translations for chat encryption status and disconnect messages.
5. Shared more code across Minecraft versions and loaders and removed obsolete network and cache code.

Thanks to Elec-Koi for co-developing the Zstd and chunk acknowledgement optimizations.

#### v5.11.36.180-release

Hotfix: Fixed singleplayer worlds failing to open when chat encryption is enabled and the client only has a server public key. Remote LAN players still authenticate when the host requires encrypted chat.

#### v5.11.36.179-release

1. Extended optional player chat encryption and `/bo chat status` to all supported builds.
2. Reset transport state during backend reconfiguration on Minecraft 1.21.1 and 26.x.
3. Organized existing configuration sections across loaders, with `[debug]` last.
4. Reduced out-of-order chunk delivery under cache pressure. Includes the fixes from 5.11.36.178.

#### v5.11.36.178-release

1. Added optional player chat encryption for NeoForge 1.21.1. Check with `/bo chat status`.
2. Fixed backend switching issues and delayed Sable block updates.
3. Optimized recipe caching, packet recovery and chunk transfers.
4. Simplified configuration and automatically organized existing settings.

#### v5.10.35.170-release

1. Add BandwidthOptimizer support for NeoForge 26.3.
2. Honor the persistent recipe delta setting on Fabric 26. Identify recipe sync packets across runtime mappings, skip hashing ineligible packets, and reuse the raw payload digest.
3. Limit default decoder diagnostics to a 2 KiB payload prefix while retaining the full packet length. Explicit packet capture still uses its configured limit.
4. Fix legacy Voxy mixin warnings with Sodium by registering the mixins only when the legacy Voxy renderer is available.
5. Preserve WATUT screenshot reuse across unchanged GUI heartbeats on Forge 1.20.1 and NeoForge 1.21.1.
6. Reduce duplicate Extra Delight vat and chiller updates on NeoForge 1.21.1.
7. Share compatibility adapters and Minecraft 26 transport code across supported targets, and retry explicit HTTP 401 responses in the publishing tools.

#### v5.10.33.161-release

1. Preserve network analysis reports when a slow connection leaves a throughput phase incomplete.
2. Fix long client commands on Fabric 26.1.2, 26.2, and 26.3.
3. Fix BO peer verification through Velocity on Fabric 26.1.2, 26.2, and 26.3.
4. Guard streaming compression reset against a connection closing during recovery.
5. Show where to upload a saved report manually when automatic upload fails.

#### v5.10.33.160-release

1. Support transport packets up to 64 MiB and warn about packets over 8 MiB with source information when available.
2. Remove active-play entity movement gating to avoid irregular movement updates and visible stutter.
3. Update the embedded TorqueAPI to 1.3.3.
4. Add bounded latency sampling tasks that can be queried by ID, allowing RCON integrations to retrieve player results after sampling completes.
5. Add player latency commands with current samples, timed averages and high-latency intervals. Operators and the server console can target a player or all online players.
6. Expand bounded connection-failure diagnostics in `failures.jsonl` with connection, player and decoder context, and improve failure classification while preserving normal disconnect silence.

#### v5.10.33.156-release

1. Fix login timeouts with Polymer-based mods, including Graves, by preserving the active compression session and queued packets across GameJoin while refreshing world caches. The shared lifecycle fix applies across supported loaders.(thanks to Filipovnica)
2. Preserve partial network-analysis evidence when a test times out, so incomplete tests can still report the observations collected.
3. Localize network-analysis command feedback.
4. Preserve Gradle arguments and Unix wrapper execution in build entry points.

#### v5.10.33.155-release

1. Add opt-in in-game network analysis with automatic sampling after joining, measured speeds and latency, TCP retransmission statistics, localized results, and compact charts with peak and hover readouts. TCP observations cover the measured socket segment, not the entire proxy path or an exact physical packet-loss rate.
2. Reduce repeated chunk-reference metadata with acknowledged compact IDs, and fix reference conflicts when proxies replace backends while keeping the client connection. Preserve exact FULL fallback and recovery.
3. Refresh eligible loaded chunk-cache entries after updates, preserve native section-buffer padding, and show successful updated-cache reuse in the HUD with bounded metadata.
4. Require compatible BO on both client and server across all supported loaders, rejecting missing or incompatible peers during connection setup.
5. Reduce chunk snapshot and transport encoding allocations, and avoid redundant NeoForge splitter encoding for verified vanilla movement packets while retaining custom-codec fallback.
6. Reuse identical complete WATUT GUI images and replay them safely to fresh viewers, with bounded caches and separate client/server savings counters.
7. Skip unchanged TAB headers and footers, combine redundant CreateSifter updates, and combine adjacent complete LightmansCurrency bank snapshots within supported trades while preserving final state and packet ordering.
8. Add finer entity and LightmansCurrency traffic breakdowns, optimization counters, localized reports, and explicit observation periods.
9. Silence confirmed local quits, move ordinary connection-close details to DEBUG, and retain bounded asynchronous failure summaries independently of detailed diagnostic sample limits.

#### v5.10.33.154-release

1. Fix compact chunk-reference dictionary conflicts when a proxy replaces the backend while keeping the client connection. Scope bindings to the backend session and prevent delayed acknowledgements from confirming unrelated IDs.
2. Refresh eligible loaded chunk-cache entries after updates and show successful updated-cache reuse in the HUD, with bounded metadata and exact FULL recovery.
3. Preserve native section-buffer padding when rebuilding cache entries, restoring exact cache matches on affected versions.

#### v5.10.33.153-release

1. Reduce repeated chunk-cache reference metadata with acknowledged, connection-scoped compact IDs and bounded bindings, preserving exact FULL fallback and recovery. Actual wire savings depend on workload and compression.
2. Require BandwidthOptimizer with a matching network protocol on both client and server across all supported loaders; reject missing or incompatible peers during connection setup.

#### v5.10.32.152-release

1. Reduce repeated copies and buffer growth during transport batch, packet-header and template encoding, preserving packet order, wire format and recovery ownership.

#### v5.10.32.151-release

1. Silence confirmed local quits and move ordinary connection-close details to DEBUG.
2. Save ongoing connection-failure summaries in BO's diagnostics directory, independently of detailed diagnostic sample limits, with asynchronous bounded writes and file rotation.

#### v5.10.32.150-release

1. Reduce chunk snapshot and synchronous transport encoding allocations while preserving packet order and payload contents.
2. Avoid redundant NeoForge splitter encoding for verified bounded vanilla motion and head-rotation packets; retain native splitting for custom codecs.
3. Skip unchanged TAB header/footer updates and combine redundant CreateSifter processing updates.
4. Combine adjacent complete LightmansCurrency bank snapshots within supported item trades, preserving final balances, complete logs and other packet ordering.
5. Add entity and LightmansCurrency traffic breakdowns, optimization counters and localized report details; separate exact WATUT client reuse savings.

#### v5.10.32.141-release

1. Reuse identical complete WATUT GUI images on supported Forge and NeoForge integrations, preserving self delivery and fresh-viewer updates with bounded frame caches.
2. Replay complete WATUT images only to nearby players in the same dimension on login, keeping image fragments out of persistent status snapshots.
3. Add WATUT image, status and mouse traffic counters, separate client/server reuse savings, and localized report details with explicit observation periods.

#### v5.10.32.140-release

1. Fixed Create mechanical bearing synchronization inside moving or rotating Sable sub-levels.

Thanks to kalium (chidayuyu-stack) for BandwidthSableFix(pr 33).

#### v5.10.32.139-release

Changes since the last public release, v5.10.30.134. Includes the fixes previously tested as builds 135, 137, and 138.

1. Fixed recipe synchronization ordering during BO cache negotiation so recipe-book unlocks and later packets cannot overtake the recipe table, restoring craftable candidates and recipe auto-fill. Preserve original encoded bytes when releasing queued packets.
2. Reserve bounded FULL replay data before advertising chunk REF/PATCH dependencies; send FULL when recovery storage is unavailable, and retain unanswered recovery data until response or disconnect.
3. Release original batch payloads and redundant fallback/frame copies before asynchronous socket writes finish, reducing memory retained during outbound congestion while preserving exact delivery and completion accounting.
4. Identify heavy custom-payload channels even when they first appear after the bounded source table fills. Report recent logical bytes, packet counts, connection backlog, and unattributed traffic explicitly.
5. Added outbound socket queue admission limits: 128 MiB per connection and 512 MiB of globally managed unfinished wire charge. Exceeding a budget closes the triggering connection and reports the reason and recent producers. Keep reservations until actual write completion or closure, including when the caller cancels its completion promise. Large traffic that continues draining is not blocked solely for its cumulative volume.
6. Replaced normal-play off-screen entity suppression with short, exact relative-movement coalescing, removing the old turn-back teleport recovery behavior. No fixed bandwidth reduction is claimed.
7. Let Sable-related entities and their riding relationships pass through entity gates without merging or rebuilding movement packets, preserving Sable coordinate metadata while retaining BO transport compression.
8. Abort BO startup when its bundled private Zstd runtime is missing or damaged, with source location and expected/actual length and SHA-256 in the error. Automatically repair damaged extracted disk-cache copies when the bundled runtime is intact.
9. Added Fabric 26.1.2 and 26.2 beta builds and consolidated shared cross-version sources and verification tasks.
10. Improved BO report source attribution and JVM metrics, large-report viewing, and recipe-analysis localization in BO Stats.

Thanks to ILICH-Iliq for collaborating on the recipe synchronization fix.

#### v5.10.30.134-release

1. Preserved traffic history across BO upgrades and added version-aware BO Stats reporting, filtering, and chart boundaries; reports created before version tracking are grouped under `< 133`.
2. Added bounded inbound packet provenance to connection-close diagnostics so third-party packet handling failures can be distinguished from BO transport failures without recording payload contents.
3. Added a configurable persistent chunk-cache disk limit with a 256 MiB default and safe offline cleanup.
4. Added persistent recipe synchronization deltas so unchanged recipe sets can be reused across reconnects and small recipe changes send only compact differences.
5. Reduced foreground traffic from off-screen entity updates while preserving timely state recovery when entities return to view.
6. Reduced WATUT dynamic GUI traffic without bypassing BO transport compression.
7. Stabilized KeepAlive grace compatibility across supported loaders and game versions.
8. Preserved server-session traffic totals across player reconnects and clarified HUD traffic composition percentages.
9. Hardened transport envelope, template dictionary, fragment reassembly, and chunk patch decoding against malformed or oversized input.
10. Added bounded decoder evidence for diagnosing recursive chunk NBT failures without recording full player payloads.
11. Added recoverable KeepAlive stall handling while preserving normal login and disconnect semantics.
12. Bounded replay retention and unified client chunk-cache memory accounting to prevent long-session memory growth.
13. Published idle-gate state safely across network threads.
14. Removed Create world and entity reads from Netty encoding paths.
15. Made persistent-manifest gating generation-safe, preserving FIFO order across re-entry, stale completion, timeout, overflow, and connection close.
16. Hardened release dependency verification and retained shared regression compatibility across all supported Netty versions.
17. Added OP-only commands to list, add, and remove persistent proxy control channels without restarting the server.
18. Separated tested modpacks, individually verified mods, and proxy integrations, and documented incompatible network optimization mods that inject into the same transport or compression chain.
19. Bounded BO Stats upload responses and server resources, added queued local retries, and safely merged retained report history.
20. Bounded persistent-cache inflation, active-session growth, retained peer state, adaptive bypass learning, and reconnect attempts.
21. Hardened residual transport lifecycle and streaming recovery state so failed or closed sessions cannot retain unbounded work.
22. Isolated diagnostic capture disk I/O from network processing and bounded diagnostics to active Minecraft sessions.
23. Corrected server-cache HUD share accounting so displayed cache contribution cannot exceed its measured traffic basis.

#### v5.10.30.112-release

1. Added stable NeoForge 26.2.0.75 runtime compatibility.
2. Fixed a Create block-entity update race after its source block entity is removed.
3. Cleaned obsolete legacy persistent-cache ZIP archives after successful V2 migration and normal retention eviction.
4. Marked conflicting Hari chunk transport mods as incompatible.
5. Fixed legacy Forge Gson report decoding that could crash repeated server stops (#28).

#### v5.10.30.109-release

1. Lowered the Fabric 1.21.1 Fabric API requirement while retaining the typed networking API used by BO.
2. Fixed Fabric transport carrier re-entry in integrated worlds and corrected Fabric runtime dependency packaging.
3. Fixed the embedded Windows Zstd runtime loader and cleaned obsolete native fallback directories.
4. Reused bounded direct Zstd workspaces and recovery sessions to prevent direct-memory allocation churn during large synchronization bursts.
5. Optimized Create contraption reference resolution and preserved external connection-close causes in diagnostics.
6. Added exact command-tree de-duplication and timed clientbound burst diagnostics.
7. Added compatibility for Potato proxy protocol messages.

#### v5.10.30.104-release

1. Fixed streaming epoch transitions that could disconnect clients while preserving recovery for genuinely missing frames.

#### v5.10.30.103-release

1. Fixed oversized fragmented transport frames that could cause decoder errors and disconnect players (#24).
2. Added automatic recovery from supported transient connection losses.
3. Reduced server memory pressure by sharing immutable chunk snapshot data across cache access updates.
4. Prevented stale client payload tasks from running after protocol changes or disconnects.
5. Rejected non-Minecraft HTTP probes before packet decoding.
6. Compacted hourly traffic reports into daily files to reduce filesystem clutter.
7. Bounded diagnostic output to prevent repeated failures from flooding logs.

#### v5.10.30.99-release

1. Fixed streaming recovery after late acknowledgements and preserved pending recovery data across timeouts and opposite-direction resets.
2. Fixed re-entrant batch flushing from closing a second streaming epoch during recovery.
3. Added tiered persistent cache retention and bounded maintenance, with recovery for interrupted migrations, crashes, and reconnects.
4. Preserved chunk packet order while persistent cache entries are prepared and fixed transient Voxy holes during renderer handoff.
5. Reduced persistent cache CPU and disk overhead by reusing hot indexes and writing only changed cache data.
6. Improved BO Stats with interactive charts, per-player history, manual uploads, clickable links, and clearer memory reporting.
7. Improved packet-source attribution with content namespaces and added exact runtime packet-class tracing for compatibility diagnostics.
8. Added NeoForge 26.2 beta support.
9. Added resilient Discord release notifications and prevented routine streaming epoch diagnostics from flooding logs.

#### v5.10.30.88-beta

1. Added recoverable cross-frame streaming Zstd compression with sequence-gap detection, independent recovery batches, and silent epoch resynchronization.
2. Fixed streaming epoch boundaries during login, configuration, reconnects, and large synchronization bursts to prevent bounded-queue disconnects.
3. Rebuilt the persistent chunk cache for on-demand offline reuse, incremental disk writes, bounded recovery, and lifecycle-safe reference cleanup.
4. Added rate-limited warnings when client cache I/O remains blocked for more than 1.5 seconds.
5. Improved oversized transport fragmentation and reassembly compatibility.
6. Fixed ProtocolLib proxy channel identity handling and added concise reporting for repeated compatibility failures.
7. Moved Create contraption proximity scans off Netty threads to prevent concurrent entity-list access and player disconnects.
8. Extended light-idle traffic reduction to off-screen block and entity updates while preserving recovery when play resumes.
9. Preserved fishing and AutoFish updates during deep idle and streaming epoch transitions.
10. Batched foreground state synchronization packets and reduced server HUD snapshot overhead.
11. Added uploadable bandwidth reports with per-player and time-period traffic history.
12. Added runtime packet-class tracing and simplified commands into HUD, stats, and debug groups.
13. Added complete NeoForge 26.1.2 runtime, statistics, HUD, command, transport, and publishing support.
14. Restored HUD status colors and the idle indicator color on NeoForge 26.1.2.
15. Improved cross-version compatibility for chunk coordinates, player display names, loader APIs, and transport regressions.
16. Silenced known public protocol probes without hiding actionable decoder failures.

#### v3.9.26.72-release
1. Added adaptive AFK traffic controls for background clients.
2. Reduced verified presentation-only Minecraft and mod traffic.
3. Restored tracked state when returning from AFK.

#### v2.9.18.55-release
1. Fixed persistent chunk cache I/O pressure during fast exploration.
2. Added on-demand diagnostics and server BO log export.
3. Reduced transport diagnostic overhead and added hot-path cost tracing.
4. Fixed zstd transport session cleanup.

#### v2.8.16.40-release

1. Added Brazilian Portuguese localization.
2. Fixed Voxy rendering issues with stairs and chunk holes.

#### v2.8.16.38-release hotfix

1. Fixed Valkyrien startup crash.
2. Fixed Create interactive control delay.

#### v2.8.16.36-release hotfix

1. Fixed oversized transport batch flushes that could disconnect players after TPA or teleport bursts (#13).

#### v2.8.16.35-release

1. Gated all Create block entity updates with lightweight pre-encode size accounting.
2. Added Create transport raw and actual traffic to the server HUD.
3. Fixed server HUD raw-flow totals to include pre-encode Create gate savings.

#### v2.8.15.32-release

Important fixes:
1. Fixed runtime transport failures disabling optimization globally.
2. Preserved the real carrier write failure reason when transport carrier creation or payload limits fail (protect method but useless).
3. Restored Create dynamic-structure block entity updates to the merge gate for moving entity (8 point instead of 1 center).

Other fixes:
1. Added Forge 1.20.1 client chunk-gap diagnostics for missing chunk.

#### v2.8.14.29-release

Important fixes:
1. Fixed Valkyrien server-side inject crash mistake.
2. Added WATUT dynamic GUI compatibility throttling to reduce noisy GUI status traffic.
3. Fixed stateful transport carrier commit handling and added adaptive pre-wrap bypass for oversized or risky payloads.

Other fixes:
1. Fixed Fabric refmap publishing for release jars.
2. Added default low-overhead Netty spike diagnostics for overloaded network paths.
3. Added custom runAll test ports for cleaner regression validation.

#### v2.8.11.29-release

Important fixes:
1. Fixed proxy server-switch reset windows so stale transport frames and PLAY payloads no longer cross into the new backend login or chunk stream.
2. Fixed player floating after TP triggered by reset-style mods.
3. Fixed chunk restore stalls during fast map traversal.
4. Reduced player TP chunk-load latency; the BO path can now reach a usable state faster than vanilla loading in tested cases.

Other fixes:
1. Added sender-side limits for batch and single transport carriers to prevent frames that the receiver would reject.
2. Fixed streaming carrier frame smuggling and bad-carrier state poisoning.
3. Improved persistent manifest and chunk cache synchronization, refresh, and restore stability.
4. Improved Create dynamic-structure block entity bypassing and TP critical-path protection.
5. Fixed server HUD session bandwidth accounting so live stats no longer include persisted historical totals.

#### v2.7.8.18-beta
1. Improved Sable dynamic structure chunk sync compatibility.
2. Added Valkyrien Skies dynamic structure payload boundary handling.
3. Fixed Create update visibility checks on moving dynamic structures.

#### v2.7.7.17-beta
1. Trim server shadow chunk cache(This may cause high memory usage)
2. Validate persistent manifest reuse(Robust improve)

#### v2.7.7.15-beta
1. Fix Voxy chunk bound compat.
2. Fix problem if full chunk packet is missing.


#### v2.7.7.14-beta
1. Added Create block entity update gating to reduce repeated off-screen sync traffic.
2. Added sound-aware safety handling for Create block entity updates.
3. Added HUD stats for Create gate savings and real-time client/server wire rates.
4. Added Minecraft-compression-based saving estimates with an explicit high-cost toggle.
5. Added persistent server HUD stats for compression estimates and Create gate results.
6. Added a 2-minute server global compression ratio window.

#### v2.7.6.11-beta
1. Improved Velocity server-switch transport stability.
2. Fixed TrueUUID login compatibility issues.
3. Reduced Netty IO cost during sensitive batch flushes.
4. Improved transport routing for delayed carrier packets.

#### v2.7.6.6-beta
1. Added Forge 1.19.2, Fabric 1.20.1, and Fabric 1.21.1 support.
2. Marked Fabric builds as Quilt-compatible on publishing platforms.
3. Fixed chunk cache reuse after returning to the multiplayer screen and reconnecting.
4. Fixed client disconnects caused by direct chunk transport envelopes being decoded as vanilla packets.
5. Fix velocity chunk border potential problem.

#### v2.6.6.3-beta
1. Improved Sable compatibility.
2. Fixed persistent server bandwidth stats.
3. Added source traffic reports for finding high-traffic mods.
4. Moved bypass report writing to a background thread.

#### v2.6.5.2-beta
1. Add decode error analyzer.

#### v2.6.5.1-beta
1. Added offline chunk cache reuse.
2. Split cache by server.
3. Added compressed local cache backup.
4. Improved server/client HUD stats.

#### v2.6.4.1-release
1. Fixed severe memory growth in template dictionary and chunk snapshot caches.
2. Improved zstd native driver loading, fallback, and cleanup.
3. Fixed HUD bypass stats display and aligned server-side bypass reporting.
4. Improved NeoForge 1.21.1 and Forge 1.20.1 release stability.
5. fix command duplicate.

#### v2.6.4
1. Add strict channel check.
2. Fix the bypass range too big.
3. Fix version label mistake.
4. Fix unstable reflection.

#### v2.6.3
1. Fixed `Flow` being reported as `NONE` in the transport bypass report.
2. Added old-path archiving and unified the working output path.
3. Fixed a memory leak in the chunk global cache cleanup path.

#### v2.6.2
1. Fixed chunk cache state not being closed correctly after Velocity / proxy server switching.
2. Fixed a server crash when the channel client was missing.
3. Added silent bypass recording and bypass rank reporting to identify packets that did not enter the batch / zstd / template dictionary pipeline.

#### v2.6.1
1. Fixed the NeoForge 1.21.1 semantic migration.

#### v2.6
1. Added the NeoForge 1.21.1 migration.
2. Reworked the project structure for multi-version support.

#### v2.5-beta
1. Fixed chunk cache reuse after repeated Nether portal travel, reducing repeated full chunk sends.
2. Added server total bandwidth stats and per-player bandwidth stats with HUD, commands, and world persistence.
3. Improved HUD refresh, display text, i18n, and optimized-flow percentage display.
4. Fixed tiny-packet negative compression cases by bypassing clearly unprofitable carrier/batch output.
5. Hardened public-server safety around unexpected server-bound carriers, oversized frames, and invalid mapping data.

#### v2.4-beta
BandwidthOptimizer 2.4 beta is the largest update since 1.3. This version rewrites almost the entire codebase and replaces the old packet replay/batch architecture with a new layered transport framework focused on stability, compatibility, and real bandwidth reduction.

##### Major Features
1. Completely rewritten the low-level network optimization framework.
2. Added a new general-purpose transport layer that works after vanilla packets have already been encoded.
3. Added safer packet aggregation, compression, packet-id mapping, and connection-level state reuse.
4. Added automatic bypass, flush, barrier, and fallback behavior for timing-sensitive situations.
5. Replaced the old replay-centered design with a packet-stream equivalent design that is closer to vanilla behavior.

##### New Chunk Hotspot Optimization
1. Added a new chunk hotspot transport system for high-traffic chunk data.
2. Added `Full`, `Ref`, and `Patch` transport decisions.
3. `Full` sends a complete chunk baseline when the client does not have one.
4. `Ref` sends only a reference when the client already has the same chunk data.
5. `Patch` sends only the difference when the client has an older matching chunk baseline.
6. Added content fingerprinting for chunk packets.
7. Added smarter reuse for repeated movement, view-distance boundaries, chunk reloads, small block changes, and portal/dimension return paths.
8. Added specialized handling for full chunks, light updates, section block updates, block updates, and block entity updates.

##### Portal, Respawn, and Dimension Switching
1. Fixed repeated full chunk traffic after fast Nether portal travel.
2. Fixed chunk cache reuse failure after dimension changes.
3. Fixed repeated large chunk traffic after respawn.
4. Fixed chunk state invalidation caused by teleport, respawn, and dimension boundaries.
5. Returning to a previously visited area can now reuse confirmed matching chunk data when it is safe.

##### Stability and Boundary Handling
1. Added safer handling for login, game join, respawn, dimension change, teleport, player position sync, chunk view center/radius changes, chunk unload, forget chunk, bundle boundaries, and listener-sensitive packets.
2. Improved ordering protection between optimized packets and direct vanilla packets.
3. Improved behavior around watch boundaries so small changes do not always fall back to full chunk transmission.
4. Added ACK/NACK/INVALIDATE feedback for chunk baseline state.
5. The server can now recover when the client is missing a required chunk baseline.

##### Compatibility Improvements
1. Fixed joining servers through Velocity.
2. Fixed Velocity adaptive behavior.
3. Improved compatibility with proxy environments.
4. Improved anti-cheat compatibility by keeping optimized traffic closer to vanilla packet-stream semantics.
5. Fixed mapping problems in mixed server environments.
6. Fixed mapping problems in release builds.
7. Improved coexistence with custom payload-heavy mods, minimap mods, anti-cheat mods, and model-related mods.
8. Automatically bypasses packets that are not safe or not worth optimizing.

##### Performance and Bandwidth
1. Greatly reduces repeated full chunk traffic in reuse-heavy situations.
2. Improves bandwidth usage when players revisit the same area.
3. Improves bandwidth usage around view-distance boundaries.
4. Improves bandwidth usage after portal travel and dimension switching.
5. Compresses many small or structurally similar packets more effectively.
6. Uses specialized algorithms for chunk traffic instead of applying one generic strategy to every packet.
7. Automatically bypasses low-benefit paths to avoid optimization overhead.

##### Fixes
1. Fixed ref reuse not working correctly.
2. Fixed chunk hop reuse failure in the new logic.
3. Fixed dimension chunk reuse.
4. Fixed duplicated full sends caused by patch timing anomalies.
5. Fixed chunk border reuse sequence problems.
6. Fixed watch-boundary refresh and patch reuse issues.
7. Fixed session failure.
8. Fixed fragile packet flow handling.
9. Fixed channel safe-close mistakes.
10. Fixed bandwidth optimization auto-close behavior.
11. Fixed `ClientboundMoveEntityPacket$Pos` compare behavior.
12. Fixed light packet issues in specific cases.
13. Fixed recipe listener packet timing by routing them through immediate transport.
14. Fixed client HUD display issues.

##### Removed and Replaced
1. Removed the old replay-based main architecture.
2. Removed the old packet batch implementation.
3. Removed the old chunk cache message structure.
4. Removed the old network statistics and telemetry pipeline.
5. Removed early experimental optimization paths.
6. Replaced the old implementation with the new channel transport, chunk hotspot transport, and full/ref/patch systems.

##### Upgrade Notes
1. This is a major beta rewrite. Testing on a staging server is recommended before production deployment.
2. The first load of a new area still needs full chunk baselines; most savings appear during revisits, return paths, boundary reuse, dimension travel, and small updates.
3. Some packets may still bypass optimization by design. This means they were considered unsafe or not beneficial enough to optimize.
4. Servers using Velocity, anti-cheat, or large modpacks should observe behavior before rolling out widely.


#### v1.3-beta
1. Rework the chunk cache algorithm and improve return-path reuse.
2. Add off-screen delta sync for cached chunks.
3. Compress chunk cache traffic through the internal batch/zstd pipeline.
4. Fix chunk cache HUD and telemetry bandwidth display.
5. Improve safety across reset, respawn, and dimension change.
6. Add compatibility bypass for OPAC, Xaero, and Yes Steve Model.
7. Bump the internal network protocol version.

#### v1.2-release
1. Add four new whitelist classes to the algorithm.
2. Fix #2 (Chunk cache use problem).
3. Fix the debug problem (Many debugs are for test algorithm that shouldn't show in the release version).
4. Full analysis for Create packets.

#### v1.1-release
1. Fix monitor problem.
2. Fix the whitelist mistake (improve 5% additional bandwidth save).

#### v1.0-beta
1. Initial Mod and publish beta
