package com.PinkCats.bandwidthoptimizer;

import net.fabricmc.loader.api.FabricLoader;

public class Config {
    public static volatile boolean enableBatchTemplateDictionary = true;
    public static volatile boolean enablePersistentRecipeDelta = true;
    public static volatile boolean crossFrameEnabled = true;
    public static volatile int batchStreamingZstdLevel = 4;
    public static volatile int batchTemplateDictionaryMaxPacketBytes = 4096;
    public static volatile int batchTemplateDictionaryMaxEntries = 8192;
    public static volatile int batchTemplateDictionaryMaxPayloadBytes = 2097152;
    public static volatile int batchTemplateDictionaryMaxDiffRuns = 8;
    public static volatile int batchTemplateDictionaryMaxChangedBytes = 128;
    public static volatile boolean debugAnalysis = false;

    static volatile boolean requireChat;
    static volatile boolean clientChat = true;

    public static void load() {
        var settings = PlaySettings.loadFabric(FabricLoader.getInstance().getConfigDir().resolve("bandwidthoptimizer-common.toml"));
        requireChat = settings.flag("chat-encryption.enabled", false);
        clientChat = settings.flag("chat-encryption.clientEnabled", true);
    }

    public static final class RuntimeProperty {

        private RuntimeProperty() {
        }

        public static final class Debug {

            public static final String ANALYSIS_ENABLED = "bandwidthoptimizer.debug.analysis";
            public static final boolean DEFAULT_ANALYSIS_ENABLED = false;

            private Debug() {
            }
        }

        public static final class Transport {

