package net.sprocketgames.clockwork.core.trail;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.handler.codec.DecoderException;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.neoforged.neoforge.common.util.ValueIOSerializable;
import org.jspecify.annotations.Nullable;

/** Wear samples on the edges and interior of each grass block. */
public final class TrailData implements ValueIOSerializable {
    public static final int SUBDIVISIONS = 8;
    public static final int SIDE = SUBDIVISIONS + 1;
    public static final int MAX_VISIBLE_WEAR = 12;
    static final int RECOVERY_INTERVAL = 400;
    private static final int SAMPLE_COUNT = SIDE * SIDE;
    private static final int HIDDEN_WEAR = 12;
    private static final int QUANTUM = 7;
    // A little extra wear keeps busy paths at their fullest shade between steps.
    private static final int MAX_WEAR = HIDDEN_WEAR + (MAX_VISIBLE_WEAR + 1) * QUANTUM - 1;
    private static final int MAX_SURFACES = 512;
    private static final String RECOVERY_TICK = "recovery_tick";
    private static final double RADIUS = 0.24;
    private static final Codec<byte[]> WEAR_CODEC = Codec.BYTE_BUFFER.xmap(buffer -> {
        var copy = new byte[buffer.remaining()];
        buffer.duplicate().get(copy);
        return copy;
    }, ByteBuffer::wrap);
    private static final Codec<List<Surface>> SAVE_CODEC = RecordCodecBuilder.<Surface>create(instance -> instance.group(
            Codec.INT.fieldOf("pos").forGetter(Surface::key),
            WEAR_CODEC.fieldOf("wear").forGetter(Surface::wear)
    ).apply(instance, Surface::new)).listOf();

    private final Int2ObjectOpenHashMap<Int2ObjectOpenHashMap<byte[]>> sections = new Int2ObjectOpenHashMap<>();
    private final IntOpenHashSet changed = new IntOpenHashSet();
    private final Int2ObjectOpenHashMap<byte[]> established = new Int2ObjectOpenHashMap<>();
    private boolean recoverable;
    private int surfaceCount;
    private long recoveryTick = Long.MIN_VALUE;

    static double radius() {
        return RADIUS;
    }

    boolean tread(net.minecraft.world.level.chunk.ChunkAccess chunk, BlockPos pos, double x, double z) {
        int key = pos.getY() << 8 | (pos.getZ() & 15) << 4 | (pos.getX() & 15);
        byte[] wear = get(key);
        if (wear == null && surfaceCount >= MAX_SURFACES) {
            return false;
        }
        boolean modified = false;
        boolean shadeChanged = false;
        int minU = Math.max(0, (int)Math.ceil((x - RADIUS) * SUBDIVISIONS));
        int maxU = Math.min(SUBDIVISIONS, (int)Math.floor((x + RADIUS) * SUBDIVISIONS));
        int minV = Math.max(0, (int)Math.ceil((z - RADIUS) * SUBDIVISIONS));
        int maxV = Math.min(SUBDIVISIONS, (int)Math.floor((z + RADIUS) * SUBDIVISIONS));
        for (int v = minV; v <= maxV; v++) {
            double dz = v / (double)SUBDIVISIONS - z;
            for (int u = minU; u <= maxU; u++) {
                double dx = u / (double)SUBDIVISIONS - x;
                double influence = Math.max(0, 1 - (dx * dx + dz * dz) / (RADIUS * RADIUS));
                int increase = (int)Math.round(4 * influence * influence);
                if (increase == 0) {
                    continue;
                }
                if (wear == null) {
                    wear = new byte[SAMPLE_COUNT];
                    put(key, wear);
                }
                int index = v * SIDE + u;
                int previous = wear[index];
                int next = Math.min(MAX_WEAR, previous + increase);
                if (previous != next) {
                    wear[index] = (byte)next;
                    modified = true;
                    if (shade(previous) != shade(next)) {
                        shadeChanged = true;
                    }
                }
            }
        }
        if (modified) {
            recoverable = true;
            chunk.markUnsaved();
        }
        return shadeChanged && changed.add(key);
    }

