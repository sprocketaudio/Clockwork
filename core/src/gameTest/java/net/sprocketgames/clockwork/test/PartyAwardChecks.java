package net.sprocketgames.clockwork.test;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.sprocketgames.clockwork.colonies.ClockworkColonies;

/** Spectators to the qualifying action are online players, one in the party and one outside it. */
final class PartyAwardChecks {
    static final Set<String> SCENARIOS = Set.of("party_credit_catalogue", "party_service_credit", "early_colony_advancements",
            "profession_advancements", "maintenance_advancements", "hidden_spinning_advancement",
            "settlement_advancements", "forge_workshop", "discovery_abandoned_outpost");
    private static final Set<String> PERSONAL = Set.of("small_beginnings", "honey_i_shrunk_the_golem",
            "an_honest_days_work", "overqualified", "its_not_a_phase",
            "against_all_odds", "not_a_single_brain_cell", "a_second_chance");
    private static final Set<String> COLONY = Set.of("the_gangs_all_here", "industrial_revolution", "fully_operational",
            "special_delivery", "express_delivery", "master_of_the_trade", "jack_of_all_trades",
            "master_of_all_trades", "retirement", "running_on_fumes", "the_green_mile", "the_last_cog",
            "industrial_accident", "forged_in_copper", "a_clockwork_empire");
    private static final Set<String> SERVICE = Set.of("a_well_greased_machine", "some_assembly_required", "the_perfect_machine");
    private static final Map<UUID, Witnesses> witnesses = new HashMap<>();
    private static final Set<String> verified = new HashSet<>();

    static void watch(ServerPlayer actor) {
        var level = actor.level();
        int index = witnesses.size();
        var member = ColonyAdvancementGameTests.login(level, "PartyWitness" + index);
        var outsider = ColonyAdvancementGameTests.login(level, "GuestWitness" + index);
        ColonyAcceptanceTests.makeParty(actor, member);
        witnesses.put(actor.getUUID(), new Witnesses(member, outsider));
    }

    static ServerPlayer memberOrSelf(ServerPlayer owner) {
        var peers = witnesses.get(owner.getUUID());
        return peers == null ? owner : peers.member();
    }

    static void verify(ServerPlayer actor, String id) {
        // In the profession scenario a completed work cycle creates the perfect Master.
        // The maintenance scenario uses manual supplies for the two service milestones.
        boolean shared = COLONY.contains(id) || id.equals("the_perfect_machine");
        if (!shared && !PERSONAL.contains(id) && !SERVICE.contains(id)) throw new AssertionError("Unclassified award " + id);
        verifyRecipients(actor, id, shared);
    }

    static void verifyRecipients(ServerPlayer actor, String id, boolean shared) {
        var peers = witnesses.get(actor.getUUID());
        if (!earned(actor, id) || earned(peers.member(), id) != shared || earned(peers.outsider(), id)) {
            throw new AssertionError("Wrong advancement recipients for " + id);
        }
        verified.add(id);
    }

    private static boolean earned(ServerPlayer player, String id) {
        var award = player.level().getServer().getAdvancements().get(ClockworkColonies.id(id));
        return player.getAdvancements().getOrStartProgress(award).isDone();
    }

    static void verifyCatalogue(GameTestHelper test) {
        var expected = new HashSet<>(PERSONAL);
        expected.addAll(COLONY);
        expected.addAll(SERVICE);
        test.succeedWhen(() -> {
            var missing = new HashSet<>(expected);
            missing.removeAll(verified);
            test.assertTrue(missing.isEmpty(), "Awaiting party credit checks for " + missing);
        });
    }

    private record Witnesses(ServerPlayer member, ServerPlayer outsider) {}
}