            public static final String ENABLED = "bandwidthoptimizer.transport.enabled";
            public static final boolean DEFAULT_ENABLED = true;
            public static final String CHUNK_HOTSPOT_TRANSPORT_ENABLED =
                    "bandwidthoptimizer.experimentalChunkHotspotTransport";
            public static final boolean DEFAULT_CHUNK_HOTSPOT_TRANSPORT_ENABLED = true;
            public static final String MAPPING_ENABLED = "bandwidthoptimizer.transport.mappingEnabled";
            public static final String ZSTD_ENABLED = "bandwidthoptimizer.transport.zstdEnabled";
            public static final boolean DEFAULT_ZSTD_ENABLED = true;
            public static final String PACKET_ID_MAPPING_ENABLED =
                    "bandwidthoptimizer.transport.packetIdMappingEnabled";
            public static final boolean DEFAULT_PACKET_ID_MAPPING_ENABLED = true;
            public static final String BATCH_ENABLED = "bandwidthoptimizer.transport.batchEnabled";
            public static final boolean DEFAULT_BATCH_ENABLED = true;
            public static final String COMMAND_TREE_DEDUP_ENABLED = "bandwidthoptimizer.transport.commandTreeDedupEnabled";
            public static final boolean DEFAULT_COMMAND_TREE_DEDUP_ENABLED = true;
            public static final String BATCH_WINDOW_MILLIS = "bandwidthoptimizer.transport.batchWindowMillis";
            public static final long DEFAULT_BATCH_WINDOW_MILLIS = 20L;
            public static final long DEFAULT_BATCH_WARMUP_MILLIS = 5_000L;
            public static final String TELEMETRY_DUMP_FILE_NAME =
                    "bandwidthoptimizer.transport.telemetryDumpFileName";
            public static final String DECODER_EXCEPTION_DUMP_ENABLED =
                    "bandwidthoptimizer.decoderExceptionDumpEnabled";
            public static final boolean DEFAULT_DECODER_EXCEPTION_DUMP_ENABLED = true;
            public static final String DECODER_EXCEPTION_DUMP_MAX_BYTES =
                    "bandwidthoptimizer.decoderExceptionDumpMaxBytes";
            public static final int DEFAULT_DECODER_EXCEPTION_DUMP_MAX_BYTES = 8 * 1024 * 1024;
            public static final String PROXY_SAFE_CONTROL_ENABLED =
                    "bandwidthoptimizer.transport.proxySafeControlEnabled";
            public static final boolean DEFAULT_PROXY_SAFE_CONTROL_ENABLED = true;
            public static final String SERVERBOUND_TRANSPARENT_ENABLED =
                    "bandwidthoptimizer.transport.serverboundTransparentEnabled";
            public static final boolean DEFAULT_SERVERBOUND_TRANSPARENT_ENABLED = false;
            public static final String DEBUG_TRACE_SAMPLE_LIMIT =
                    "bandwidthoptimizer.transport.debugTraceSampleLimit";
            public static final int DEFAULT_DEBUG_TRACE_SAMPLE_LIMIT = 256;
            public static final String DEBUG_TRACE_PREFIX_BYTES =
                    "bandwidthoptimizer.transport.debugTracePrefixBytes";
            public static final int DEFAULT_DEBUG_TRACE_PREFIX_BYTES = 32;
            public static final String DEBUG_TRACE_CLOSE_DUMP_SIZE =
                    "bandwidthoptimizer.transport.debugTraceCloseDumpSize";
            public static final int DEFAULT_DEBUG_TRACE_CLOSE_DUMP_SIZE = 96;
            public static final String BYPASS_RANK_LOG_ENABLED =
                    "bandwidthoptimizer.transport.bypassRankLogEnabled";
            public static final boolean DEFAULT_BYPASS_RANK_LOG_ENABLED = false;
            public static final String BYPASS_RANK_LOG_INTERVAL_MILLIS =
                    "bandwidthoptimizer.transport.bypassRankLogIntervalMillis";
            public static final long DEFAULT_BYPASS_RANK_LOG_INTERVAL_MILLIS = 10_000L;
            public static final String BYPASS_RANK_LOG_TOP_N =
                    "bandwidthoptimizer.transport.bypassRankLogTopN";
            public static final int DEFAULT_BYPASS_RANK_LOG_TOP_N = 20;
            public static final String BYPASS_RANK_REPORT_ENABLED =
                    "bandwidthoptimizer.transport.bypassRankReportEnabled";
            public static final boolean DEFAULT_BYPASS_RANK_REPORT_ENABLED = false;
            public static final String BYPASS_RANK_REPORT_DIRECTORY =
                    "bandwidthoptimizer.transport.bypassRankReportDirectory";
            public static final String DEFAULT_BYPASS_RANK_REPORT_DIRECTORY = "transport-bypass-report";

            private Transport() {
            }
        }

        public static final class Client {

            public static final String CHUNK_CACHE_MAX_MEMORY_MB =
                    "bandwidthoptimizer.clientChunkCacheMaxMemoryMb";
            public static final int DEFAULT_CHUNK_CACHE_MAX_MEMORY_MB = 110;
            public static final String CHUNK_CACHE_RECYCLE_TRIGGER_FREE_MB =
                    "bandwidthoptimizer.clientChunkCacheRecycleTriggerFreeMb";
            public static final int DEFAULT_CHUNK_CACHE_RECYCLE_TRIGGER_FREE_MB = 10;

            private Client() {
            }
        }

        public static final class Chunk {