    /** Seed the same sub-block wear samples used by walking golems during chunk decoration. */
    public void seed(net.minecraft.world.level.chunk.ChunkAccess chunk, BlockPos ground, double x, double z, int passes) {
        for (int i = 0; i < passes; i++) tread(chunk, ground, x, z);
        int key = ground.getY() << 8 | (ground.getZ() & 15) << 4 | (ground.getX() & 15);
        var samples = get(key);
        if (samples != null) established.put(key, samples.clone());
        recoverable = false;
    }

    boolean hasWear() {
        return recoverable;
    }

    void recover(LevelChunk chunk, long now) {
        if (!hasWear() || recoveryTick == Long.MIN_VALUE || now < recoveryTick) {
            recoveryTick = now;
            if (hasWear()) {
                chunk.markUnsaved();
            }
            return;
        }
        long intervals = (now - recoveryTick) / RECOVERY_INTERVAL;
        if (intervals == 0) {
            return;
        }
        recoveryTick += intervals * RECOVERY_INTERVAL;
        int decrease = (int)Math.min(MAX_WEAR, intervals);
        recoverable = false;
        var sectionIterator = sections.values().iterator();
        while (sectionIterator.hasNext()) {
            var section = sectionIterator.next();
            var surfaces = section.int2ObjectEntrySet().fastIterator();
            while (surfaces.hasNext()) {
                var entry = surfaces.next();
                var wear = entry.getValue();
                var baseline = established.get(entry.getIntKey());
                boolean remains = false;
                boolean shadeChanged = false;
                for (int i = 0; i < wear.length; i++) {
                    int floor = baseline == null ? 0 : baseline[i];
                    int next = Math.max(floor, wear[i] - decrease);
                    recoverable |= next > floor;
                    remains |= next != 0;
                    shadeChanged |= shade(wear[i]) != shade(next);
                    wear[i] = (byte)next;
                }
                if (shadeChanged) {
                    changed.add(entry.getIntKey());
                }
                if (!remains) {
                    surfaces.remove();
                    surfaceCount--;
                }
            }
            if (section.isEmpty()) {
                sectionIterator.remove();
            }
        }
        chunk.markUnsaved();
    }

    boolean hasChanges() {
        return !changed.isEmpty();
    }

    private static int shade(int wear) {
        return Math.clamp((wear - HIDDEN_WEAR) / QUANTUM, 0, MAX_VISIBLE_WEAR);
    }

    private byte[] get(int key) {
        var section = sections.get(key >> 12);
        return section == null ? null : section.get(key);
    }

    private synchronized void put(int key, byte[] wear) {
        if (sections.computeIfAbsent(key >> 12, ignored -> new Int2ObjectOpenHashMap<>()).put(key, wear) == null) {
            surfaceCount++;
        }
    }

    private synchronized boolean remove(int key) {
        var section = sections.get(key >> 12);
        if (section == null || section.remove(key) == null) {
            return false;
        }
        surfaceCount--;
        if (section.isEmpty()) {
            sections.remove(key >> 12);
        }
        return true;
    }

    /** Client arrays are replaced on update, so section builders can safely retain a snapshot. */
    public synchronized List<Surface> surfaces(int sectionY) {
        var section = sections.get(sectionY);
        if (section == null) {
            return List.of();
        }
        var surfaces = new ArrayList<Surface>(section.size());
        section.int2ObjectEntrySet().forEach(entry -> surfaces.add(new Surface(entry.getIntKey(), entry.getValue())));
        return surfaces;
    }

    @Override
    public void serialize(ValueOutput output) {
        var surfaces = sections.keySet().intStream().mapToObj(this::surfaces).flatMap(List::stream)
                .map(surface -> new Surface(surface.key, surface.wear.clone())).toList();
        output.store("surfaces", SAVE_CODEC, surfaces);
        if (!established.isEmpty()) output.store("established", SAVE_CODEC, established.int2ObjectEntrySet().stream()
                .map(e -> new Surface(e.getIntKey(), e.getValue().clone())).toList());
        if (hasWear() && recoveryTick != Long.MIN_VALUE) {
            output.store(RECOVERY_TICK, Codec.LONG, recoveryTick);
        }
    }

