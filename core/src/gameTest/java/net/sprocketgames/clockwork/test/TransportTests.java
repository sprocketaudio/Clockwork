package net.sprocketgames.clockwork.test;

import java.util.ArrayList;
import java.util.Map;
import java.util.UUID;
import net.minecraft.world.level.block.Block;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CopperGolemStatueBlock;
import net.minecraft.world.level.block.WeatheringCopper.WeatherState;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.sprocketgames.clockwork.colonies.ColoniesContent;
import net.sprocketgames.clockwork.colonies.ColoniesData;
import net.sprocketgames.clockwork.colonies.FacilityBlock;
import net.sprocketgames.clockwork.core.townhall.TownHallBlock;
import net.sprocketgames.clockwork.core.townhall.TownHallData;
import net.sprocketgames.clockwork.core.golem.MechanicalTrait;
import net.sprocketgames.clockwork.core.CoreContent;
import net.sprocketgames.clockwork.core.building.DiscoverySalvage;
import net.sprocketgames.clockwork.core.golem.GolemRecords;
import net.sprocketgames.clockwork.core.golem.GolemRoster;
import net.sprocketgames.clockwork.core.menu.DetailsMenu;
import net.sprocketgames.clockwork.core.golem.MiniatureGolem;
import net.sprocketgames.clockwork.core.golem.MiniatureStatueData;
import net.minecraft.core.UUIDUtil;
import net.minecraft.world.level.storage.SavedDataStorage;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.util.datafix.DataFixers;
import static net.sprocketgames.clockwork.test.WorkplaceGameTests.*;

final class TransportTests {
    private static final InteractionHand HAND = InteractionHand.MAIN_HAND;

    private static MenuPlayer owner(GameTestHelper test, int tier) {
        var owner = new MenuPlayer(test.getLevel(), "TransportOwner");
        owner.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
        var item = new ItemStack(CoreContent.TOWN_HALL_ITEM.get());
        CustomData.update(DataComponents.CUSTOM_DATA, item, tag -> tag.putInt("hall_level", tier));
        place(test, owner, HALL, item);
        return owner;
    }

    private static boolean release(GameTestHelper test, ServerPlayer player, ItemStack item, BlockPos relative) {
        var floor = test.absolutePos(relative.below());
        player.setItemInHand(HAND, item);
        var hit = new BlockHitResult(floor.getCenter(), Direction.UP, floor, false);
        return item.useOn(new UseOnContext(player, HAND, hit)).consumesAction();
    }

