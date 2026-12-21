package com.PinkCats.bandwidthoptimizer;

import com.PinkCats.bandwidthoptimizer.channel.ChannelTransportRuntimeGuard;
import com.PinkCats.bandwidthoptimizer.chat.ChatEncryption;
import com.PinkCats.bandwidthoptimizer.channel.ChannelTransportNetworkChannel;
import com.PinkCats.bandwidthoptimizer.channel.algorithm.zstd.ZstdRuntimeSupport;
import com.PinkCats.bandwidthoptimizer.channel.capture.ChannelCaptureRuntimeConfig;
import com.PinkCats.bandwidthoptimizer.channel.capture.ChannelFrameJsonlLogger;
import com.PinkCats.bandwidthoptimizer.client.config.ClientChunkCacheConfig;
import com.PinkCats.bandwidthoptimizer.chunk.lifecycle.ChunkLifecycleCoordinator;
import com.PinkCats.bandwidthoptimizer.chunk.persistent.ChunkPersistentClientCache;
import com.PinkCats.bandwidthoptimizer.chunk.verify.ChunkHotspotVerifyHooks;
import com.PinkCats.bandwidthoptimizer.command.BandwidthOptimizerCommand;
import com.PinkCats.bandwidthoptimizer.debug.PacketClassTraceNetworkChannel;
import com.PinkCats.bandwidthoptimizer.debug.ServerBoLogExportNetworkChannel;
import com.PinkCats.bandwidthoptimizer.gate.IdleGateNetworkChannel;
import com.PinkCats.bandwidthoptimizer.report.ChannelTransportCompressionCaptureManager;
import com.PinkCats.bandwidthoptimizer.report.ChannelTransportPacketRankCaptureManager;
import com.PinkCats.bandwidthoptimizer.server.stat.ServerBandwidthStatsNetworkChannel;
import com.mojang.logging.LogUtils;
import com.pinkcats.torque.layer.TorqueLayer;
import com.electronwill.nightconfig.core.CommentedConfig;
import com.electronwill.nightconfig.core.UnmodifiableConfig;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.event.config.ModConfigEvent;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.slf4j.Logger;

@Mod(Bandwidthoptimizer.MODID)
public class Bandwidthoptimizer {

    public static final String MODID = "bandwidthoptimizer";
    public static final Logger LOGGER = LogUtils.getLogger();
    private static volatile String networkProtocolVersion = "dev";

    public static String networkProtocolVersion() {
        return networkProtocolVersion;
    }

    public static String displayVersion() {
        return networkProtocolVersion().replace('_', '.');
    }

    public static String versionedNetworkPath(String basePath) {
        return basePath + "_" + networkProtocolVersion();
    }

    public Bandwidthoptimizer(IEventBus modEventBus, ModContainer modContainer) {
        configureNetworkProtocolVersion(readModVersionFromLoaderContainer(modContainer));
        ZstdRuntimeSupport.configureNativeTempFolder();
        if (ChannelCaptureRuntimeConfig.isJsonlCaptureEnabled()) {
            ChannelFrameJsonlLogger.initializeOutputFiles();
        }
        ChunkHotspotVerifyHooks.initializeOutputFiles();
        ChannelTransportRuntimeGuard.initialize();
        BandwidthOptimizerLifecycle.register(TorqueLayer.platform());
        if (FMLEnvironment.dist == Dist.CLIENT) {
            ChunkPersistentClientCache.startAsyncPreload("neoforge_client_startup");
        }

        ChannelTransportNetworkChannel.setModEventBus(modEventBus);
        ChannelTransportNetworkChannel.register();
        ServerBandwidthStatsNetworkChannel.setModEventBus(modEventBus);
        ServerBandwidthStatsNetworkChannel.register();
        IdleGateNetworkChannel.setModEventBus(modEventBus);
        IdleGateNetworkChannel.register();
        ServerBoLogExportNetworkChannel.setModEventBus(modEventBus);
        ServerBoLogExportNetworkChannel.register();
        PacketClassTraceNetworkChannel.setModEventBus(modEventBus);
        PacketClassTraceNetworkChannel.register();
        ChatEncryption.register(modEventBus);
        NeoForge.EVENT_BUS.register(this);
        modEventBus.addListener(this::commonSetup);
        var commonSpec = Config.buildSpec(ChatEncryption::defineConfig);
        modContainer.registerConfig(ModConfig.Type.COMMON, commonSpec);
        modEventBus.addListener((ModConfigEvent.Loading event) -> {
            var config = event.getConfig();
            if (config.getSpec() != commonSpec) {
                return;
            }
            // NeoForge has already corrected obsolete keys and backed up the original file.
            var loaded = config.getLoadedConfig();
            if (restoreConfigOrder(loaded.config(), commonSpec.getSpec())) {
                loaded.save();
            }
        });
        modContainer.registerConfig(ModConfig.Type.CLIENT, ClientChunkCacheConfig.SPEC);
    }

