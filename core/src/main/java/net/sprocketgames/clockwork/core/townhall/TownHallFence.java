package net.sprocketgames.clockwork.core.townhall;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.Heightmap;
import net.sprocketgames.clockwork.core.building.SupportedBuilding;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.ChunkWatchEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import net.sprocketgames.clockwork.core.ClockworkCore;
import org.jspecify.annotations.Nullable;

/** A chunk index of visible territory edges. The guide is derived from saved Town Hall levels. */
public final class TownHallFence {
    public static final byte NORTH = 1, SOUTH = 2, WEST = 4, EAST = 8;
    private static final int COLUMNS = 16 * 16;
    private static final DeferredRegister<AttachmentType<?>> ATTACHMENTS =
            DeferredRegister.create(NeoForgeRegistries.Keys.ATTACHMENT_TYPES, ClockworkCore.MOD_ID);
    public static final java.util.function.Supplier<AttachmentType<byte[]>> CLIENT_EDGES =
            ATTACHMENTS.register("town_hall_fence", () -> AttachmentType.builder(() -> new byte[0]).build());

    private final Map<ChunkKey, Map<UUID, byte[]>> edgesByChunk = new HashMap<>();

    public static void register(IEventBus modBus) {
        ATTACHMENTS.register(modBus);
        modBus.addListener(TownHallFence::registerPayload);
        NeoForge.EVENT_BUS.addListener(TownHallFence::onChunkSent);
    }

    private static void registerPayload(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToClient(Update.TYPE, Update.CODEC);
    }

    private static void onChunkSent(ChunkWatchEvent.Sent event) {
        var level = event.getLevel();
        var chunk = event.getPos();
        byte[] edge = edgesFor(level, chunk);
        if (edge.length != 0 && event.getPlayer().connection.hasChannel(Update.TYPE)) {
            PacketDistributor.sendToPlayer(event.getPlayer(), new Update(chunk, edge));
        }
    }

    public static int groundHeight(LevelReader level, ChunkAccess chunk, int localX, int localZ, byte edges) {
        int ground = terrainHeight(chunk, localX, localZ);
        int x = chunk.getPos().getMinBlockX() + localX;
        int z = chunk.getPos().getMinBlockZ() + localZ;
        boolean alongX = (edges & (NORTH | SOUTH)) != 0;
        boolean alongZ = (edges & (WEST | EAST)) != 0;
        int previous;
        int next;
        if (alongX && alongZ) {
            previous = terrainHeight(level, x + ((edges & WEST) != 0 ? 1 : -1), z, ground);
            next = terrainHeight(level, x, z + ((edges & NORTH) != 0 ? 1 : -1), ground);
        } else if (alongX) {
            previous = terrainHeight(level, x - 1, z, ground);
            next = terrainHeight(level, x + 1, z, ground);
        } else {
            previous = terrainHeight(level, x, z - 1, ground);
            next = terrainHeight(level, x, z + 1, ground);
        }
        return previous == next ? previous : ground;
    }

    private static int terrainHeight(LevelReader level, int x, int z, int fallback) {
        var chunk = level.getChunk(x >> 4, z >> 4, ChunkStatus.FULL, false);
        return chunk == null ? fallback : terrainHeight(chunk, x & 15, z & 15);
    }

    private static int terrainHeight(ChunkAccess chunk, int localX, int localZ) {
        int y = chunk.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, localX, localZ);
        var column = chunk.getPos();
        var pos = new BlockPos.MutableBlockPos(column.getMinBlockX() + localX, y, column.getMinBlockZ() + localZ);
        while (chunk.getBlockState(pos).getBlock() instanceof SupportedBuilding) {
            pos.setY(--y);
        }
        return y;
    }

    public static byte[] edgesFor(ServerLevel level, ChunkPos chunk) {
        return TownHallData.get(level).fence().edge(level.dimension().identifier(), chunk);
    }

    Set<ChunkPos> replace(TownHallData.@Nullable Settlement previous, TownHallData.@Nullable Settlement replacement) {
        var changed = new HashSet<ChunkPos>();
        if (previous != null) {
            var dimension = previous.location().dimension();
            for (var chunk : columns(previous).keySet()) {
                var key = new ChunkKey(dimension, chunk);
                var shared = edgesByChunk.get(key);
                if (shared != null) {
                    shared.remove(previous.id());
                    if (shared.isEmpty()) {
                        edgesByChunk.remove(key);
                    }
                }
                changed.add(chunk);
            }
        }
        if (replacement != null) {
            var dimension = replacement.location().dimension();
            columns(replacement).forEach((chunk, mask) -> {
                edgesByChunk.computeIfAbsent(new ChunkKey(dimension, chunk), ignored -> new HashMap<>()).put(replacement.id(), mask);
                changed.add(chunk);
            });
        }
        return changed;
    }

    void sync(ServerLevel level, Set<ChunkPos> affected) {
        for (var chunk : affected) {
            var packet = new Update(chunk, edge(level.dimension().identifier(), chunk));
            for (var player : level.getChunkSource().chunkMap.getPlayers(chunk, false)) {
                if (player.connection.hasChannel(Update.TYPE)) {
                    PacketDistributor.sendToPlayer(player, packet);
                }
            }
        }
    }

    private byte[] edge(Identifier dimension, ChunkPos chunk) {
        var sources = edgesByChunk.get(new ChunkKey(dimension, chunk));
        if (sources == null) {
            return new byte[0];
        }
        if (sources.size() == 1) {
            return sources.values().iterator().next();
        }
        var combined = new byte[COLUMNS];
        for (var source : sources.values()) {
            for (int i = 0; i < COLUMNS; i++) {
                combined[i] |= source[i];
            }
        }
        return combined;
    }

    private static Map<ChunkPos, byte[]> columns(TownHallData.Settlement settlement) {
        var positions = new HashMap<ChunkPos, byte[]>();
        var center = settlement.center();
        int size = settlement.territory();
        int minX = center.getX() - size / 2, maxX = minX + size - 1;
        int minZ = center.getZ() - size / 2, maxZ = minZ + size - 1;
        for (int i = 0; i < size; i++) {
            add(positions, minX + i, minZ, NORTH);
            add(positions, minX + i, maxZ, SOUTH);
            add(positions, minX, minZ + i, WEST);
            add(positions, maxX, minZ + i, EAST);
        }
        return positions;
    }

    private static void add(Map<ChunkPos, byte[]> positions, int x, int z, byte side) {
        var key = new ChunkPos(x >> 4, z >> 4);
        var mask = positions.computeIfAbsent(key, ignored -> new byte[COLUMNS]);
        mask[(z & 15) * 16 + (x & 15)] |= side;
    }

    public record Update(ChunkPos chunk, byte[] edges) implements CustomPacketPayload {
        public static final Type<Update> TYPE = new Type<>(Identifier.fromNamespaceAndPath(ClockworkCore.MOD_ID, "town_hall_fence"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Update> CODEC = StreamCodec.of(
                (buffer, update) -> {
                    buffer.writeChunkPos(update.chunk);
                    buffer.writeByteArray(update.edges);
                },
                buffer -> new Update(buffer.readChunkPos(), buffer.readByteArray(COLUMNS)));

        @Override
        public Type<Update> type() {
            return TYPE;
        }
    }

    private record ChunkKey(Identifier dimension, ChunkPos chunk) {}
}
