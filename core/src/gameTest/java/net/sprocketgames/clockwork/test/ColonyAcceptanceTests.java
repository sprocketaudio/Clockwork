package net.sprocketgames.clockwork.test;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.ftb.mods.ftblibrary.icon.Color4I;
import dev.ftb.mods.ftbteams.api.FTBTeamsAPI;
import dev.ftb.mods.ftbteams.data.PartyTeam;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.NameAndId;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.minecraft.world.phys.Vec3;
import net.sprocketgames.clockwork.colonies.ColoniesContent;
import net.sprocketgames.clockwork.colonies.WarehouseMenu;
import net.sprocketgames.clockwork.core.CoreContent;
import net.sprocketgames.clockwork.core.townhall.SettlementOwner;

import static net.sprocketgames.clockwork.test.ColonyAdvancementGameTests.connectPlayer;
import static net.sprocketgames.clockwork.test.ColonyAdvancementGameTests.progress;
import static net.sprocketgames.clockwork.test.PhaseFiveGameTests.facility;
import static net.sprocketgames.clockwork.test.WorkplaceGameTests.*;

final class ColonyAcceptanceTests {
    private static final Set<UUID> loaded = new HashSet<>();
    private static final Set<UUID> finishedSampling = new HashSet<>();

    static void run(GameTestHelper test, int index) {
        var level = test.getLevel();
        var server = level.getServer();
        var owner = connectPlayer(level, "ColonyOwner" + index);
        owner.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
        var member = index == 0 ? connectPlayer(level, "ColonyMember") : null;
        var outsider = index == 0 ? connectPlayer(level, "ColonyGuest") : null;
        if (member != null) {
            makeParty(owner, member);
            test.assertValueEqual(SettlementOwner.of(member), SettlementOwner.of(owner), "Party shares a colony identity");
            test.assertFalse(SettlementOwner.of(outsider).equals(SettlementOwner.of(owner)), "Visitor is outside the party");
        }
        stand(test, owner, HALL);
        place(test, owner, HALL, new ItemStack(CoreContent.TOWN_HALL_ITEM.get()));
        stand(test, owner, MINE);
        place(test, owner, MINE, new ItemStack(ColoniesContent.MINE_ITEM.get()));
        stand(test, owner, WAREHOUSE);
        place(test, owner, WAREHOUSE, new ItemStack(ColoniesContent.WAREHOUSE_ITEM.get()));
        var mine = facility(test, MINE);
        var warehouse = facility(test, WAREHOUSE);
        stand(test, owner, STATUE);
        var miner = recruit(test, owner, STATUE);
        var hauler = recruit(test, owner, STATUE.east(2));
        stand(test, owner, MINE);
        use(test, owner, MINE, new ItemStack(Items.IRON_PICKAXE));
        action(test, owner, mine, "assign", miner.getUUID());
        focus(test, owner, Items.COAL);
        stand(test, owner, WAREHOUSE);
        use(test, owner, WAREHOUSE, ItemStack.EMPTY);
        var menu = (WarehouseMenu) owner.containerMenu;
        menu.broadcastChanges();
        test.assertTrue(menu.change(owner, menu.view().revision(), 0, Optional.of(hauler.getUUID())), "Staff the Warehouse");
        if (member != null) {
            test.assertTrue(progress(owner, "an_honest_days_work").isDone(), "The assigner earns personal credit");
            test.assertFalse(progress(member, "an_honest_days_work").isDone() || progress(member, "small_beginnings").isDone(),
                    "Founding and assignment are personal");
            stand(test, member, WAREHOUSE);
            use(test, member, WAREHOUSE, ItemStack.EMPTY);
            test.assertTrue(member.containerMenu instanceof WarehouseMenu, "A party member opens shared storage");
            outsider.snapTo(miner.position().add(0, 0, -1));
            member.snapTo(outsider.position());
            test.assertFalse(miner.rename(outsider, "Other worker"), "An outsider cannot rename this worker");
            test.assertTrue(miner.rename(member, "Party miner"), "A party member can manage this worker");
        }
        var hopperPos = test.absolutePos(WAREHOUSE.below());
        level.setBlockAndUpdate(hopperPos, Blocks.HOPPER.defaultBlockState());
        var hopper = (HopperBlockEntity) level.getBlockEntity(hopperPos);
        warehouse.inventory().setItem(0, new ItemStack(Items.FLINT, 3));
        loaded.add(owner.getUUID());
        var sequence = test.startSequence().thenExecuteAfter(60, () -> {
            test.assertValueEqual(loaded.size(), 3, "All three colonies are operating concurrently");
            test.assertValueEqual(hopper.countItem(Items.FLINT), 3, "Vanilla hopper extracts the three stored items");
            test.assertValueEqual(warehouse.inventory().countItem(Items.FLINT), 0, "Items left Warehouse storage");
            test.assertValueEqual(warehouse.experience(), 0L, "External extraction grants no facility XP");
        });
        long[] samples = new long[1000];
        for (int i = 0; i < 10; i++) {
            int offset = i * 100;
            sequence.thenExecuteAfter(100, () -> {
                test.assertValueEqual(loaded.size(), 3, "Three staffed colonies stay loaded during sampling");
                var ring = server.getTickTimesNanos();
                System.arraycopy(ring, 0, samples, offset, 100);
            });
        }
        sequence.thenExecute(() -> finishedSampling.add(owner.getUUID()))
                .thenWaitUntil(() -> test.assertValueEqual(finishedSampling.size(), 3, "All three colonies finished sampling"));
        sequence.thenWaitUntil(() -> {
            test.assertTrue(warehouse.experience() > 0 && hopper.countItem(Items.COAL) > 0,
                    "Produced coal travels through a staffed Warehouse into the hopper");
            test.assertTrue(progress(owner, "special_delivery").isDone(), "The colony earns its hauler delivery");
        }).thenExecute(() -> {
            if (member != null) {
                test.assertTrue(progress(member, "special_delivery").isDone(), "An online party member shares a golem delivery");
                test.assertFalse(progress(outsider, "special_delivery").isDone(), "A visitor receives no colony credit");
                Arrays.sort(samples);
                com.mojang.logging.LogUtils.getLogger().info("Three staffed colonies, six workers, five headless players: {} tick samples, mean {} ms, p95 {} ms, peak {} ms",
                        samples.length, Arrays.stream(samples).average().orElseThrow() / 1e6, samples[949] / 1e6, samples[999] / 1e6);
                server.getPlayerList().remove(member);
                server.getPlayerList().remove(outsider);
            }
            loaded.remove(owner.getUUID());
            if (loaded.isEmpty()) finishedSampling.clear();
            server.getPlayerList().remove(owner);
        }).thenSucceed();
    }

    private static void stand(GameTestHelper test, ServerPlayer player, BlockPos location) {
        player.snapTo(Vec3.atBottomCenterOf(test.absolutePos(location.north())));
    }

    static void makeParty(ServerPlayer owner, ServerPlayer member) {
        try {
            var party = (PartyTeam) FTBTeamsAPI.api().getManager().createPartyTeam(owner, owner.getScoreboardName(), "", Color4I.WHITE);
            party.invite(owner, List.of(new NameAndId(member.getGameProfile())));
            party.join(member);
        } catch (CommandSyntaxException e) {
            throw new IllegalStateException("Could not form the test party", e);
        }
    }
}
