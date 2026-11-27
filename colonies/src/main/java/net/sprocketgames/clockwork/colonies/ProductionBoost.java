package net.sprocketgames.clockwork.colonies;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Items;
import net.sprocketgames.clockwork.core.golem.GolemBonus;
import net.sprocketgames.clockwork.core.golem.MiniatureGolem;

final class ProductionBoost {
    private ProductionBoost() {}

    record Timed(int activeTicks, int speedPercent) {
        private static final Codec<Timed> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Codec.intRange(1, 360000).fieldOf("active_ticks").forGetter(Timed::activeTicks),
                Codec.intRange(1, 400).fieldOf("speed_percent").forGetter(Timed::speedPercent)
        ).apply(instance, Timed::new));
    }

    record Settings(Timed tnt, Timed boneMeal, Timed animalFeed, int blazePowderSpeedPercent) {
        static final Settings DEFAULT = new Settings(new Timed(1200, 100), new Timed(600, 100), new Timed(600, 50), 25);
        static final Codec<Settings> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Timed.CODEC.optionalFieldOf("tnt", DEFAULT.tnt()).forGetter(Settings::tnt),
                Timed.CODEC.optionalFieldOf("bone_meal", DEFAULT.boneMeal()).forGetter(Settings::boneMeal),
                Timed.CODEC.optionalFieldOf("animal_feed", DEFAULT.animalFeed()).forGetter(Settings::animalFeed),
                Codec.intRange(1, 400).fieldOf("speed_percent").codec().optionalFieldOf("blaze_powder", DEFAULT.blazePowderSpeedPercent())
                        .forGetter(Settings::blazePowderSpeedPercent)
        ).apply(instance, Settings::new));

        Timed timed(FacilityKind kind) {
            return switch (kind) {
                case MINE, QUARRY -> tnt;
                case HUSBANDRY -> animalFeed;
                default -> boneMeal;
            };
        }
    }

    static Settings settings(ServerLevel level) {
        return MineCatalog.get(level.getServer()).production;
    }

    static boolean supports(FacilityKind kind) {
        return kind.usesPickaxe() || kind.growsPlants() || kind == FacilityKind.HUSBANDRY;
    }

    static int slot(FacilityKind kind) {
        return switch (kind) {
            case MINE, QUARRY -> 1;
            case HUSBANDRY -> HusbandryWork.FEED;
            default -> kind.boneMealSlot();
        };
    }

    static net.minecraft.world.item.Item item(FacilityKind kind) {
        return switch (kind) {
            case MINE, QUARRY -> Items.TNT;
            case HUSBANDRY -> ColoniesContent.ANIMAL_FEED.get();
            default -> Items.BONE_MEAL;
        };
    }

    static boolean spendTick(ServerLevel level, MiniatureGolem worker, ColoniesData.Facility facility, Timed boost) {
        var kind = facility.kind();
        int remaining = facility.boostRemaining();
        if (remaining == 0) {
            int slot = slot(kind);
            var item = item(kind);
            if (!facility.inventory().getItem(slot).is(item)) return false;
            if (kind != FacilityKind.HUSBANDRY
                    || level.getRandom().nextInt(100) >= worker.workBonus(level, kind.skillId(), GolemBonus.FEED_SAVING)) {
                facility.inventory().removeItem(slot, 1);
            }
            remaining = boost.activeTicks();
        }
        facility.setBoostRemaining(remaining - 1);
        return true;
    }

    record GrowingState(int stage, int reserve) {
        static final MapCodec<GrowingState> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
                Codec.intRange(0, GrowerWork.RIPE).optionalFieldOf("growth", 0).forGetter(GrowingState::stage),
                Codec.intRange(0, Integer.MAX_VALUE).optionalFieldOf("boost_ticks", 0).forGetter(GrowingState::reserve)
        ).apply(instance, GrowingState::new));
    }
}