    static void transport(GameTestHelper test) {
        var level = test.getLevel();
        var owner = owner(test, 1);
        place(test, owner, MINE, new ItemStack(ColoniesContent.MINE_ITEM.get()));
        var golem = recruit(test, owner, STATUE);
        var id = golem.getUUID();
        var mine = FacilityBlock.find(level, test.absolutePos(MINE), test.getBlockState(MINE));
        var data = ColoniesData.get(level);
        var skill = Identifier.parse("clockwork_colonies:mining");
        test.assertTrue(data.assign(mine, id) && data.produce(level, id, new ItemStack(Items.COAL, 3)), "Miner starts with cargo");
        golem.gainExperience(level, skill);
        int xp = golem.professionExperience(level, skill);
        var trait = golem.mechanicalTrait(level);
        golem.setMaintenance(level, 63, 74);
        golem.setCustomName(Component.literal("Brass"));
        var outsider = new MenuPlayer(level, "OtherOwner");
        var tool = new ItemStack(CoreContent.COPPER_TONGS.get());
        outsider.setItemInHand(HAND, tool);
        test.assertFalse(golem.mobInteract(outsider, HAND).consumesAction(), "Stranger cannot lift registered miner");
        owner.setItemInHand(HAND, tool);
        test.assertTrue(golem.mobInteract(owner, HAND).consumesAction() && golem.isRemoved(), "Living worker enters tongs");
        test.assertTrue(Boolean.TRUE.equals(tool.get(DataComponents.ENCHANTMENT_GLINT_OVERRIDE)) && tool.get(DataComponents.LORE).lines().getFirst().getString().contains("Brass"), "Named occupied tool");
        test.assertFalse(GolemRecords.get(level).canStaff(id, mine.settlement()), "Carried worker cannot work");
        var other = recruit(test, owner, STATUE.east(2));
        owner.setItemInHand(HAND, tool);
        test.assertFalse(other.mobInteract(owner, HAND).consumesAction(), "Occupied tool cannot collect again");
        var ops = level.registryAccess().createSerializationContext(NbtOps.INSTANCE);
        var restored = ItemStack.CODEC.parse(ops, ItemStack.CODEC.encodeStart(ops, tool).getOrThrow()).getOrThrow();
        var duplicate = restored.copy();
        var dropped = new ItemEntity(level, owner.getX(), owner.getY(), owner.getZ(), restored);
        level.addFreshEntity(dropped);
        var chest = new net.minecraft.world.SimpleContainer(1);
        chest.setItem(0, dropped.getItem());
        dropped.discard();
        restored = chest.removeItemNoUpdate(0);
        test.assertTrue(!restored.isEmpty() && chest.isEmpty(), "Occupied tongs survive a dropped item and container transfer");
        var pos = STATUE.west();
        test.setBlock(pos, Blocks.STONE);
        test.assertFalse(release(test, owner, restored, pos), "Blocked placement keeps cargo");
        test.setBlock(pos, Blocks.AIR);
        test.assertFalse(release(test, outsider, restored, pos), "Transfer of item does not transfer ownership");
        test.assertTrue(release(test, owner, restored, pos), "Saved tool restores miner");
        test.assertFalse(release(test, owner, duplicate, STATUE.west(2)), "Copied or stale tool cannot duplicate a worker");
        var placed = (MiniatureGolem) level.getEntity(id);
        test.assertTrue(placed != null && placed.blockPosition().equals(test.absolutePos(pos))
                && placed.professionExperience(level, skill) == xp && placed.mechanicalTrait(level) == trait
                && placed.condition(level) == 63 && placed.lubrication(level) == 74
                && data.cargoCount(id) == 3 && data.assignment(id) == mine, "Returned worker retains position, skill, service, cargo and assignment");
        test.succeed();
    }

    static void townHallRoster(GameTestHelper test) {
        var level = test.getLevel();
        var owner = owner(test, 1);
        use(test, owner, HALL, ItemStack.EMPTY);
        test.assertTrue(((DetailsMenu) owner.containerMenu).roster().orElseThrow().isEmpty(),
                "The owner sees an empty roster in a new colony");

        var missing = recruit(test, owner, STATUE);
        var frozen = recruit(test, owner, STATUE.west());
        var dead = recruit(test, owner, STATUE.east(2));
        var carried = recruit(test, owner, STATUE.west(2));
        missing.setCustomName(Component.literal("Brass"));
        frozen.setCustomName(Component.literal("Rivet"));
        dead.setCustomName(Component.literal("Thistle"));
        carried.setCustomName(Component.literal("Cog"));
        var lastSeen = missing.blockPosition();
        missing.remove(Entity.RemovalReason.UNLOADED_TO_CHUNK);
        frozen.freezeIntoMiniature(level);
        dead.remove(Entity.RemovalReason.KILLED);
        var tongs = new ItemStack(CoreContent.COPPER_TONGS.get());
        owner.setItemInHand(HAND, tongs);
        test.assertTrue(carried.mobInteract(owner, HAND).consumesAction(), "Pack the fourth worker into tongs");

        use(test, owner, HALL, ItemStack.EMPTY);
        var rows = ((DetailsMenu) owner.containerMenu).roster().orElseThrow();
        test.assertValueEqual(rows.size(), 4, "The three current identities and one recorded death are listed");
        assertRosterStatus(test, rows, "Brass", "Not currently found", lastSeen);
        assertRosterStatus(test, rows, "Rivet", "Frozen", test.absolutePos(STATUE.west()));
        assertRosterStatus(test, rows, "Cog", "In copper tongs", test.absolutePos(STATUE.west(2)));
        assertRosterStatus(test, rows, "Thistle", "Died", test.absolutePos(STATUE.east(2)));
        var buffer = new net.minecraft.network.RegistryFriendlyByteBuf(io.netty.buffer.Unpooled.buffer(), level.registryAccess());
        try {
            GolemRoster.Row.SNAPSHOT_CODEC.encode(buffer, java.util.Optional.of(rows));
            test.assertValueEqual(GolemRoster.Row.SNAPSHOT_CODEC.decode(buffer).orElseThrow(), rows,
                    "The roster packet preserves names, statuses and positions");
        } finally {
            buffer.release();
        }

        var visitor = new MenuPlayer(level, "RosterVisitor");
        use(test, visitor, HALL, ItemStack.EMPTY);
        test.assertTrue(((DetailsMenu) visitor.containerMenu).roster().isEmpty(), "Nonmembers receive no roster");
        test.succeed();
    }

