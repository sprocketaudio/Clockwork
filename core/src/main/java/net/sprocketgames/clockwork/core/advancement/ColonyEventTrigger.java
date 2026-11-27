package net.sprocketgames.clockwork.core.advancement;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.advancements.CriterionTrigger;
import net.minecraft.advancements.criterion.ContextAwarePredicate;
import net.minecraft.advancements.criterion.EntityPredicate;
import net.minecraft.advancements.criterion.SimpleCriterionTrigger;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.sprocketgames.clockwork.core.ClockworkCore;
import net.sprocketgames.clockwork.core.townhall.SettlementOwner;
import net.sprocketgames.clockwork.core.townhall.TownHallData;

public final class ColonyEventTrigger extends SimpleCriterionTrigger<ColonyEventTrigger.Conditions> {
    public static final Identifier FOUNDED = Identifier.fromNamespaceAndPath(ClockworkCore.MOD_ID, "colony_founded");
    public static final Identifier SHRUNK_GOLEM = Identifier.fromNamespaceAndPath(ClockworkCore.MOD_ID, "golem_shrunk");
    public static final Identifier TOWN_HALL_MAXIMIZED = Identifier.fromNamespaceAndPath(ClockworkCore.MOD_ID, "town_hall_maximized");
    private static final DeferredRegister<CriterionTrigger<?>> TYPES =
            DeferredRegister.create(Registries.TRIGGER_TYPE, ClockworkCore.MOD_ID);
    private static final DeferredHolder<CriterionTrigger<?>, ColonyEventTrigger> EVENT =
            TYPES.register("colony_event", ColonyEventTrigger::new);

    public static void register(IEventBus bus) {
        TYPES.register(bus);
    }

    public static void fire(ServerPlayer player, Identifier event) {
        if (!player.isFakePlayer()) {
            EVENT.get().trigger(player, conditions -> conditions.event().isEmpty() || conditions.event().get().equals(event));
        }
    }

    public static void creditColony(ServerLevel level, UUID settlementId, Consumer<ServerPlayer> award) {
        var settlement = TownHallData.get(level).settlement(settlementId);
        if (settlement == null) {
            return;
        }
        var players = level.getServer().getPlayerList();
        var owner = players.getPlayer(settlement.owner());
        if (owner != null && SettlementOwner.of(owner).equals(settlement.owner())) {
            award.accept(owner);
        } else if (ModList.get().isLoaded("ftbteams")) {
            for (var member : players.getPlayers()) {
                if (SettlementOwner.of(member).equals(settlement.owner())) {
                    award.accept(member);
                }
            }
        }
    }

    @Override
    public Codec<Conditions> codec() {
        return Conditions.CODEC;
    }

    public record Conditions(Optional<ContextAwarePredicate> player, Optional<Identifier> event) implements SimpleInstance {
        private static final Codec<Conditions> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                EntityPredicate.ADVANCEMENT_CODEC.optionalFieldOf("player").forGetter(Conditions::player),
                Identifier.CODEC.optionalFieldOf("event").forGetter(Conditions::event)
        ).apply(instance, Conditions::new));
    }
}