    private static boolean restoreConfigOrder(CommentedConfig config, UnmodifiableConfig spec) {
        boolean changed = false;
        for (var entry : spec.entrySet()) {
            if (entry.getValue() instanceof UnmodifiableConfig section
                    && config.getRaw(entry.getKey()) instanceof CommentedConfig values) {
                changed |= restoreConfigOrder(values, section);
            }
        }
        var expected = spec.entrySet().stream().map(UnmodifiableConfig.Entry::getKey).toList();
        var actual = config.entrySet().stream().map(UnmodifiableConfig.Entry::getKey).toList();
        if (actual.equals(expected) || actual.size() != expected.size() || !actual.containsAll(expected)) {
            return changed;
        }
        for (String key : expected) {
            String comment = config.getComment(key);
            Object value = config.remove(key);
            config.set(key, value);
            if (comment != null) {
                config.setComment(key, comment);
            }
        }
        return true;
    }

    private void commonSetup(FMLCommonSetupEvent event) {
        ChannelTransportNetworkChannel.register();
        ServerBandwidthStatsNetworkChannel.register();
        IdleGateNetworkChannel.register();
        ServerBoLogExportNetworkChannel.register();
        PacketClassTraceNetworkChannel.register();
        BandwidthOptimizerLifecycle.register(TorqueLayer.platform());
    }

    @SubscribeEvent
    public void registerCommands(RegisterCommandsEvent event) {
        BandwidthOptimizerCommand.register(event.getDispatcher());
    }

    @SubscribeEvent
    public void onServerTick(ServerTickEvent.Post event) {
        com.PinkCats.bandwidthoptimizer.integration.watut.WatutServerFrameCompat.tick(event.getServer());
        ChannelTransportCompressionCaptureManager.onServerTick(event);
        ChannelTransportPacketRankCaptureManager.onServerTick(event);
    }

    public static void prepareForClientRespawnBoundary(net.minecraft.server.level.ServerPlayer serverPlayer) {
        ChunkLifecycleCoordinator.prepareForClientRespawnBoundary(serverPlayer);
    }

    private static String readModVersionFromLoaderContainer(ModContainer modContainer) {
        if (modContainer == null) {
            return null;
        }
        try {
            return modContainer.getModInfo().getVersion().toString();
        } catch (RuntimeException exception) {
            return null;
        }
    }

    private static void configureNetworkProtocolVersion(String rawVersion) {
        networkProtocolVersion = sanitizeNetworkVersion(rawVersion);
        LOGGER.info("[Transport] Network protocol version resolved from mod metadata: {}", networkProtocolVersion);
    }

    private static String sanitizeNetworkVersion(String rawVersion) {
        if (rawVersion == null) {
            return "dev";
        }
        StringBuilder builder = new StringBuilder();
        for (int index = 0; index < rawVersion.length(); index++) {
            char character = Character.toLowerCase(rawVersion.charAt(index));
            if ((character >= 'a' && character <= 'z')
                    || (character >= '0' && character <= '9')
                    || character == '_'
                    || character == '-'
                    || character == '.') {
                builder.append(character == '.' ? '_' : character);
            } else {
                builder.append('_');
            }
        }
        String sanitized = builder.toString();
        while (sanitized.contains("__")) {
            sanitized = sanitized.replace("__", "_");
        }
        sanitized = sanitized.replaceAll("^_+|_+$", "");
        return sanitized.isEmpty() ? "dev" : sanitized;
    }
}
