package com.PinkCats.bandwidthoptimizer.recipe;

import com.PinkCats.bandwidthoptimizer.Config;
import com.PinkCats.bandwidthoptimizer.channel.ChannelTransportSession;
import com.PinkCats.bandwidthoptimizer.channel.ChannelTransportStateManager;
import com.PinkCats.bandwidthoptimizer.chunk.classify.ChunkHotspotKind;
import com.PinkCats.bandwidthoptimizer.chunk.classify.ChunkLaneKind;
import com.PinkCats.bandwidthoptimizer.chunk.classify.packet.ChunkPacketCoordinate;
import com.PinkCats.bandwidthoptimizer.chunk.integration.transport.envelope.ChunkTransportEnvelope;
import com.PinkCats.bandwidthoptimizer.chunk.integration.transport.envelope.ChunkTransportEnvelopeCodec;
import com.PinkCats.bandwidthoptimizer.chunk.persistent.ChunkPersistentServerScope;
import com.PinkCats.bandwidthoptimizer.chunk.protocol.hotspot.ChunkHotspotFrame;
import com.PinkCats.bandwidthoptimizer.chunk.protocol.hotspot.ChunkHotspotFrameCodec;
import com.PinkCats.bandwidthoptimizer.chunk.protocol.hotspot.ChunkHotspotFrameOp;
import com.PinkCats.bandwidthoptimizer.util.BandwidthOptimizerOutputPaths;
import io.netty.channel.ChannelDuplexHandler;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.network.protocol.game.ClientboundUpdateRecipesPacket;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;

public final class RecipeSyncTransportLifecycleRegressionMain {

    private RecipeSyncTransportLifecycleRegressionMain() {}