    private static void assertRosterStatus(GameTestHelper test, java.util.List<GolemRoster.Row> rows, String name,
                                           String status, BlockPos pos) {
        String coordinates = "%d, %d, %d".formatted(pos.getX(), pos.getY(), pos.getZ());
        test.assertTrue(rows.stream().anyMatch(row -> row.name().getString().equals(name)
                        && row.status().getString().contains(status) && row.status().getString().contains(coordinates)),
                "Roster shows " + name + " as " + status + " with coordinates " + coordinates);
    }

    static void returnAroundTownHall(GameTestHelper test) {
        var level = test.getLevel();
        var owner = new MenuPlayer(level, "TownHallDetour");
        owner.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
        var hall = new BlockPos(6, 1, 6);
        var minePos = hall.east(4);
        var releasePos = hall.west(2);
        place(test, owner, hall, new ItemStack(CoreContent.TOWN_HALL_ITEM.get()));
        owner.setYRot(Direction.EAST.toYRot());
        place(test, owner, minePos, new ItemStack(ColoniesContent.MINE_ITEM.get()));
        var mine = FacilityBlock.find(level, test.absolutePos(minePos), test.getBlockState(minePos));
        var worker = recruit(test, owner, minePos.north(2));
        var id = worker.getUUID();
        mine.inventory().setItem(0, new ItemStack(Items.IRON_PICKAXE));
        test.assertTrue(ColoniesData.get(level).assign(mine, id), "Assign the miner on the far side of the Town Hall");

        var tongs = new ItemStack(CoreContent.COPPER_TONGS.get());
        owner.setItemInHand(HAND, tongs);
        test.assertTrue(worker.mobInteract(owner, HAND).consumesAction() && release(test, owner, tongs, releasePos),
                "Release the assigned worker with the Town Hall between it and the Mine");
        var released = (MiniatureGolem) level.getEntity(id);
        test.assertTrue(released != null, "The released worker retains its identity");
        var hallOrigin = test.absolutePos(hall);
        var hallTiles = new java.util.HashSet<BlockPos>();
        for (var tile : TownHallBlock.tiles(hallOrigin, test.getBlockState(hall))) {
            hallTiles.add(tile.immutable());
        }

        test.onEachTick(() -> {
            var path = released.getNavigation().getPath();
            if (path != null) {
                for (int index = 0; index < path.getNodeCount(); index++) {
                    var node = path.getNode(index).asBlockPos();
                    test.assertFalse(node.getY() > hallOrigin.getY() && hallTiles.contains(node.atY(hallOrigin.getY())),
                            "The worker's return route stays off the Town Hall roof");
                }
            }
            test.assertFalse(released.getY() > hallOrigin.getY() + 0.25
                            && hallTiles.contains(released.blockPosition().atY(hallOrigin.getY())),
                    "The worker does not jump over the Town Hall");
        });
        test.succeedWhen(() -> test.assertTrue(mine.experience() > 0, "The released miner detours and resumes production"));
    }