    @Override
    public void deserialize(ValueInput input) {
        sections.clear();
        changed.clear();
        surfaceCount = 0;
        recoverable = false;
        established.clear();
        for (var surface : input.read("established", SAVE_CODEC).orElse(List.of())) {
            if (surface.wear.length == SAMPLE_COUNT && established.size() < MAX_SURFACES) established.put(surface.key, surface.wear);
        }
        recoveryTick = input.read(RECOVERY_TICK, Codec.LONG).orElse(Long.MIN_VALUE);
        for (var surface : input.read("surfaces", SAVE_CODEC).orElse(List.of())) {
            if (surface.wear.length == SAMPLE_COUNT && surfaceCount < MAX_SURFACES) {
                put(surface.key, surface.wear);
                recoverable |= !Arrays.equals(surface.wear, established.get(surface.key));
            }
        }
    }

    void clearChanges() {
        changed.clear();
    }

    void write(RegistryFriendlyByteBuf buffer, boolean initial) {
        if (initial) {
            var visible = sections.keySet().intStream().mapToObj(this::surfaces).flatMap(List::stream)
                    .filter(surface -> surface.visible()).toList();
            buffer.writeVarInt(visible.size());
            visible.forEach(surface -> writeSurface(buffer, surface.key, surface.wear));
        } else {
            buffer.writeVarInt(changed.size());
            changed.forEach(key -> writeSurface(buffer, key, get(key)));
        }
    }

    private static void writeSurface(RegistryFriendlyByteBuf buffer, int key, @Nullable byte[] wear) {
        buffer.writeVarInt(key);
        for (int i = 0; i < SAMPLE_COUNT; i += 2) {
            int a = wear == null ? 0 : shade(wear[i]);
            int b = wear != null && i + 1 < SAMPLE_COUNT ? shade(wear[i + 1]) : 0;
            buffer.writeByte(a | b << 4);
        }
    }

    void read(LevelChunk chunk, RegistryFriendlyByteBuf buffer) {
        int count = buffer.readVarInt();
        if (count < 0 || count > MAX_SURFACES) {
            throw new DecoderException("Invalid number of trail surfaces");
        }
        var dirtySections = new IntOpenHashSet();
        for (int i = 0; i < count; i++) {
            int key = buffer.readVarInt();
            var wear = new byte[SAMPLE_COUNT];
            int visible = 0;
            for (int j = 0; j < wear.length; j += 2) {
                int pair = buffer.readUnsignedByte();
                visible |= pair;
                wear[j] = (byte)(pair & 15);
                if (j + 1 < wear.length) {
                    wear[j + 1] = (byte)(pair >>> 4);
                }
            }
            if (visible == 0) {
                if (remove(key)) {
                    dirtySections.add(key >> 12);
                }
            } else if (!Arrays.equals(wear, get(key))) {
                put(key, wear);
                dirtySections.add(key >> 12);
            }
        }
        var level = chunk.getLevel();
        var chunkPos = chunk.getPos();
        dirtySections.forEach(y -> {
            // A position in the middle of the section avoids invalidating adjacent sections too.
            var pos = new BlockPos(chunkPos.getMinBlockX() + 8, (y << 4) + 8, chunkPos.getMinBlockZ() + 8);
            var state = chunk.getBlockState(pos);
            level.sendBlockUpdated(pos, state, state, Block.UPDATE_CLIENTS);
        });
    }

    public record Surface(int key, byte[] wear) {
        public BlockPos position(ChunkPos chunk) {
            return new BlockPos(chunk.getMinBlockX() + (key & 15), key >> 8, chunk.getMinBlockZ() + (key >> 4 & 15));
        }

        private boolean visible() {
            for (byte value : wear) {
                if (shade(value) != 0) {
                    return true;
                }
            }
            return false;
        }
    }
}
