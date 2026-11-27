package net.sprocketgames.clockwork.core.trail;

import com.google.common.collect.HashMultimap;
import java.util.HashSet;
import java.util.Set;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.attachment.AttachmentSyncHandler;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.attachment.IAttachmentHolder;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import net.sprocketgames.clockwork.core.ClockworkCore;
import net.sprocketgames.clockwork.core.townhall.TownHallData;
import org.jspecify.annotations.Nullable;

public final class GolemTrails {
    public static final double STEP_DISTANCE = 0.125;
    private static final int SYNC_INTERVAL = 20;
    private static final int RECOVERY_BATCHES = TrailData.RECOVERY_INTERVAL / SYNC_INTERVAL;
    private static final DeferredRegister<AttachmentType<?>> ATTACHMENTS =
            DeferredRegister.create(NeoForgeRegistries.Keys.ATTACHMENT_TYPES, ClockworkCore.MOD_ID);
    public static final java.util.function.Supplier<AttachmentType<TrailData>> WEAR =
            ATTACHMENTS.register("grass_wear", () -> AttachmentType.serializable(TrailData::new).sync(new Sync()).build());
    private static final WeakHashMap<ServerLevel, Set<LevelChunk>> dirty = new WeakHashMap<>();
    private static final WeakHashMap<ServerLevel, HashMultimap<Integer, LevelChunk>> recovering = new WeakHashMap<>();

    private GolemTrails() {}

    public static void register(IEventBus modBus) {
        ATTACHMENTS.register(modBus);
        NeoForge.EVENT_BUS.addListener(GolemTrails::sync);
        NeoForge.EVENT_BUS.addListener(GolemTrails::loadChunk);
        NeoForge.EVENT_BUS.addListener(GolemTrails::unloadChunk);
        NeoForge.EVENT_BUS.addListener(GolemTrails::unload);
    }

    public static void tread(ServerLevel level, TownHallData.Settlement colony, Vec3 feet) {
        treadWithin(level, colony::contains, feet);
    }

    public static void treadWithin(ServerLevel level, java.util.function.Predicate<BlockPos> within, Vec3 feet) {
        int top = Mth.floor(feet.y + 0.002);
        var ground = BlockPos.containing(feet.x, top - 1, feet.z);
        var groundChunk = level.getChunkSource().getChunkNow(ground.getX() >> 4, ground.getZ() >> 4);
        if (groundChunk == null || TrailSurface.material(groundChunk.getBlockState(ground)) == null || !within.test(ground)) {
            return;
        }
        var cover = groundChunk.getBlockState(ground.above());
        double aboveGround = feet.y - top;
        float snow = TrailSurface.snowHeight(cover);
        float miniatureFloor = TrailSurface.miniatureFloorHeight(cover);
        if (Math.abs(aboveGround - Math.max(0, snow - 0.125F)) > 0.002
                && (miniatureFloor == 0 || Math.abs(aboveGround - miniatureFloor) > 0.002)) return;
        double radius = TrailData.radius();
        int maxX = Mth.floor(feet.x + radius);
        int maxZ = Mth.floor(feet.z + radius);
        for (int x = Mth.floor(feet.x - radius); x <= maxX; x++) {
            for (int z = Mth.floor(feet.z - radius); z <= maxZ; z++) {
                var pos = new BlockPos(x, ground.getY(), z);
                var chunk = groundChunk.getPos().contains(pos) ? groundChunk : level.getChunkSource().getChunkNow(x >> 4, z >> 4);
                if (chunk != null && within.test(pos) && TrailSurface.material(chunk.getBlockState(pos)) != null) {
                    var data = chunk.getData(WEAR);
                    boolean hadWear = data.hasWear();
                    if (!hadWear) {
                        data.recover(chunk, level.getGameTime());
                    }
                    if (data.tread(chunk, pos, feet.x - x, feet.z - z)) {
                        dirty.computeIfAbsent(level, ignored -> new HashSet<>()).add(chunk);
                    }
                    if (!hadWear && data.hasWear()) {
                        trackRecovery(level, chunk);
                    }
                }
            }
        }
    }

    private static void sync(LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level) || level.getGameTime() % SYNC_INTERVAL != 0) {
            return;
        }
        recover(level);
        var chunks = dirty.remove(level);
        if (chunks == null) {
            return;
        }
        for (var chunk : chunks) {
            var pos = chunk.getPos();
            if (level.getChunkSource().getChunkNow(pos.x(), pos.z()) == chunk) {
                chunk.syncData(WEAR);
            }
            chunk.getData(WEAR).clearChanges();
        }
    }

    private static void recover(ServerLevel level) {
        var chunks = recovering.get(level);
        if (chunks == null) {
            return;
        }
        long now = level.getGameTime();
        int batch = Math.floorMod(now / SYNC_INTERVAL, RECOVERY_BATCHES);
        chunks.get(batch).removeIf(chunk -> {
            var data = chunk.getData(WEAR);
            data.recover(chunk, now);
            if (data.hasChanges()) {
                dirty.computeIfAbsent(level, ignored -> new HashSet<>()).add(chunk);
            }
            return !data.hasWear();
        });
    }

    private static void loadChunk(ChunkEvent.Load event) {
        if (event.getLevel() instanceof ServerLevel level && event.getChunk() instanceof LevelChunk chunk) {
            var data = chunk.getExistingDataOrNull(WEAR);
            if (data != null && data.hasWear()) {
                data.recover(chunk, level.getGameTime());
                // Players get the recovered state when they begin tracking the chunk.
                data.clearChanges();
                if (data.hasWear()) {
                    trackRecovery(level, chunk);
                }
            }
        }
    }

    private static void unloadChunk(ChunkEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel level && event.getChunk() instanceof LevelChunk chunk) {
            var chunks = recovering.get(level);
            if (chunks != null) {
                chunks.remove(recoveryBatch(chunk), chunk);
            }
        }
    }

    private static void trackRecovery(ServerLevel level, LevelChunk chunk) {
        recovering.computeIfAbsent(level, ignored -> HashMultimap.create()).put(recoveryBatch(chunk), chunk);
    }

    private static int recoveryBatch(LevelChunk chunk) {
        var pos = chunk.getPos();
        return Math.floorMod(31 * pos.x() + pos.z(), RECOVERY_BATCHES);
    }

    private static void unload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel level) {
            dirty.remove(level);
            recovering.remove(level);
        }
    }

    private static final class Sync implements AttachmentSyncHandler<TrailData> {
        @Override
        public void write(RegistryFriendlyByteBuf buffer, TrailData data, boolean initial) {
            data.write(buffer, initial);
        }

        @Override
        public TrailData read(IAttachmentHolder holder, RegistryFriendlyByteBuf buffer, @Nullable TrailData previous) {
            var data = previous == null ? new TrailData() : previous;
            data.read((LevelChunk)holder, buffer);
            return data;
        }
    }
}