    static void adminDiagnostics(GameTestHelper test) {
        var level = test.getLevel();
        var owner = owner(test, 1);
        place(test, owner, MINE, new ItemStack(ColoniesContent.MINE_ITEM.get()));
        var mine = FacilityBlock.find(level, test.absolutePos(MINE), test.getBlockState(MINE));
        var worker = recruit(test, owner, STATUE);
        worker.setCustomName(Component.literal("Inspector"));
        var records = ColoniesData.get(level);
        test.assertTrue(records.assign(mine, worker.getUUID()), "Assign the worker to the Mine");
        worker.reportBlockedRoute(mine.id(), mine.displayName());

        owner.snapTo(worker.position().add(0, 0, -1.5));
        owner.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, worker.getBoundingBox().getCenter());
        var commands = level.getServer().getCommands();
        var result = new int[] {-1};
        var source = level.getServer().createCommandSourceStack().withEntity(owner).withLevel(level)
                .withPermission(net.minecraft.server.permissions.PermissionSet.ALL_PERMISSIONS)
                .withCallback((success, value) -> result[0] = success ? value : 0);

        commands.performPrefixedCommand(source, "clockwork colony info");
        test.assertValueEqual(result[0], 1, "Colony info can report the current settlement");
        commands.performPrefixedCommand(source, "clockwork golem inspect");
        test.assertValueEqual(result[0], 1, "Inspect resolves a living golem from the crosshair");
        commands.performPrefixedCommand(source, "clockwork debug");
        test.assertValueEqual(result[0], 1, "Debug starts a trace for the targeted golem");
        commands.performPrefixedCommand(source, "clockwork debug off");
        test.assertValueEqual(result[0], 1, "Debug off stops that trace");
        commands.performPrefixedCommand(source, "clockwork debug off");
        test.assertValueEqual(result[0], 0, "No trace remains after stopping");

