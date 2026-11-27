package net.sprocketgames.clockwork.core.golem;

import net.sprocketgames.clockwork.core.townhall.SettlementOwner;
import net.sprocketgames.clockwork.core.townhall.TownHallData;
import net.minecraft.world.entity.player.Player;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.sprocketgames.clockwork.core.ClockworkCore;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.UUIDUtil;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;
import net.minecraft.world.level.storage.SavedDataStorage;
import org.jspecify.annotations.Nullable;

public final class GolemRecords extends SavedData {
    private static final Codec<GolemRecords> CODEC = Entry.CODEC.listOf()
            .xmap(GolemRecords::new, data -> new ArrayList<>(data.records.values()));
    private static final SavedDataType<GolemRecords> TYPE = new SavedDataType<>(
            Identifier.fromNamespaceAndPath(ClockworkCore.MOD_ID, "golems"), GolemRecords::new, CODEC);

    private final Map<UUID, Entry> records = new LinkedHashMap<>();
    private final Map<UUID, LinkedHashSet<UUID>> admitted = new LinkedHashMap<>();
    private final Map<UUID, LinkedHashSet<UUID>> waiting = new LinkedHashMap<>();

    public GolemRecords() {
        this(List.of());
    }

    private GolemRecords(List<Entry> entries) {
        for (Entry entry : entries) {
            if (entry.startingTrait == null) {
                // Legacy traits came from the UUID and were never written to the save.
                var trait = Math.floorMod(entry.id.hashCode(), 3) == 1 ? MechanicalTrait.PRECISE_GEARS
                        : MechanicalTrait.forIdentity(entry.id);
                entry = entry.withProgress(entry.experience, trait, entry.mastered);
                setDirty();
            }
            var mastered = new LinkedHashSet<>(entry.mastered);
            entry.experience.forEach((skill, xp) -> unlockMastery(mastered, skill, xp));
            if (!mastered.equals(entry.mastered)) {
                entry = entry.withProgress(entry.experience, entry.startingTrait, Set.copyOf(mastered));
                setDirty();
            }
            write(entry);
        }
    }

    public static GolemRecords get(ServerLevel level) {
        return get(level.getServer().getDataStorage());
    }

    public static GolemRecords get(SavedDataStorage storage) {
        return storage.computeIfAbsent(TYPE);
    }

    @Nullable Entry discoverStatue(UUID id, UUID token, MechanicalTrait trait, Map<Identifier, Integer> experience) {
        return discover(id, token, trait, experience, Form.STATUE, true);
    }

    public @Nullable Entry discoverLiving(UUID id, UUID token, MechanicalTrait trait, Map<Identifier, Integer> experience) {
        return discover(id, token, trait, experience, Form.LIVING, true);
    }

    @Nullable Entry trackIndependent(UUID id, UUID token) {
        return discover(id, token, MechanicalTrait.forIdentity(id), Map.of(), Form.LIVING, false);
    }

    public void retireIndependent(UUID id, UUID token) {
        var entry = find(id, token, Form.LIVING);
        if (entry != null && entry.settlement().isEmpty()) retire(entry);
    }

    private @Nullable Entry discover(UUID id, UUID token, MechanicalTrait trait, Map<Identifier, Integer> experience, Form form,
                                     boolean generated) {
        var existing = records.get(id);
        if (existing != null) return find(id, token, form);
        var mastered = new LinkedHashSet<Identifier>();
        experience.forEach((skill, xp) -> unlockMastery(mastered, skill, xp));
        var entry = new Entry(id, token, form, Membership.UNREGISTERED, Optional.empty(),
                experience, generated ? GolemMaintenance.forDiscovery(id) : GolemMaintenance.full(),
                trait, Set.copyOf(mastered), new GolemHistory());
        save(entry);
        return entry;
    }

    public Entry createPortable() {
        return create(Form.PORTABLE);
    }

    Entry createStatue() {
        return create(Form.STATUE);
    }

    private Entry create(Form form) {
        var id = UUID.randomUUID();
        var entry = new Entry(id, UUID.randomUUID(), form, Membership.UNREGISTERED,
                Optional.empty(), Map.of(), GolemMaintenance.full(), MechanicalTrait.forIdentity(id), Set.of(), new GolemHistory());
        save(entry);
        return entry;
    }