            public static final String BOUNDARY_BARRIER_ENABLED =
                    "bandwidthoptimizer.chunk.boundaryBarrierEnabled";
            public static final boolean DEFAULT_BOUNDARY_BARRIER_ENABLED = true;
            public static final String WATCH_BOUNDARY_REUSE_MAX_DELTA_PACKETS =
                    "bandwidthoptimizer.chunk.watchBoundaryReuseMaxDeltaPackets";
            public static final long DEFAULT_WATCH_BOUNDARY_REUSE_MAX_DELTA_PACKETS = 64L;
            public static final String WATCH_BOUNDARY_REUSE_MAX_DELTA_BYTES_RATIO =
                    "bandwidthoptimizer.chunk.watchBoundaryReuseMaxDeltaBytesRatio";
            public static final double DEFAULT_WATCH_BOUNDARY_REUSE_MAX_DELTA_BYTES_RATIO = 0.5D;
            public static final String GLOBAL_STORE_BUDGET_BYTES =
                    "bandwidthoptimizer.chunkGlobalStoreBudgetBytes";
            public static final long DEFAULT_GLOBAL_STORE_BUDGET_BYTES = 32L * 1024L * 1024L;
            public static final String GLOBAL_STORE_MAX_VERSIONS_PER_CHUNK =
                    "bandwidthoptimizer.chunkGlobalStoreMaxVersionsPerChunk";
            public static final int DEFAULT_GLOBAL_STORE_MAX_VERSIONS_PER_CHUNK = 8;
            public static final String SERVER_SHADOW_ORIGINAL_BYTES_BUDGET_BYTES =
                    "bandwidthoptimizer.chunk.serverShadowOriginalBytesBudgetBytes";
            public static final long DEFAULT_SERVER_SHADOW_ORIGINAL_BYTES_BUDGET_BYTES = 256L * 1024L * 1024L;
            public static final String SERVER_SHADOW_METADATA_ENTRY_LIMIT =
                    "bandwidthoptimizer.chunk.serverShadowMetadataEntryLimit";
            public static final long DEFAULT_SERVER_SHADOW_METADATA_ENTRY_LIMIT = 1_000_000L;

            private Chunk() {
            }
        }

        public static final class Create {

            public static final String CREATE_BLOCK_ENTITY_UPDATE_GATE_ENABLED =
                    "bandwidthoptimizer.create.blockEntityUpdateGateEnabled";
            public static final boolean DEFAULT_CREATE_BLOCK_ENTITY_UPDATE_GATE_ENABLED = true;
            public static final String CREATE_BLOCK_ENTITY_UPDATE_GATE_MAX_DELAY_MILLIS =
                    "bandwidthoptimizer.create.blockEntityUpdateGateMaxDelayMillis";
            public static final long DEFAULT_CREATE_BLOCK_ENTITY_UPDATE_GATE_MAX_DELAY_MILLIS = 5000L;
            public static final String CREATE_BLOCK_ENTITY_UPDATE_GATE_LOOK_DOT =
                    "bandwidthoptimizer.create.blockEntityUpdateGateLookDot";
            public static final double DEFAULT_CREATE_BLOCK_ENTITY_UPDATE_GATE_LOOK_DOT = 0.35D;
            public static final String CREATE_BLOCK_ENTITY_UPDATE_GATE_ALWAYS_SEND_DISTANCE_BLOCKS =
                    "bandwidthoptimizer.create.blockEntityUpdateGateAlwaysSendDistanceBlocks";
            public static final double DEFAULT_CREATE_BLOCK_ENTITY_UPDATE_GATE_ALWAYS_SEND_DISTANCE_BLOCKS = 8.0D;
            public static final String CREATE_BLOCK_ENTITY_UPDATE_GATE_MAX_PENDING_PER_PLAYER =
                    "bandwidthoptimizer.create.blockEntityUpdateGateMaxPendingPerPlayer";
            public static final int DEFAULT_CREATE_BLOCK_ENTITY_UPDATE_GATE_MAX_PENDING_PER_PLAYER = 8192;
            public static final String CREATE_BLOCK_ENTITY_UPDATE_GATE_CHUNK_BOOTSTRAP_MILLIS =
                    "bandwidthoptimizer.create.blockEntityUpdateGateChunkBootstrapMillis";
            public static final long DEFAULT_CREATE_BLOCK_ENTITY_UPDATE_GATE_CHUNK_BOOTSTRAP_MILLIS = 8000L;

            private Create() {
            }
        }

        public static final class Experient {

