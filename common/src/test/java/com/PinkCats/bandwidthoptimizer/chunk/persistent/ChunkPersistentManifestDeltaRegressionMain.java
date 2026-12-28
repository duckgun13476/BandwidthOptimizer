package com.PinkCats.bandwidthoptimizer.chunk.persistent;

import com.PinkCats.bandwidthoptimizer.chunk.classify.ChunkHotspotKind;
import com.PinkCats.bandwidthoptimizer.chunk.classify.ChunkLaneKind;
import com.PinkCats.bandwidthoptimizer.chunk.classify.packet.ChunkPacketCoordinate;
import com.PinkCats.bandwidthoptimizer.chunk.protocol.hotspot.ChunkHotspotFrame;
import com.PinkCats.bandwidthoptimizer.chunk.protocol.hotspot.ChunkHotspotFrameCodec;
import com.PinkCats.bandwidthoptimizer.chunk.protocol.hotspot.ChunkHotspotFrameOp;
import io.netty.channel.embedded.EmbeddedChannel;

import java.util.List;
import java.util.concurrent.ConcurrentHashMap;

public final class ChunkPersistentManifestDeltaRegressionMain {

    private ChunkPersistentManifestDeltaRegressionMain() {}

    public static void main(String[] args) {
        testDeltaFilteringSkipsUnchangedEntries();
        testDeltaFilteringIncludesNewAndUpdatedEntries();
        testServerKnownChunkSuppressesDuplicateAdvertise();
        testReconnectChannelStartsFresh();
        System.out.println("ChunkPersistentManifestDeltaRegressionMain: ALL PASSED");
    }

    private static ChunkPersistentClientCache.ManifestEntry entry(int x, int z, String hash, int bytes, String coreHash) {
        return new ChunkPersistentClientCache.ManifestEntry(
                ChunkPacketCoordinate.ofChunk(x, z),
                hash,
                "PLAY",
                "ClientboundLevelChunkWithLightPacket",
                1L,
                bytes,
                1000L,
                coreHash
        );
    }

    private static void testDeltaFilteringSkipsUnchangedEntries() {
        ConcurrentHashMap<String, String> state = new ConcurrentHashMap<>();
        var e1 = entry(1, 2, "hash_a", 4096, "");
        var e2 = entry(3, 4, "hash_b", 5120, "core_b");
        List<ChunkPersistentClientCache.ManifestEntry> initial = List.of(e1, e2);

        List<ChunkPersistentClientCache.ManifestEntry> firstDelta =
                ChunkPersistentClientCache.filterDeltaManifestEntries(initial, state);
        if (firstDelta.size() != 2) {
            throw new AssertionError("Expected 2 entries on first delta, got " + firstDelta.size());
        }
        for (var e : firstDelta) {
            state.put(
                    ChunkPersistentClientCache.manifestAdvertisedKey(e),
                    ChunkPersistentClientCache.manifestAdvertisedSignature(e)
            );
        }

        List<ChunkPersistentClientCache.ManifestEntry> secondDelta =
                ChunkPersistentClientCache.filterDeltaManifestEntries(initial, state);
        if (!secondDelta.isEmpty()) {
            throw new AssertionError("Expected 0 entries on unchanged refresh, got " + secondDelta.size());
        }
    }

    private static void testDeltaFilteringIncludesNewAndUpdatedEntries() {
        ConcurrentHashMap<String, String> state = new ConcurrentHashMap<>();
        var e1 = entry(1, 2, "hash_a", 4096, "");
        var e2 = entry(3, 4, "hash_b", 5120, "");
        state.put(ChunkPersistentClientCache.manifestAdvertisedKey(e1),
                ChunkPersistentClientCache.manifestAdvertisedSignature(e1));
        state.put(ChunkPersistentClientCache.manifestAdvertisedKey(e2),
                ChunkPersistentClientCache.manifestAdvertisedSignature(e2));

        // e1 unchanged, e2 updated with new hash+coreHash, e3 is brand new
        var e2Updated = entry(3, 4, "hash_b_v2", 5200, "core_b_v2");
        var e3New = entry(5, 6, "hash_c", 3000, "");
        List<ChunkPersistentClientCache.ManifestEntry> delta =
                ChunkPersistentClientCache.filterDeltaManifestEntries(List.of(e1, e2Updated, e3New), state);
        if (delta.size() != 2) {
            throw new AssertionError("Expected 2 delta entries (updated + new), got " + delta.size());
        }
        if (!delta.get(0).payloadHash().equals("hash_b_v2") || !delta.get(1).payloadHash().equals("hash_c")) {
            throw new AssertionError("Unexpected delta entries: " + delta);
        }
    }

    private static void testServerKnownChunkSuppressesDuplicateAdvertise() {
        EmbeddedChannel channel = new EmbeddedChannel();
        try {
            ChunkHotspotFrame frame = new ChunkHotspotFrame(
                    ChunkHotspotFrameCodec.PROTOCOL_VERSION,
                    ChunkHotspotFrameOp.PUBLISH_FULL,
                    1L,
                    0L,
                    "PLAY",
                    "ClientboundLevelChunkWithLightPacket",
                    ChunkHotspotKind.FULL_CHUNK,
                    ChunkLaneKind.FULL,
                    ChunkPacketCoordinate.ofChunk(10, -4),
                    8192,
                    1L,
                    0L,
                    "hash_srv_10_m4",
                    "hash_srv_10_m4",
                    0L,
                    "persistent_cache_from_restored_transport_full"
            );
            ChunkPersistentClientCache.recordServerKnownChunk(channel, frame, "hash_srv_10_m4", 8192);
            var same = entry(10, -4, "hash_srv_10_m4", 8192, "");
            var updatedLocal = entry(10, -4, "hash_srv_10_m4_edited", 8250, "core_edited");

            ConcurrentHashMap<String, String> state = new ConcurrentHashMap<>();
            state.put(ChunkPersistentClientCache.manifestAdvertisedKey(same),
                    ChunkPersistentClientCache.manifestAdvertisedSignature(same));
            if (!ChunkPersistentClientCache.filterDeltaManifestEntries(List.of(same), state).isEmpty()) {
                throw new AssertionError("Server-known chunk should not be re-advertised");
            }
            if (ChunkPersistentClientCache.filterDeltaManifestEntries(List.of(updatedLocal), state).size() != 1) {
                throw new AssertionError("Locally updated chunk must still be advertised in delta");
            }
        } finally {
            channel.finishAndReleaseAll();
        }
    }

    private static void testReconnectChannelStartsFresh() {
        EmbeddedChannel ch1 = new EmbeddedChannel();
        EmbeddedChannel ch2 = new EmbeddedChannel();
        try {
            var e1 = entry(0, 0, "hash_0_0", 4000, "");
            ChunkPersistentClientCache.recordAdvertisedManifestEntries(ch1, List.of(e1));
            // ch2 is a brand new connection -> must advertise full on-disk manifest
            List<ChunkPersistentClientCache.ManifestEntry> deltaCh2 =
                    ChunkPersistentClientCache.filterDeltaManifestEntries(List.of(e1), new ConcurrentHashMap<>());
            if (deltaCh2.size() != 1) {
                throw new AssertionError("Fresh reconnect channel must advertise all entries");
            }
        } finally {
            ch1.finishAndReleaseAll();
            ch2.finishAndReleaseAll();
        }
    }
}