    public static void main(String[] arguments) throws Exception {
        Path outputRoot = Path.of("build", "recipe-sync-transport-regression").toAbsolutePath();
        System.setProperty(BandwidthOptimizerOutputPaths.OUTPUT_DIRECTORY_PROPERTY, outputRoot.toString());
        Config.enablePersistentRecipeDelta = true;

        byte[] baseBytes = sample(2 * 1024 * 1024, 17L);
        byte[] targetBytes = baseBytes.clone();
        byte[] changed = sample(96 * 1024, 31L);
        System.arraycopy(changed, 0, targetBytes, 480 * 1024, changed.length);
        String baseSemantic = RecipeSyncDeltaCodec.sha256("semantic-base".getBytes(java.nio.charset.StandardCharsets.UTF_8));
        String targetSemantic = RecipeSyncDeltaCodec.sha256("semantic-target".getBytes(java.nio.charset.StandardCharsets.UTF_8));

        ClientboundUpdateRecipesPacket packet = new ClientboundUpdateRecipesPacket(List.of());
        verifyNegotiationGate(packet);
        EmbeddedChannel server = channel();
        EmbeddedChannel client = channel();
        ChannelHandlerContext serverContext = server.pipeline().firstContext();
        ChannelHandlerContext clientContext = client.pipeline().firstContext();
        ChannelTransportSession serverSession = ChannelTransportStateManager.getOrCreateSession(server);
        serverSession.setOutboundRecipeNegotiated(true);

        RecipeSyncTransport.EncodeResult first = RecipeSyncTransport.tryEncode(
                serverContext, "PLAY", packet, baseBytes, baseSemantic);
        require(first.applied() && first.operation() == ChunkHotspotFrameOp.RECIPE_FULL,
                "missing base must send one full recipe frame");
        ChunkTransportEnvelope firstEnvelope = ChunkTransportEnvelopeCodec.decodeEnvelope(first.copyEncodedBytes());
        verifyWriteBudget(firstEnvelope, baseBytes);
        byte[] firstRestored = RecipeSyncTransport.decodeDataFrame(
                clientContext, firstEnvelope.frame(), firstEnvelope.copyOriginalPacketBytes());
        require(Arrays.equals(baseBytes, firstRestored), "full recipe frame must restore exact bytes");

        String scopeHash = ChunkPersistentServerScope.currentScopeHash();
        String baseHash = RecipeSyncDeltaCodec.sha256(baseBytes);
        require(RecipeSyncPersistentStore.storeServerAsync(scopeHash, baseSemantic, baseBytes).get(),
                "server full base must become durable");
        RecipeSyncTransport.onRecipeBaseReady(serverContext, readyFrame(scopeHash, baseHash));
        ChannelTransportSession.RecipeBase promoted = serverSession.outboundRecipeBase();
        require(promoted != null && baseHash.equals(promoted.recipeHash()),
                "client READY must promote the exact full candidate");

        RecipeSyncTransport.EncodeResult second = RecipeSyncTransport.tryEncode(
                serverContext, "PLAY", packet, targetBytes, targetSemantic);
        require(second.applied() && second.operation() == ChunkHotspotFrameOp.RECIPE_DELTA,
                "a changed recipe sync with a durable base must use delta");
        ChunkTransportEnvelope secondEnvelope = ChunkTransportEnvelopeCodec.decodeEnvelope(second.copyEncodedBytes());
        byte[] secondRestored = RecipeSyncTransport.decodeDataFrame(
                clientContext, secondEnvelope.frame(), secondEnvelope.copyOriginalPacketBytes());
        require(Arrays.equals(targetBytes, secondRestored), "delta recipe frame must restore exact bytes");
        require(second.payloadBytes() < targetBytes.length / 4,
                "localized recipe changes must produce a small delta");
        String targetHash = RecipeSyncDeltaCodec.sha256(targetBytes);
        require(RecipeSyncPersistentStore.storeServerAsync(scopeHash, targetSemantic, targetBytes).get(),
                "changed server base must become durable");
        RecipeSyncTransport.onRecipeBaseReady(serverContext, readyFrame(scopeHash, targetHash));

        RecipeSyncTransport.EncodeResult returned = RecipeSyncTransport.tryEncode(
                serverContext, "PLAY", packet, baseBytes, baseSemantic);
        require(returned.applied() && returned.operation() == ChunkHotspotFrameOp.RECIPE_DELTA,
                "returning to an older retained recipe tree must use an exact reference delta");
        require(returned.payloadBytes() <= 16,
                "an exact retained recipe tree must not be diffed or retransmitted");
        ChunkTransportEnvelope returnedEnvelope = ChunkTransportEnvelopeCodec.decodeEnvelope(returned.copyEncodedBytes());
        byte[] returnedRestored = RecipeSyncTransport.decodeDataFrame(
                clientContext, returnedEnvelope.frame(), returnedEnvelope.copyOriginalPacketBytes());
        require(Arrays.equals(baseBytes, returnedRestored),
                "an older retained recipe tree must restore exact original bytes");

        require(RecipeSyncPersistentStore.storeClientAsync(scopeHash, baseSemantic, baseBytes).get(),
                "client must persist the older recipe tree");
        require(RecipeSyncPersistentStore.storeClientAsync(scopeHash, targetSemantic, targetBytes).get(),
                "client must persist the latest recipe tree");
        verifyLateRecipeResults(scopeHash, baseHash, baseSemantic, baseBytes.length);
        EmbeddedChannel reconnectedServer = channel();
        EmbeddedChannel reconnectedClient = channel();
        ChannelHandlerContext reconnectedServerContext = reconnectedServer.pipeline().firstContext();
        ChannelHandlerContext reconnectedClientContext = reconnectedClient.pipeline().firstContext();
        ChannelTransportSession reconnectedServerSession =
                ChannelTransportStateManager.getOrCreateSession(reconnectedServer);
        ChannelTransportSession reconnectedClientSession =
                ChannelTransportStateManager.getOrCreateSession(reconnectedClient);

        RecipeSyncTransport.onServerScope(reconnectedClientContext, serverScopeFrame(scopeHash));
        await(() -> reconnectedClientSession.inboundRecipeBase(scopeHash, baseHash) != null
                        && reconnectedClientSession.inboundRecipeBase(scopeHash, targetHash) != null,
                reconnectedClient, "reconnected client must preload both durable recipe trees");
        RecipeSyncNegotiationGate.arm(reconnectedServer);
        RecipeSyncTransport.onClientBaseAdvertisement(reconnectedServerContext,
                clientBaseFrame(scopeHash,
                        targetSemantic + ":" + targetHash + ":" + targetBytes.length + ","
                                + baseSemantic + ":" + baseHash + ":" + baseBytes.length));
        await(() -> reconnectedServerSession.outboundRecipeReference(scopeHash, baseSemantic) != null
                        && reconnectedServerSession.outboundRecipeReference(scopeHash, targetSemantic) != null
                        && reconnectedServerSession.outboundRecipeBase() != null,
                reconnectedServer, "reconnected server must accept both advertised recipe trees");

        RecipeSyncTransport.EncodeResult reconnected = RecipeSyncTransport.tryEncode(
                reconnectedServerContext, "PLAY", packet, targetBytes, baseSemantic);
        require(reconnected.applied() && reconnected.operation() == ChunkHotspotFrameOp.RECIPE_DELTA
                        && reconnected.payloadBytes() <= 16,
                "a reconnected backend must resolve an exact retained tree without retransmission");
        ChunkTransportEnvelope reconnectedEnvelope =
                ChunkTransportEnvelopeCodec.decodeEnvelope(reconnected.copyEncodedBytes());
        require(Arrays.equals(baseBytes, RecipeSyncTransport.decodeDataFrame(
                        reconnectedClientContext, reconnectedEnvelope.frame(),
                        reconnectedEnvelope.copyOriginalPacketBytes())),
                "reconnected exact recipe reference must restore original bytes");

        byte[] unseenBytes = targetBytes.clone();
        byte[] unseenChange = sample(32 * 1024, 47L);
        System.arraycopy(unseenChange, 0, unseenBytes, 960 * 1024, unseenChange.length);
        RecipeSyncTransport.EncodeResult unseen = RecipeSyncTransport.tryEncode(
                reconnectedServerContext, "PLAY", packet, unseenBytes,
                RecipeSyncDeltaCodec.sha256("semantic-unseen".getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        require(unseen.applied() && unseen.operation() == ChunkHotspotFrameOp.RECIPE_DELTA,
                "a new recipe tree beyond the advertised set must still use the latest retained base");
        ChunkTransportEnvelope unseenEnvelope = ChunkTransportEnvelopeCodec.decodeEnvelope(unseen.copyEncodedBytes());
        require(Arrays.equals(unseenBytes, RecipeSyncTransport.decodeDataFrame(
                        reconnectedClientContext, unseenEnvelope.frame(), unseenEnvelope.copyOriginalPacketBytes())),
                "a new recipe tree delta must restore exact original bytes");
        require(unseen.payloadBytes() < unseenBytes.length / 4,
                "a new recipe tree must not fall back to a full transfer while a valid base exists");

        EmbeddedChannel rebuiltServer = channel();
        ChannelTransportSession rebuiltSession = ChannelTransportStateManager.getOrCreateSession(rebuiltServer);
        rebuiltSession.setOutboundRecipeNegotiated(true);
        RecipeSyncTransport.EncodeResult rebuilt = RecipeSyncTransport.tryEncode(
                rebuiltServer.pipeline().firstContext(), "PLAY", packet, targetBytes, targetSemantic);
        require(rebuilt.applied() && rebuilt.operation() == ChunkHotspotFrameOp.RECIPE_FULL,
                "a new session without the advertised base must rebuild with one full frame");

        Config.enablePersistentRecipeDelta = false;
        require(!RecipeSyncTransport.tryEncode(serverContext, "PLAY", packet, targetBytes, targetSemantic).applied(),
                "disabled recipe delta must preserve the existing transport path");
        Config.enablePersistentRecipeDelta = true;

        server.close();
        client.close();
        rebuiltServer.close();
        reconnectedServer.close();
        reconnectedClient.close();
        System.out.println("RECIPE_SYNC_TRANSPORT_LIFECYCLE_REGRESSION_OK"
                + " fullBytes=" + first.payloadBytes()
                + " deltaBytes=" + second.payloadBytes()
                + " returnBytes=" + returned.payloadBytes());
    }

    private static EmbeddedChannel channel() {
        return new EmbeddedChannel(new ChannelDuplexHandler());
    }

    private static ExecutorService cacheWorker() throws ReflectiveOperationException {
        var field = RecipeSyncPersistentStore.class.getDeclaredField("IO_EXECUTOR");
        field.setAccessible(true);
        return (ExecutorService) field.get(null);
    }

    private static void verifyWriteBudget(ChunkTransportEnvelope full, byte[] expected) throws Exception {
        ExecutorService io = cacheWorker();
        io.submit(() -> {}).get(10, TimeUnit.SECONDS);
        String scope = ChunkPersistentServerScope.currentScopeHash();
        String hash = RecipeSyncDeltaCodec.sha256(expected);
        byte[] small = {1};
        byte[] half = new byte[32 * 1024 * 1024];
        EmbeddedChannel client = channel();
        try {
            // Use the completed server write's regular file as an unavailable directory.
            Path root = BandwidthOptimizerOutputPaths.outputRoot();
            Path latest = root.resolve("recipe-sync-cache-v1/server").resolve(scope).resolve("latest.txt");
            require(Files.isRegularFile(latest), "initial server write must be durable");
            String property = BandwidthOptimizerOutputPaths.OUTPUT_DIRECTORY_PROPERTY;
            System.setProperty(property, latest.toString());
            try {
                require(!RecipeSyncPersistentStore.storeClientAsync(scope, hash, small).get(10, TimeUnit.SECONDS),
                        "a failed write must not report success");
            } finally {
                System.setProperty(property, root.toString());
            }

            // Fill by count, then by bytes. Repeat to prove every reservation is returned.
            for (int limit : new int[]{128, 2, 128, 2}) {
                CountDownLatch resume = new CountDownLatch(1);
                var barrier = io.submit(() -> resume.await(20, TimeUnit.SECONDS));
                List<CompletableFuture<Boolean>> pending = new ArrayList<>();
                try {
                    byte[] payload = limit == 128 ? small : half;
                    for (int i = 0; i < limit; i++) {
                        var write = i % 2 == 0
                                ? RecipeSyncPersistentStore.storeClientAsync(scope, hash, payload)
                                : RecipeSyncPersistentStore.storeServerAsync(scope, hash, payload);
                        require(!write.isDone(), "writes up to the exact budget must be admitted");
                        pending.add(write);
                    }
                    var overflow = RecipeSyncPersistentStore.storeServerAsync(scope, hash, small);
                    require(overflow.isDone() && !overflow.join(), "write beyond budget accepted at " + limit);
                    if (limit == 2) {
                        byte[] decoded = RecipeSyncTransport.decodeDataFrame(
                                client.pipeline().firstContext(), full.frame(), full.copyOriginalPacketBytes());
                        require(Arrays.equals(expected, decoded), "cache saturation must not block recipe delivery");
                    }
                    pending.get(0).cancel(false);
                    var retry = RecipeSyncPersistentStore.storeClientAsync(scope, hash, small);
                    require(retry.isDone() && !retry.join(), "cancellation released queued bytes too early");
                } finally {
                    pending.forEach(write -> write.cancel(false));
                    resume.countDown();
                    require(barrier.get(5, TimeUnit.SECONDS), "cache worker barrier expired");
                    io.submit(() -> {}).get(10, TimeUnit.SECONDS);
                }
            }
            client.runPendingTasks();
            require(client.readOutbound() == null, "declined write must not send READY");
            require(RecipeSyncPersistentStore.storeServerAsync(scope, hash, expected).get(10, TimeUnit.SECONDS),
                    "writes must resume after cancellation and drain");
        } finally {
            client.finishAndReleaseAll();
        }
    }

    private static void verifyLateRecipeResults(String scope, String hash, String semantic, int length)
            throws Exception {
        // Hold the single cache worker until a later negotiation has replaced the first one.
        ExecutorService io = cacheWorker();
        CountDownLatch resume = new CountDownLatch(1);
        var barrier = io.submit(() -> resume.await(15, TimeUnit.SECONDS));
        EmbeddedChannel server = channel();
        EmbeddedChannel client = channel();
        EmbeddedChannel replaced = channel();
        try {
            ChannelHandlerContext context = server.pipeline().firstContext();
            ChannelTransportSession outbound = ChannelTransportStateManager.getOrCreateSession(server);
            ChannelTransportSession inbound = ChannelTransportStateManager.getOrCreateSession(client);
            String advertised = semantic + ":" + hash + ":" + length;
            RecipeSyncNegotiationGate.arm(server);
            RecipeSyncTransport.onClientBaseAdvertisement(context, clientBaseFrame(scope, advertised));
            require(outbound.isOutboundRecipeNegotiated(), "current advertisement must be accepted");
            long current = RecipeSyncNegotiationGate.arm(server);
            outbound.clearOutboundRecipeBase();
            RecipeSyncTransport.onClientBaseAdvertisement(context, clientBaseFrame(scope, "disabled"));
            boolean staleDisabled = !outbound.isOutboundRecipeNegotiated();

            RecipeSyncNegotiationGate.arm(replaced);
            RecipeSyncTransport.onClientBaseAdvertisement(replaced.pipeline().firstContext(),
                    clientBaseFrame(scope, advertised));
            ChannelTransportSession retired = ChannelTransportStateManager.existingSession(replaced);
            ChannelTransportStateManager.clearSession(replaced, "test-replacement");
            ChannelTransportStateManager.getOrCreateSession(replaced);

            RecipeSyncTransport.onServerScope(client.pipeline().firstContext(), serverScopeFrame(scope));
            Config.enablePersistentRecipeDelta = false;
            RecipeSyncTransport.onServerScope(client.pipeline().firstContext(), serverScopeFrame(scope));
            Config.enablePersistentRecipeDelta = true;
            resume.countDown();
            require(barrier.get(5, TimeUnit.SECONDS), "worker barrier expired");
            io.submit(() -> {}).get(10, TimeUnit.SECONDS);
            server.runPendingTasks();
            client.runPendingTasks();
            replaced.runPendingTasks();

            boolean staleOutbound = outbound.outboundRecipeBase() != null;
            boolean staleInbound = inbound.inboundRecipeBase() != null;
            boolean staleRetired = retired.outboundRecipeBase() != null;
            require(!staleDisabled && !staleOutbound && !staleInbound && !staleRetired,
                    "late recipe results: disabled=" + staleDisabled + ", outbound=" + staleOutbound
                            + ", inbound=" + staleInbound + ", retired=" + staleRetired);

            RecipeSyncTransport.onClientBaseAdvertisement(context, clientBaseFrame(hash, "disabled", current));
            require(outbound.isOutboundRecipeNegotiated(), "another server scope must not disable negotiation");
            RecipeSyncTransport.onClientBaseAdvertisement(context, clientBaseFrame(scope, "disabled", current));
            require(!outbound.isOutboundRecipeNegotiated(), "current disabled advertisement must be honored");
            RecipeSyncTransport.onClientBaseAdvertisement(context, clientBaseFrame(scope, advertised));
            require(!outbound.isOutboundRecipeNegotiated(), "retired advertisement must not re-enable negotiation");

            ChannelTransportStateManager.clearSession(replaced, "test-late-ready");
            RecipeSyncTransport.onRecipeBaseReady(replaced.pipeline().firstContext(), readyFrame(scope, hash));
            require(ChannelTransportStateManager.existingSession(replaced) == null,
                    "late READY must not create a transport session");
        } finally {
            Config.enablePersistentRecipeDelta = true;
            resume.countDown();
            server.finishAndReleaseAll();
            client.finishAndReleaseAll();
            replaced.finishAndReleaseAll();
        }
    }

    private static void verifyNegotiationGate(ClientboundUpdateRecipesPacket packet) {
        require(!RecipeSyncNegotiationGate.isRecipePacket(new ClientboundRecipePacket()),
                "recipe-book state packets must remain on the normal BO transport path");
        EmbeddedChannel gateChannel = channel();
        ChannelHandlerContext context = gateChannel.pipeline().firstContext();
        long firstGeneration = RecipeSyncNegotiationGate.arm(gateChannel);
        require(RecipeSyncNegotiationGate.tryQueue(context, packet, 128),
                "armed recipe gate must consume the recipe packet");
        require(gateChannel.readOutbound() == null, "queued recipe packet must not be sent before negotiation");
        RecipeSyncNegotiationGate.complete(gateChannel, firstGeneration + 1L);
        gateChannel.runPendingTasks();
        require(gateChannel.readOutbound() == null, "stale generation must not release recipe packets");

        long secondGeneration = RecipeSyncNegotiationGate.arm(gateChannel);
        gateChannel.runPendingTasks();
        require(gateChannel.readOutbound() == packet, "rearming must release the previous generation in order");
        require(RecipeSyncNegotiationGate.tryQueue(context, packet, 128),
                "rearmed recipe gate must consume the next recipe packet");
        RecipeSyncNegotiationGate.complete(gateChannel, secondGeneration);
        gateChannel.runPendingTasks();
        require(gateChannel.readOutbound() == packet, "matching generation must release the recipe packet");

        Config.enablePersistentRecipeDelta = false;
        require(!RecipeSyncNegotiationGate.tryQueue(context, packet, 128),
                "disabled recipe gate must not consume packets");
        Config.enablePersistentRecipeDelta = true;
        gateChannel.close();
    }

    private static byte[] sample(int length, long seed) {
        byte[] bytes = new byte[length];
        new Random(seed).nextBytes(bytes);
        return bytes;
    }

    private static ChunkHotspotFrame readyFrame(String scopeHash, String recipeHash) {
        return new ChunkHotspotFrame(
                ChunkHotspotFrameCodec.PROTOCOL_VERSION,
                ChunkHotspotFrameOp.RECIPE_BASE_READY,
                0L,
                0L,
                "PLAY",
                "bandwidthoptimizer.recipe.RecipeBaseReady",
                ChunkHotspotKind.FULL_CHUNK,
                ChunkLaneKind.FULL,
                ChunkPacketCoordinate.unknown(),
                0,
                0L,
                0L,
                scopeHash,
                recipeHash,
                0L,
                "recipe_base_ready"
        );
    }

    private static ChunkHotspotFrame serverScopeFrame(String scopeHash) {
        return new ChunkHotspotFrame(
                ChunkHotspotFrameCodec.PROTOCOL_VERSION,
                ChunkHotspotFrameOp.SERVER_CACHE_SCOPE,
                0L,
                1L,
                "PLAY",
                "bandwidthoptimizer.chunk.transport.ServerCacheScope",
                ChunkHotspotKind.FULL_CHUNK,
                ChunkLaneKind.FULL,
                ChunkPacketCoordinate.unknown(),
                0,
                0L,
                0L,
                scopeHash,
                scopeHash,
                0L,
                "server_cache_scope"
        );
    }

    private static ChunkHotspotFrame clientBaseFrame(String scopeHash, String recipeHashes) {
        return clientBaseFrame(scopeHash, recipeHashes, 1L);
    }

    private static ChunkHotspotFrame clientBaseFrame(String scopeHash, String recipeHashes, long generation) {
        return new ChunkHotspotFrame(
                ChunkHotspotFrameCodec.PROTOCOL_VERSION,
                ChunkHotspotFrameOp.CLIENT_RECIPE_BASE,
                0L,
                0L,
                "PLAY",
                "bandwidthoptimizer.recipe.ClientRecipeBase",
                ChunkHotspotKind.FULL_CHUNK,
                ChunkLaneKind.FULL,
                ChunkPacketCoordinate.unknown(),
                0,
                generation,
                0L,
                scopeHash,
                recipeHashes,
                0L,
                "recipe_base_advertisement"
        );
    }

    private static void await(Check check, EmbeddedChannel channel, String message) throws Exception {
        long deadline = System.nanoTime() + 5_000_000_000L;
        while (System.nanoTime() < deadline) {
            channel.runPendingTasks();
            if (check.test()) {
                return;
            }
            Thread.sleep(10L);
        }
        throw new AssertionError(message);
    }

    private static void require(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }

    private static final class ClientboundRecipePacket {}

    @FunctionalInterface
    private interface Check {
        boolean test();
    }
}