        var statuePosition = worker.getBoundingBox().getCenter();
        worker.freezeIntoMiniature(level);
        owner.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, statuePosition);
        commands.performPrefixedCommand(source, "clockwork golem inspect");
        test.assertValueEqual(result[0], 1, "Inspect supports frozen statues");
        commands.performPrefixedCommand(source, "clockwork debug");
        test.assertValueEqual(result[0], 0, "Debug requires a living golem");

        var living = recruit(test, owner, STATUE.east(2));
        var observer = ColonyAdvancementGameTests.login(level, "TraceObserver");
        observer.snapTo(living.position().add(0, 0, -1.5));
        observer.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, living.getBoundingBox().getCenter());
        var players = level.getServer().getPlayerList();
        var op = new net.minecraft.server.players.NameAndId(observer.getGameProfile());
        players.op(op, java.util.Optional.of(net.minecraft.server.permissions.LevelBasedPermissionSet.OWNER),
                java.util.Optional.empty());
        var onlineSource = observer.createCommandSourceStack();
        test.assertTrue(commands.getDispatcher().getRoot().getChild("clockwork").canUse(onlineSource),
                "The headless player has explicit admin permissions");
        var remote = level.getServer().createCommandSourceStack().withEntity(observer).withLevel(level)
                .withPermission(onlineSource.permissions()).withCallback((success, value) -> result[0] = success ? value : 0);
        commands.performPrefixedCommand(remote, "clockwork debug");
        test.assertValueEqual(result[0], 1, "An online operator can trace a living golem");
        test.startSequence()
                .thenExecuteAfter(40, () -> {
                    commands.performPrefixedCommand(remote, "clockwork debug off");
                    test.assertValueEqual(result[0], 1, "The trace remains active while the operator and target are available");
                    commands.performPrefixedCommand(remote, "clockwork debug");
                    test.assertValueEqual(result[0], 1, "The operator can start a fresh trace");
                })
                .thenExecuteAfter(625, () -> {
                    test.assertTrue(living.isAlive() && level.getEntity(living.getUUID()) == living,
                            "The traced golem remained loaded");
                    commands.performPrefixedCommand(remote, "clockwork debug off");
                    test.assertValueEqual(result[0], 0, "The trace expired automatically");
                    players.deop(op);
                    players.remove(observer);
                })
                .thenSucceed();
    }

    static void freezeInsideWorkplace(GameTestHelper test) {
        var level = test.getLevel();
        var owner = owner(test, 1);
        var yardPos = new BlockPos(6, 1, 8);
        place(test, owner, yardPos, new ItemStack(ColoniesContent.LUMBERYARD_ITEM.get()));
        var yard = FacilityBlock.find(level, test.absolutePos(yardPos), test.getBlockState(yardPos));
        var logger = recruit(test, owner, yardPos.north(2));
        var walker = recruit(test, owner, STATUE.west());
        logger.setCustomName(Component.literal("Sprocket"));
        logger.setMaintenance(level, 63, 74);
        test.assertTrue(ColoniesData.get(level).assign(yard, logger.getUUID()), "Staff the Lumberyard");
        var plot = yard.plot();
        var layout = yard.kind().layout(plot.compact());
        var rotation = yard.kind().rotation(plot.facing());
        var origin = plot.origin();
        logger.snapTo(net.minecraft.world.phys.Vec3.atLowerCornerOf(origin).add(layout.position(8.5, 1, 0.375, rotation)));
        test.assertTrue(level.getBlockState(logger.blockPosition()).is(ColoniesContent.LUMBERYARD.get()),
                "The logger is standing inside the Lumberyard plot");
        var footprint = BlockPos.betweenClosedStream(origin, origin.offset(
                layout.footprintWidth(rotation) - 1, 0, layout.footprintDepth(rotation) - 1))
                .map(BlockPos::immutable).toList();
        var rim = new java.util.LinkedHashSet<BlockPos>();
        for (var tile : footprint) {
            for (Direction side : Direction.Plane.HORIZONTAL) {
                var next = tile.relative(side);
                if (!footprint.contains(next)) rim.add(next);
            }
        }
        var blocked = rim.stream().min(java.util.Comparator.comparingDouble(pos -> pos.distSqr(logger.blockPosition()))).orElseThrow();
        level.setBlockAndUpdate(blocked, Blocks.STONE.defaultBlockState());

        var commands = level.getServer().getCommands();
        var source = level.getServer().createCommandSourceStack().withEntity(owner).withLevel(level);
        var command = commands.getDispatcher().getRoot().getChild("clockwork");
        test.assertFalse(command.canUse(source.withPermission(net.minecraft.server.permissions.PermissionSet.NO_PERMISSIONS)),
                "Ordinary players cannot query colony diagnostics");
        var result = new int[] {-1};
        var admin = source.withPermission(net.minecraft.server.permissions.PermissionSet.ALL_PERMISSIONS)
                .withCallback((success, value) -> result[0] = success ? value : -1);
        commands.performPrefixedCommand(admin, "clockwork colony");
        test.assertValueEqual(result[0], 1, "An operator can inspect an existing colony");

        var identity = logger.getUUID();
        owner.setItemInHand(HAND, new ItemStack(Items.IRON_PICKAXE));
        test.assertTrue(owner.gameMode.destroyBlock(test.absolutePos(HALL)), "Mine the Town Hall");
        test.assertTrue(logger.isRemoved() && walker.isRemoved(), "Indoor and outdoor workers both become statues immediately");
        test.assertTrue(footprint.stream().allMatch(pos -> level.getBlockState(pos).is(ColoniesContent.LUMBERYARD.get())),
                "Freezing does not replace any part of the workplace");
        test.assertTrue(level.getBlockState(blocked).is(Blocks.STONE), "The nearest blocked tile is preserved");
        var statue = rim.stream().filter(pos -> level.getBlockEntity(pos) instanceof MiniatureStatueData data
                        && data.name() != null && data.name().getString().equals("Sprocket")).findFirst().orElseThrow();
        test.assertTrue(((MiniatureStatueData) level.getBlockEntity(statue)).registered(level),
                "The outdoor statue still reserves the worker's slot");
        commands.performPrefixedCommand(admin, "clockwork golems");
        test.assertValueEqual(result[0], 2, "The operator can locate both statues while the Hall is gone");

        place(test, owner, HALL, new ItemStack(CoreContent.TOWN_HALL_ITEM.get()));
        var axe = new ItemStack(Items.IRON_AXE);
        owner.setItemInHand(HAND, axe);
        var hit = new BlockHitResult(statue.getCenter(), Direction.UP, statue, false);
        test.assertTrue(owner.gameMode.useItemOn(owner, level, axe, HAND, hit).consumesAction(), "Scrape the outdoor statue");
        if (level.getBlockEntity(statue) instanceof MiniatureStatueData) {
            test.assertTrue(owner.gameMode.useItemOn(owner, level, axe, HAND, hit).consumesAction(), "Revive the outdoor statue");
        }
        test.assertTrue(level.getEntity(identity) instanceof MiniatureGolem revived
                        && revived.condition(level) == 63 && revived.lubrication(level) == 74,
                "The outdoor statue revives with its original identity and maintenance");
        test.succeed();
    }

    static void freeze(GameTestHelper test) {
        var level = test.getLevel();
        var owner = owner(test, 2);
        var worker = recruit(test, owner, STATUE);
        var hall = TownHallData.get(level).at(level, test.absolutePos(HALL));
        var records = GolemRecords.get(level);
        var otherWorkers = new ArrayList<GolemRecords.Entry>();
        for (int index = 1; index < hall.workerCapacity(); index++) {
            var entry = records.discoverLiving(UUID.randomUUID(), UUID.randomUUID(), MechanicalTrait.PRECISE_GEARS, Map.of());
            otherWorkers.add(records.revive(entry, hall.id(), hall.workerCapacity()));
        }
        var independent = CoreContent.MINIATURE_GOLEM.get().create(level, EntitySpawnReason.TRIGGERED);
        independent.snapTo(test.absolutePos(STATUE.east(3)).getBottomCenter());
        level.addFreshEntity(independent);
        worker.snapTo(worker.position().add(0.25, 0, 0));
        worker.setWeatherState(WeatherState.EXPOSED);
        worker.nextWeatheringTick = -2;
        var id = worker.getUUID();
        var marker = GolemRoster.locate(level, hall.id(), id).orElseThrow();
        test.assertValueEqual(marker.entityId(), worker.getId(), "The Locate button targets the loaded golem");
        test.assertTrue(GolemRoster.locate(level, UUID.randomUUID(), id).isEmpty(), "Other colonies cannot locate this golem");
        level.setBlock(test.absolutePos(HALL), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
        test.assertTrue(worker.isRemoved() && independent.isAlive(), "Hall removal freezes only its own workforce");
        var statue = (MiniatureStatueData) level.getBlockEntity(test.absolutePos(STATUE));
        test.assertTrue(statue != null && statue.waxed() && statue.finish() == WeatherState.EXPOSED, "Freeze preserves wax and finish");
        var collision = test.getBlockState(STATUE).getCollisionShape(level, test.absolutePos(STATUE)).bounds();
        test.assertTrue(Math.abs(collision.getCenter().x - 0.75) < 0.001 && Math.abs(statue.offset().x - 0.25) < 0.001,
                "Frozen statue and its hitbox keep the worker's sub-block location");
        var state = test.getBlockState(STATUE).cycle(CopperGolemStatueBlock.POSE);
        level.setBlockAndUpdate(test.absolutePos(STATUE), state);
        var tool = new ItemStack(CoreContent.COPPER_TONGS.get());
        use(test, owner, STATUE, tool);
        var moved = STATUE.west();
        test.assertTrue(release(test, owner, tool, moved), "Frozen golem can be carried after Hall removal");
        test.assertValueEqual(test.getBlockState(moved).getValue(CopperGolemStatueBlock.POSE), state.getValue(CopperGolemStatueBlock.POSE), "Statue retains pose");
        place(test, owner, HALL.east(2), new ItemStack(CoreContent.TOWN_HALL_ITEM.get()));
        test.assertTrue(level.getEntity(id) == null, "Moving Hall does not revive golems automatically");
        var replacement = TownHallData.get(level).at(level, test.absolutePos(HALL.east(2)));
        test.assertValueEqual(records.admittedCount(hall.id()), replacement.workerCapacity(),
                "Rebuilding at Level 1 respects the lower capacity");
        test.assertValueEqual(records.waitingCount(hall.id()), hall.workerCapacity() - replacement.workerCapacity(),
                "Overflow waits for a vacancy");
        var frozen = GolemRoster.locate(level, hall.id(), id).orElseThrow();
        test.assertValueEqual(frozen.position(), test.absolutePos(moved), "Locate uses the moved statue position");
        test.assertValueEqual(frozen.entityId(), -1, "The frozen golem has a block marker");
        var last = otherWorkers.getLast();
        test.assertTrue(GolemRoster.locate(level, hall.id(), last.id()).isEmpty(), "Waiting golems cannot be located using the roster");
        var waiting = records.find(last.id(), last.token(), GolemRecords.Form.FREEZING);
        test.assertTrue(waiting != null && waiting.membership() == GolemRecords.Membership.WAITING,
                "The waiting worker keeps its identity and frozen state");
        use(test, owner, moved, new ItemStack(Items.IRON_AXE));
        use(test, owner, moved, new ItemStack(Items.IRON_AXE));
        var revived = (MiniatureGolem) level.getEntity(id);
        test.assertTrue(revived != null && revived.getWeatherState() == WeatherState.EXPOSED, "Original worker revives with original finish");
        test.succeed();
    }

    static void unloaded(GameTestHelper test) {
        var level = test.getLevel();
        var owner = owner(test, 1);
        var worker = recruit(test, owner, STATUE);
        var out = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, level.registryAccess());
        worker.saveWithoutId(out);
        worker.remove(Entity.RemovalReason.UNLOADED_TO_CHUNK);
        var carried = recruit(test, owner, STATUE.west());
        var tool = new ItemStack(CoreContent.COPPER_TONGS.get());
        owner.setItemInHand(HAND, tool);
        carried.mobInteract(owner, HAND);
        level.removeBlock(test.absolutePos(HALL), false);
        place(test, owner, HALL, new ItemStack(CoreContent.TOWN_HALL_ITEM.get()));
        var server = level.getServer();
        server.getDataStorage().saveAndJoin();
        try (var disk = new SavedDataStorage(server.getWorldPath(LevelResource.ROOT).resolve("data"), DataFixers.getDataFixer(), level.registryAccess())) {
            var records = GolemRecords.get(disk);
            var saved = out.buildResult();
            var token = saved.read("clockwork_token", UUIDUtil.CODEC).orElseThrow();
            var toolToken = tool.get(DataComponents.CUSTOM_DATA).copyTag().read("token", UUIDUtil.CODEC).orElseThrow();
            test.assertTrue(records.find(worker.getUUID(), token, GolemRecords.Form.FREEZING) != null
                    && records.find(carried.getUUID(), toolToken, GolemRecords.Form.CARRIED_FROZEN) != null,
                    "Both invalidations survive re-opening the saved world data");
        }
        var restored = CoreContent.MINIATURE_GOLEM.get().create(level, EntitySpawnReason.LOAD);
        restored.load(TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), out.buildResult()));
        level.addFreshEntity(restored);
        restored.tick();
        test.assertTrue(restored.isRemoved() && test.getBlockState(STATUE).is(CoreContent.MINIATURE_STATUE.get()), "Pending freeze runs before work on reload");
        test.assertTrue(release(test, owner, tool, STATUE.west()) && test.getBlockState(STATUE.west()).is(CoreContent.MINIATURE_STATUE.get()), "Carried worker is also invalidated across relocation");
        test.succeed();
    }

    static void occupied(GameTestHelper test) {
        var level = test.getLevel();
        var owner = owner(test, 1);
        var first = recruit(test, owner, STATUE);
        var second = recruit(test, owner, STATUE.east(2));
        second.snapTo(first.position().add(0.25, 0, 0));
        level.removeBlock(test.absolutePos(HALL), false);
        var waiting = first.isRemoved() ? second : first;
        test.assertFalse(waiting.isRemoved() || waiting.isPushable(), "Second statue stays fixed in the same cell");
        place(test, owner, HALL, new ItemStack(CoreContent.TOWN_HALL_ITEM.get()));
        var tongs = new ItemStack(CoreContent.COPPER_TONGS.get());
        owner.setItemInHand(HAND, tongs);
        test.assertTrue(waiting.mobInteract(owner, HAND).consumesAction() && release(test, owner, tongs, STATUE.east(2)), "Tongs recover the overlapping statue");
        test.assertTrue(test.getBlockState(STATUE.east(2)).is(CoreContent.MINIATURE_STATUE.get())
                && test.getBlockState(STATUE).is(CoreContent.MINIATURE_STATUE.get()), "Both identities remain separate frozen statues");
        test.succeed();
    }

    static void salvage(GameTestHelper test) {
        var level = test.getLevel();
        var pos = test.absolutePos(WAREHOUSE);
        var state = ColoniesContent.WAREHOUSE.get().defaultBlockState();
        level.setBlockAndUpdate(pos, state);
        DiscoverySalvage.mark(level.getBlockEntity(pos), Identifier.parse("clockwork_colonies:salvage/warehouse"));
        level.removeBlock(pos.below(), false);
        var drops = level.getEntitiesOfClass(ItemEntity.class, new AABB(pos).inflate(2));
        test.assertTrue(level.getBlockState(pos).isAir() && !drops.isEmpty()
                && drops.stream().noneMatch(e -> e.getItem().is(ColoniesContent.WAREHOUSE_ITEM.get())), "Undermining a discovered Warehouse gives only salvage");
        test.succeed();
    }

    static void support(GameTestHelper test) {
        var level = test.getLevel();
        var owner = owner(test, 3);
        var worker = recruit(test, owner, STATUE);
        place(test, owner, WAREHOUSE, new ItemStack(ColoniesContent.WAREHOUSE_ITEM.get()));
        var tile = test.absolutePos(WAREHOUSE);
        var warehouse = FacilityBlock.find(level, tile, level.getBlockState(tile));
        warehouse.inventory().setItem(0, new ItemStack(Items.EMERALD, 7));
        var corner = BlockPos.betweenClosedStream(tile.offset(-2,0,-2), tile.offset(2,0,2))
                .filter(p -> !p.equals(tile) && level.getBlockState(p).is(ColoniesContent.WAREHOUSE.get())).map(BlockPos::immutable).findFirst().orElseThrow();
        level.setBlockAndUpdate(corner.below(), Blocks.STONE.defaultBlockState());
        test.assertTrue(warehouse.plot() != null, "Solid replacement supports building");
        level.setBlockAndUpdate(corner.below(), Blocks.HOPPER.defaultBlockState());
        test.assertTrue(warehouse.plot() != null, "A hopper can replace a Warehouse support");
        level.removeBlock(corner.below(), false);
        level.removeBlock(tile.below(), false);
        test.assertTrue(warehouse.plot() == null && warehouse.inventory().getItem(0).getCount() == 7 && !level.getBlockState(tile).is(ColoniesContent.WAREHOUSE.get()), "Losing one tile detaches entire warehouse with stock");
        test.assertValueEqual(level.getEntitiesOfClass(ItemEntity.class, new AABB(tile).inflate(4), e -> e.getItem().is(ColoniesContent.WAREHOUSE_ITEM.get())).size(), 1, "One building drop only");
        var anchor = test.absolutePos(HALL);
        var tiles = BlockPos.betweenClosedStream(anchor.offset(-3,0,-3), anchor.offset(3,0,3)).filter(p -> level.getBlockState(p).is(CoreContent.TOWN_HALL.get())).map(BlockPos::immutable).toList();
        test.assertValueEqual(tiles.size(), 6, "Tower has six supports");
        level.removeBlock(tiles.getLast().below(), false);
        test.assertTrue(worker.isRemoved() && tiles.stream().allMatch(p -> level.getBlockState(p).isAir()), "Support failure freezes workforce and removes six tiles");
        var drops = level.getEntitiesOfClass(ItemEntity.class, new AABB(anchor).inflate(5), e -> e.getItem().is(CoreContent.TOWN_HALL_ITEM.get()));
        test.assertTrue(drops.size() == 1 && drops.getFirst().getItem().get(DataComponents.CUSTOM_DATA).copyTag().getIntOr("hall_level", 1) == 3, "One packed Level 3 Hall");
        test.succeed();
    }
}
