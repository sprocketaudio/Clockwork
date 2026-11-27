package net.sprocketgames.clockwork.core.golem;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;
import net.sprocketgames.clockwork.core.ClockworkCore;
import net.sprocketgames.clockwork.core.CoreContent;
import org.jspecify.annotations.Nullable;

public final class GolemRoster extends SavedData {
    private static final int DEPARTURE_LIMIT = 16;
    private static final int ACTIVE_LIMIT = 48;
    private static final SavedDataType<GolemRoster> TYPE = new SavedDataType<>(
            Identifier.fromNamespaceAndPath(ClockworkCore.MOD_ID, "golem_roster"),
            () -> new GolemRoster(List.of()), Departure.CODEC.listOf().xmap(GolemRoster::new,
                    roster -> roster.departures.values().stream().flatMap(List::stream).toList()));

    private final Map<UUID, List<Departure>> departures = new HashMap<>();

    private GolemRoster(List<Departure> saved) {
        saved.forEach(this::add);
    }

    private static GolemRoster get(ServerLevel level) {
        return level.getServer().getDataStorage().computeIfAbsent(TYPE);
    }

    private void add(Departure departure) {
        var history = departures.computeIfAbsent(departure.settlement, id -> new ArrayList<>());
        history.add(departure);
        if (history.size() > DEPARTURE_LIMIT) {
            history.removeFirst();
        }
    }

    static void recordDeparture(ServerLevel level, GolemRecords.Entry entry, Sighting sighting, boolean died) {
        if (entry.membership() != GolemRecords.Membership.ADMITTED) return;
        entry.settlement().ifPresent(settlement -> {
            var roster = get(level);
            roster.add(new Departure(settlement, sighting, died));
            roster.setDirty();
        });
    }

    public static List<Row> snapshot(ServerLevel hallLevel, UUID settlement) {
        var rows = new ArrayList<>(currentSnapshot(hallLevel, settlement));
        addDepartures(hallLevel, settlement, rows);
        return List.copyOf(rows);
    }

    public static List<Row> currentSnapshot(ServerLevel hallLevel, UUID settlement) {
        var records = GolemRecords.get(hallLevel);
        var rows = new ArrayList<Row>();
        var workers = records.rosterWorkers(settlement, ACTIVE_LIMIT);
        for (var entry : workers) {
            rows.add(current(hallLevel, entry));
        }
        int count = records.admittedCount(settlement);
        if (count > workers.size()) {
            rows.add(new Row(tr("more", count - workers.size()), Component.empty()));
        }
        return List.copyOf(rows);
    }

    private static void addDepartures(ServerLevel hallLevel, UUID settlement, List<Row> rows) {
        for (var departure : get(hallLevel).departures.getOrDefault(settlement, List.of()).reversed()) {
            rows.add(new Row(departure.sighting.name, withLocation(hallLevel, tr(departure.died ? "died" : "packed"),
                    departure.sighting)));
        }
    }

    private static Row current(ServerLevel hallLevel, GolemRecords.Entry entry) {
        var sighting = entry.history().lastSeen;
        if (entry.form() == GolemRecords.Form.LIVING || entry.form() == GolemRecords.Form.FREEZING) {
            for (var dimension : hallLevel.getServer().getAllLevels()) {
                if (dimension.getEntity(entry.id()) instanceof MiniatureGolem worker
                        && entry.token().equals(worker.identityToken()) && !worker.isRemoved()) {
                    var current = Sighting.of(dimension, worker.blockPosition(), worker.getCustomName());
                    Component status;
                    if (!worker.isAlive()) {
                        status = tr("died");
                    } else if (entry.form() == GolemRecords.Form.FREEZING) {
                        status = tr("frozen");
                    } else if (worker.condition(dimension) == 0) {
                        status = tr("stopped");
                    } else {
                        status = worker.workWarning().orElseGet(() ->
                                worker.workplace(dimension).map(WorkerActivity.Workplace::name).orElseGet(() -> tr("unassigned")));
                    }
                    var target = dimension == hallLevel && worker.isAlive() ? Optional.of(entry.id()) : Optional.<UUID>empty();
                    return new Row(current.name, withLocation(hallLevel, status, current), target);
                }
            }
        }
        var status = switch (entry.form()) {
            case STATUE, FREEZING -> tr("frozen");
            case CARRIED_LIVING, CARRIED_STATUE, CARRIED_FROZEN -> tr("carried");
            default -> tr(sighting != null && chunkUnloaded(hallLevel, sighting) ? "last_chunk_unloaded" : "not_loaded");
        };
        if (sighting == null) {
            return new Row(CoreContent.MINIATURE_GOLEM.get().getDescription(), status);
        }
        var target = statuePosition(hallLevel, entry);
        return new Row(sighting.name, withLocation(hallLevel, status, sighting), target == null ? Optional.empty() : Optional.of(entry.id()));
    }