            public static final String ENABLED = "bandwidthoptimizer.experient.enabled";
            public static final boolean DEFAULT_ENABLED = false;
            public static final String AUTO_CONNECT_ADDRESS =
                    "bandwidthoptimizer.experient.autoConnectAddress";
            public static final String AUTO_CONNECT_NAME =
                    "bandwidthoptimizer.experient.autoConnectName";
            public static final String DEFAULT_AUTO_CONNECT_NAME = "BandwidthOptimizer Experient";
            public static final String AUTO_CONNECT_DELAY_TICKS =
                    "bandwidthoptimizer.experient.autoConnectDelayTicks";
            public static final int DEFAULT_AUTO_CONNECT_DELAY_TICKS = 20;
            public static final String AUTO_CONNECT_MAX_ATTEMPTS =
                    "bandwidthoptimizer.experient.autoConnectMaxAttempts";
            public static final int DEFAULT_AUTO_CONNECT_MAX_ATTEMPTS = 4;
            public static final String AUTO_CONNECT_RETRY_DELAY_TICKS =
                    "bandwidthoptimizer.experient.autoConnectRetryDelayTicks";
            public static final int DEFAULT_AUTO_CONNECT_RETRY_DELAY_TICKS = 40;
            public static final String AUTO_CONNECT_REJOIN_CYCLES =
                    "bandwidthoptimizer.experient.autoConnectRejoinCycles";
            public static final int DEFAULT_AUTO_CONNECT_REJOIN_CYCLES = 0;
            public static final String AUTO_CONNECT_REJOIN_CONNECTED_TICKS =
                    "bandwidthoptimizer.experient.autoConnectRejoinConnectedTicks";
            public static final int DEFAULT_AUTO_CONNECT_REJOIN_CONNECTED_TICKS = 120;
            public static final String AUTO_CONNECT_REJOIN_DELAY_TICKS =
                    "bandwidthoptimizer.experient.autoConnectRejoinDelayTicks";
            public static final int DEFAULT_AUTO_CONNECT_REJOIN_DELAY_TICKS = 80;
            public static final String SERVER_COMMAND =
                    "bandwidthoptimizer.experient.serverCommand";
            public static final String DEFAULT_SERVER_COMMAND = "";
            public static final String SERVER_COMMAND_DELAY_TICKS =
                    "bandwidthoptimizer.experient.serverCommandDelayTicks";
            public static final int DEFAULT_SERVER_COMMAND_DELAY_TICKS = 0;
            public static final String RUN_ALL_MARKER_EXIT =
                    "bandwidthoptimizer.experient.runAllMarkerExit";
            public static final String SINGLEPLAYER_CARRIER_REGRESSION =
                    "bandwidthoptimizer.experient.singleplayerCarrierRegression";
            public static final String SINGLEPLAYER_CARRIER_MARKER =
                    "bandwidthoptimizer.experient.singleplayerCarrierMarker";
            public static final String CHUNK_HOTSPOT_PATH_ENABLED =
                    "bandwidthoptimizer.experient.chunkHotspotPathEnabled";
            public static final String CHUNK_HOTSPOT_PATH_INITIAL_DELAY_TICKS =
                    "bandwidthoptimizer.experient.chunkHotspotPathInitialDelayTicks";
            public static final int DEFAULT_CHUNK_HOTSPOT_PATH_INITIAL_DELAY_TICKS = 80;
            public static final String CHUNK_HOTSPOT_PATH_CLIENT_COMMAND_MODE =
                    "bandwidthoptimizer.experient.chunkHotspotPathClientCommandMode";
            public static final String CHUNK_HOTSPOT_PATH_BLOCK_ENTITY_FIRST_MODE =
                    "bandwidthoptimizer.experient.chunkHotspotPathBlockEntityFirstMode";
            public static final String CHUNK_HOTSPOT_PATH_WAIT_FOR_CLIENT_COMMAND_TARGET =
                    "bandwidthoptimizer.experient.chunkHotspotPathWaitForClientCommandTarget";
            public static final String CHUNK_HOTSPOT_PATH_STOP_AFTER_SECTION =
                    "bandwidthoptimizer.experient.chunkHotspotPathStopAfterSection";
            public static final String CHUNK_HOTSPOT_PATH_STOP_AFTER_BLOCK_ENTITY =
                    "bandwidthoptimizer.experient.chunkHotspotPathStopAfterBlockEntity";
            public static final String CHUNK_HOTSPOT_PATH_TWO_POINT_REUSE_MODE =
                    "bandwidthoptimizer.experient.chunkHotspotPathTwoPointReuseMode";
            public static final String CHUNK_HOTSPOT_PATH_BOUNDARY_HOP_MODE =
                    "bandwidthoptimizer.experient.chunkHotspotPathBoundaryHopMode";
            public static final String CHUNK_HOTSPOT_PATH_DIMENSION_HOP_MODE =
                    "bandwidthoptimizer.experient.chunkHotspotPathDimensionHopMode";
            public static final String CHUNK_HOTSPOT_PATH_RANGE_BOUNCE_MODE =
                    "bandwidthoptimizer.experient.chunkHotspotPathRangeBounceMode";
            public static final String CHUNK_HOTSPOT_PATH_RANGE_START_X =
                    "bandwidthoptimizer.experient.chunkHotspotPathRangeStartX";
            public static final double DEFAULT_CHUNK_HOTSPOT_PATH_RANGE_START_X = 28.0D;
            public static final String CHUNK_HOTSPOT_PATH_RANGE_START_Y =
                    "bandwidthoptimizer.experient.chunkHotspotPathRangeStartY";
            public static final double DEFAULT_CHUNK_HOTSPOT_PATH_RANGE_START_Y = 182.0D;
            public static final String CHUNK_HOTSPOT_PATH_RANGE_START_Z =
                    "bandwidthoptimizer.experient.chunkHotspotPathRangeStartZ";
            public static final double DEFAULT_CHUNK_HOTSPOT_PATH_RANGE_START_Z = -364.0D;
            public static final String CHUNK_HOTSPOT_PATH_RANGE_END_X =
                    "bandwidthoptimizer.experient.chunkHotspotPathRangeEndX";
            public static final double DEFAULT_CHUNK_HOTSPOT_PATH_RANGE_END_X = 26.0D;
            public static final String CHUNK_HOTSPOT_PATH_RANGE_END_Y =
                    "bandwidthoptimizer.experient.chunkHotspotPathRangeEndY";
            public static final double DEFAULT_CHUNK_HOTSPOT_PATH_RANGE_END_Y = 200.0D;
            public static final String CHUNK_HOTSPOT_PATH_RANGE_END_Z =
                    "bandwidthoptimizer.experient.chunkHotspotPathRangeEndZ";
            public static final double DEFAULT_CHUNK_HOTSPOT_PATH_RANGE_END_Z = -281.0D;
            public static final String CHUNK_HOTSPOT_PATH_RANGE_STEP_BLOCKS =
                    "bandwidthoptimizer.experient.chunkHotspotPathRangeStepBlocks";
            public static final double DEFAULT_CHUNK_HOTSPOT_PATH_RANGE_STEP_BLOCKS = 16.0D;
            public static final String CHUNK_HOTSPOT_PATH_RANGE_ROUND_TRIPS =
                    "bandwidthoptimizer.experient.chunkHotspotPathRangeRoundTrips";
            public static final int DEFAULT_CHUNK_HOTSPOT_PATH_RANGE_ROUND_TRIPS = 3;
            public static final String WATCH_BOUNDARY_REFRESH_PATCH_ENABLED =
                    "bandwidthoptimizer.experient.watchBoundaryRefreshPatchEnabled";

            private Experient() {
            }
        }
    }
}