    public @Nullable Entry find(UUID id, UUID token, Form expected) {
        var entry = records.get(id);
        return entry != null && entry.token.equals(token) && entry.form == expected ? entry : null;
    }

    public int startingBonus(UUID id, GolemBonus effect) {
        var entry = records.get(id);
        return entry == null || entry.startingTrait == null ? 0 : entry.startingTrait.bonus(effect);
    }

    @Nullable Entry admittedWorker(UUID settlement, UUID worker) {
        var workers = admitted.get(settlement);
        return workers != null && workers.contains(worker) ? records.get(worker) : null;
    }

    public int admittedCount(UUID settlement) {
        var workers = admitted.get(settlement);
        return workers == null ? 0 : workers.size();
    }

    public List<UUID> admittedWorkers(UUID settlement) {
        var workers = admitted.get(settlement);
        return workers == null ? List.of() : List.copyOf(workers);
    }

    public List<Entry> colonyMembers(UUID settlement) {
        return rosterWorkers(settlement, Integer.MAX_VALUE);
    }

    List<Entry> rosterWorkers(UUID settlement, int max) {
        var workers = admitted.get(settlement);
        return workers == null ? List.of() : workers.stream().limit(max).map(records::get).toList();
    }

    void observe(Entry entry, GolemRoster.Sighting sighting) {
        if (entry.settlement.isPresent() && !sighting.equals(entry.history.lastSeen)) {
            entry.history.lastSeen = sighting;
            setDirty();
        }
    }

    public boolean canStaff(UUID worker, UUID settlement) {
        var entry = records.get(worker);
        return entry != null && entry.form == Form.LIVING && entry.membership == Membership.ADMITTED
                && entry.settlement.filter(settlement::equals).isPresent() && entry.maintenance.condition() > 0;
    }

    public int waitingCount(UUID settlement) {
        var queue = waiting.get(settlement);
        return queue == null ? 0 : queue.size();
    }

    public void freezeColony(ServerLevel level, UUID settlement) {
        var affected = new LinkedHashSet<>(admitted.getOrDefault(settlement, new LinkedHashSet<>()));
        affected.addAll(waiting.getOrDefault(settlement, new LinkedHashSet<>()));
        for (UUID id : affected) {
            var entry = records.get(id);
            if (entry.form == Form.CARRIED_LIVING) {
                save(entry.withForm(Form.CARRIED_FROZEN));
            } else if (entry.form == Form.LIVING) {
                save(entry.withForm(Form.FREEZING));
                for (var dimension : level.getServer().getAllLevels()) {
                    if (dimension.getEntity(id) instanceof MiniatureGolem worker) {
                        worker.freezeForRemoval(dimension, entry);
                        break;
                    }
                }
            }
        }
    }

    @Nullable Entry carried(UUID id, UUID token) {
        var entry = records.get(id);
        if (entry == null || !entry.token.equals(token)) return null;
        return switch (entry.form) {
            case CARRIED_LIVING, CARRIED_STATUE, CARRIED_FROZEN -> entry;
            default -> null;
        };
    }

    boolean superseded(UUID id, UUID token) {
        var entry = records.get(id);
        return entry != null && (!entry.token.equals(token) || entry.form != Form.LIVING && entry.form != Form.FREEZING);
    }

    @Nullable Entry pendingFreeze(UUID id, @Nullable UUID token) {
        return token == null ? null : find(id, token, Form.FREEZING);
    }

    Entry carry(Entry entry, Form form) {
        var carried = new Entry(entry.id, UUID.randomUUID(), form, entry.membership, entry.settlement,
                entry.experience, entry.maintenance, entry.startingTrait, entry.mastered, entry.history);
        save(carried);
        return carried;
    }

    void restoreLiving(Entry entry) { save(entry.withForm(Form.LIVING)); }

    public Entry place(Entry entry) {
        var placed = entry.withForm(Form.STATUE);
        save(placed);
        return placed;
    }