    public static Optional<Highlight> locate(ServerLevel level, UUID settlement, UUID workerId) {
        var entry = GolemRecords.get(level).admittedWorker(settlement, workerId);
        if (entry == null) return Optional.empty();
        if ((entry.form() == GolemRecords.Form.LIVING || entry.form() == GolemRecords.Form.FREEZING)
                && level.getEntity(workerId) instanceof MiniatureGolem worker && worker.isAlive()
                && entry.token().equals(worker.identityToken())) {
            return Optional.of(new Highlight(workerId, worker.getId(), worker.blockPosition()));
        }
        var statue = statuePosition(level, entry);
        return statue == null ? Optional.empty() : Optional.of(new Highlight(workerId, -1, statue));
    }

    private static @Nullable BlockPos statuePosition(ServerLevel level, GolemRecords.Entry entry) {
        var sighting = entry.history().lastSeen;
        if (entry.form() != GolemRecords.Form.STATUE || sighting == null) return null;
        var location = sighting.location();
        var pos = location.pos();
        if (!location.dimension().equals(level.dimension()) || !level.hasChunkAt(pos)
                || !(level.getBlockEntity(pos) instanceof MiniatureStatueData statue)
                || statue.identity == null || !entry.id().equals(statue.identity.id()) || !entry.token().equals(statue.identity.token())) {
            return null;
        }
        return pos;
    }

    private static boolean chunkUnloaded(ServerLevel hallLevel, Sighting sighting) {
        var location = sighting.location();
        var level = hallLevel.getServer().getLevel(location.dimension());
        return level != null && !level.hasChunkAt(location.pos());
    }

    private static Component withLocation(ServerLevel hallLevel, Component status, Sighting sighting) {
        var location = sighting.location;
        var pos = location.pos();
        return location.dimension().equals(hallLevel.dimension())
                ? tr("at", status, pos.getX(), pos.getY(), pos.getZ())
                : tr("in_dimension", status, pos.getX(), pos.getY(), pos.getZ(), location.dimension().identifier().toString());
    }

    private static Component tr(String name, Object... args) {
        return Component.translatable("clockwork_core.town_hall.roster." + name, args);
    }

    record Sighting(Component name, GlobalPos location) {
        static final Codec<Sighting> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                ComponentSerialization.CODEC.fieldOf("name").forGetter(Sighting::name),
                GlobalPos.CODEC.fieldOf("location").forGetter(Sighting::location)
        ).apply(instance, Sighting::new));

        static Sighting of(ServerLevel level, net.minecraft.core.BlockPos pos, @Nullable Component name) {
            return new Sighting(name == null ? CoreContent.MINIATURE_GOLEM.get().getDescription() : name.copy(),
                    GlobalPos.of(level.dimension(), pos.immutable()));
        }
    }

    private record Departure(UUID settlement, Sighting sighting, boolean died) {
        private static final Codec<Departure> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                UUIDUtil.CODEC.fieldOf("settlement").forGetter(Departure::settlement),
                Sighting.CODEC.fieldOf("sighting").forGetter(Departure::sighting),
                Codec.BOOL.fieldOf("died").forGetter(Departure::died)
        ).apply(instance, Departure::new));
    }

    public record Row(Component name, Component status, Optional<UUID> locateId) {
        public Row(Component name, Component status) {
            this(name, status, Optional.empty());
        }

        private static final StreamCodec<RegistryFriendlyByteBuf, Row> STREAM_CODEC = StreamCodec.composite(
                ComponentSerialization.TRUSTED_STREAM_CODEC, Row::name,
                ComponentSerialization.TRUSTED_STREAM_CODEC, Row::status,
                ByteBufCodecs.optional(UUIDUtil.STREAM_CODEC), Row::locateId, Row::new);
        public static final StreamCodec<RegistryFriendlyByteBuf, Optional<List<Row>>> SNAPSHOT_CODEC =
                ByteBufCodecs.optional(STREAM_CODEC.apply(ByteBufCodecs.list(ACTIVE_LIMIT + DEPARTURE_LIMIT + 1)));
    }

    public record Locate(int menuId, int row) implements CustomPacketPayload {
        public static final Type<Locate> TYPE = new Type<>(Identifier.fromNamespaceAndPath(ClockworkCore.MOD_ID, "locate_golem"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Locate> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Locate::menuId, ByteBufCodecs.VAR_INT, Locate::row, Locate::new);

        @Override
        public Type<Locate> type() { return TYPE; }
    }

    public record Highlight(UUID worker, int entityId, BlockPos position) implements CustomPacketPayload {
        public static final Type<Highlight> TYPE = new Type<>(Identifier.fromNamespaceAndPath(ClockworkCore.MOD_ID, "golem_highlight"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Highlight> CODEC = StreamCodec.composite(
                UUIDUtil.STREAM_CODEC, Highlight::worker, ByteBufCodecs.INT, Highlight::entityId,
                BlockPos.STREAM_CODEC, Highlight::position, Highlight::new);

        @Override
        public Type<Highlight> type() { return TYPE; }
    }
}