    public Entry revive(Entry entry, @Nullable UUID settlement, int capacity) {
        entry.history.fullyOxidized = false;
        Entry revived = entry.withForm(Form.LIVING);
        if (settlement != null && entry.membership == Membership.UNREGISTERED) {
            boolean hasRoom = admittedCount(settlement) < capacity;
            revived = new Entry(entry.id, entry.token, Form.LIVING, hasRoom ? Membership.ADMITTED : Membership.WAITING,
                    Optional.of(settlement), entry.experience, entry.maintenance, entry.startingTrait, entry.mastered, entry.history);
        }
        save(revived);
        return revived;
    }

    public void limitAdmissions(UUID settlement, int capacity) {
        while (admittedCount(settlement) > capacity) {
            var worker = records.get(admitted.get(settlement).getLast());
            save(worker.withMembership(Membership.WAITING));
        }
    }

    public void reconcileCapacity(ServerLevel level, UUID settlement, int capacity) {
        limitAdmissions(settlement, capacity);
        while (admittedCount(settlement) < capacity && waitingCount(settlement) > 0) {
            admitNext(settlement);
        }
        GolemMilestones.rosterChanged(level, settlement);
    }

    public void freeze(Entry entry) {
        entry.history.fullyOxidized = true;
        save(entry.withForm(Form.STATUE));
    }

    public Entry pickUp(Entry entry) {
        var portable = new Entry(entry.id, UUID.randomUUID(), Form.PORTABLE, Membership.UNREGISTERED, Optional.empty(),
                entry.experience, entry.maintenance, entry.startingTrait, entry.mastered, entry.history);
        save(portable);
        if (entry.membership == Membership.ADMITTED) {
            UUID settlement = entry.settlement.orElseThrow();
            admitNext(settlement);
        }
        return portable;
    }

    private void admitNext(UUID settlement) {
        var queue = waiting.get(settlement);
        if (queue != null && !queue.isEmpty()) {
            Entry candidate = records.get(queue.getFirst());
            save(candidate.withMembership(Membership.ADMITTED));
        }
    }

    void gainExperience(Entry entry, Identifier skill) {
        int current = entry.experience.getOrDefault(skill, 0);
        if (current < Integer.MAX_VALUE) {
            var experience = new LinkedHashMap<>(entry.experience);
            experience.put(skill, current + 1);
            var mastered = entry.mastered;
            if (!mastered.contains(skill) && qualifiesForMastery(skill, current + 1)) {
                var unlocked = new LinkedHashSet<>(mastered);
                unlocked.add(skill);
                mastered = Set.copyOf(unlocked);
            }
            save(entry.withProgress(Map.copyOf(experience), entry.startingTrait, mastered));
        }
    }

    private static void unlockMastery(Set<Identifier> mastered, Identifier skill, int experience) {
        if (!mastered.contains(skill) && qualifiesForMastery(skill, experience)) {
            mastered.add(skill);
        }
    }

    private static boolean qualifiesForMastery(Identifier skill, int experience) {
        return ProfessionSkill.mastery(skill) != null && ProfessionSkill.level(experience) == ProfessionSkill.MAX_LEVEL;
    }

    void setMaintenance(Entry entry, int condition, int lubrication) {
        if (entry.maintenance.set(condition, lubrication)) {
            setDirty();
        }
    }

    void recordActiveWork(Entry entry, int ticks) {
        if (entry.maintenance.advance(ticks, startingBonus(entry.id, GolemBonus.WEAR_SAVING),
                startingBonus(entry.id, GolemBonus.GREASE_SAVING))) {
            setDirty();
        }
    }

    void retire(Entry entry) {
        records.remove(entry.id);
        releaseMembership(entry);
        if (entry.membership == Membership.ADMITTED) {
            admitNext(entry.settlement.orElseThrow());
        }
        setDirty();
    }

    private void save(Entry entry) {
        write(entry);
        setDirty();
    }

    private void write(Entry entry) {
        Entry old = records.put(entry.id, entry);
        if (old != null && old.membership == entry.membership && old.settlement.equals(entry.settlement)) {
            return;
        }
        if (old != null) {
            releaseMembership(old);
        }
        if (entry.membership == Membership.ADMITTED) {
            admitted.computeIfAbsent(entry.settlement.orElseThrow(), ignored -> new LinkedHashSet<>()).add(entry.id);
        } else if (entry.membership == Membership.WAITING) {
            waiting.computeIfAbsent(entry.settlement.orElseThrow(), ignored -> new LinkedHashSet<>()).add(entry.id);
        }
    }

    private void releaseMembership(Entry entry) {
        if (entry.membership == Membership.ADMITTED) {
            admitted.computeIfPresent(entry.settlement.orElseThrow(), (id, workers) -> {
                workers.remove(entry.id);
                return workers.isEmpty() ? null : workers;
            });
        } else if (entry.membership == Membership.WAITING) {
            UUID settlement = entry.settlement.orElseThrow();
            var queue = waiting.get(settlement);
            queue.remove(entry.id);
            if (queue.isEmpty()) {
                waiting.remove(settlement);
            }
        }
    }

    public record Entry(UUID id, UUID token, Form form, Membership membership, Optional<UUID> settlement,
                        Map<Identifier, Integer> experience, GolemMaintenance maintenance,
                        @Nullable MechanicalTrait startingTrait, Set<Identifier> mastered, GolemHistory history) {
        private Entry withMembership(Membership next) {
            return new Entry(id, token, form, next, settlement, experience, maintenance, startingTrait, mastered, history);
        }

        public boolean mayManage(ServerLevel level, Player player) {
            var town = settlement.map(TownHallData.get(level)::settlement).orElse(null);
            var owner = SettlementOwner.of(player);
            return town != null ? town.owner().equals(owner) : settlement.filter(TownHallData.identityForOwner(owner)::equals).isPresent();
        }

        private static final Codec<Entry> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                UUIDUtil.CODEC.fieldOf("id").forGetter(Entry::id),
                UUIDUtil.CODEC.fieldOf("token").forGetter(Entry::token),
                StringRepresentable.fromEnum(Form::values).fieldOf("form").forGetter(Entry::form),
                StringRepresentable.fromEnum(Membership::values).fieldOf("membership").forGetter(Entry::membership),
                UUIDUtil.CODEC.optionalFieldOf("settlement").forGetter(Entry::settlement),
                Codec.unboundedMap(Identifier.CODEC, Codec.intRange(0, Integer.MAX_VALUE))
                        .optionalFieldOf("experience", Map.of()).forGetter(Entry::experience),
                GolemMaintenance.CODEC.forGetter(Entry::maintenance),
                Codec.STRING.optionalFieldOf("mechanical_trait", "").forGetter(entry ->
                        entry.startingTrait == null ? "" : entry.startingTrait.getSerializedName()),
                Identifier.CODEC.listOf().xmap(Set::copyOf, List::copyOf)
                        .optionalFieldOf("mastered", Set.of()).forGetter(Entry::mastered),
                GolemHistory.CODEC.codec().optionalFieldOf("milestones").forGetter(entry -> Optional.of(entry.history))
        ).apply(instance, (id, token, form, membership, settlement, experience, maintenance, trait, mastered, history) ->
                new Entry(id, token, form, membership, settlement, experience, maintenance, MechanicalTrait.read(trait), mastered,
                        history.orElseGet(GolemHistory::new))));

        Entry withForm(Form form) {
            return new Entry(id, token, form, membership, settlement, experience, maintenance, startingTrait, mastered, history);
        }

        Entry withProgress(Map<Identifier, Integer> experience, @Nullable MechanicalTrait trait, Set<Identifier> mastered) {
            return new Entry(id, token, form, membership, settlement, experience, maintenance, trait, mastered, history);
        }
    }

    public enum Form implements StringRepresentable {
        PORTABLE, STATUE, LIVING, FREEZING, CARRIED_LIVING, CARRIED_STATUE, CARRIED_FROZEN;

        @Override
        public String getSerializedName() {
            return name().toLowerCase(java.util.Locale.ROOT);
        }
    }

    public enum Membership implements StringRepresentable {
        UNREGISTERED, WAITING, ADMITTED;

        @Override
        public String getSerializedName() {
            return name().toLowerCase(java.util.Locale.ROOT);
        }
    }
}
