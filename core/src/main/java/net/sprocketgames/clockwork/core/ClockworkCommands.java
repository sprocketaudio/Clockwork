package net.sprocketgames.clockwork.core;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import java.util.function.ToIntBiFunction;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.sprocketgames.clockwork.core.golem.WorkerActivity;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.sprocketgames.clockwork.core.building.AdminBuildingLevel;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.sprocketgames.clockwork.core.golem.GolemRecords;
import net.sprocketgames.clockwork.core.golem.GolemRoster;
import net.sprocketgames.clockwork.core.townhall.SettlementOwner;
import net.sprocketgames.clockwork.core.townhall.TownHallData;

final class ClockworkCommands {
    private ClockworkCommands() {}

    static void register(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("clockwork")
                .requires(Commands.hasPermission(Commands.LEVEL_ADMINS))
                .then(forPlayer("golems", ClockworkCommands::golems))
                .then(Commands.literal("upgrade").executes(context -> changeBuildingLevel(context.getSource(), true)))
                .then(Commands.literal("downgrade").executes(context -> changeBuildingLevel(context.getSource(), false)))
                .then(forPlayer("colony", ClockworkCommands::colony)
                        .then(forPlayer("info", ClockworkCommands::colony)))
                .then(Commands.literal("golem").then(Commands.literal("inspect")
                        .executes(context -> GolemDiagnostics.inspect(context.getSource(), context.getSource().getPlayerOrException()))))
                .then(Commands.literal("debug")
                        .executes(context -> GolemDiagnostics.toggle(context.getSource(), context.getSource().getPlayerOrException()))
                        .then(Commands.literal("off")
                                .executes(context -> GolemDiagnostics.stop(context.getSource(), context.getSource().getPlayerOrException())))));
    }

    private static LiteralArgumentBuilder<CommandSourceStack> forPlayer(
            String name, ToIntBiFunction<CommandSourceStack, ServerPlayer> command) {
        return Commands.literal(name)
                .executes(context -> command.applyAsInt(context.getSource(), context.getSource().getPlayerOrException()))
                .then(Commands.argument("player", EntityArgument.player())
                        .executes(context -> command.applyAsInt(context.getSource(), EntityArgument.getPlayer(context, "player"))));
    }

    private static int changeBuildingLevel(CommandSourceStack source, boolean upgrade) throws CommandSyntaxException {
        var player = source.getPlayerOrException();
        var hit = player.pick(player.blockInteractionRange(), 1, false);
        if (!(hit instanceof BlockHitResult blockHit) || hit.getType() != HitResult.Type.BLOCK) {
            throw AdminBuildingLevel.failure("look_at_building");
        }
        var pos = blockHit.getBlockPos();
        var state = player.level().getBlockState(pos);
        if (!(state.getBlock() instanceof AdminBuildingLevel building)) {
            throw AdminBuildingLevel.failure("look_at_building");
        }
        int updated = building.changeBuildingLevel(player, pos, state, upgrade);
        source.sendSuccess(() -> tr(upgrade ? "building_upgraded" : "building_downgraded",
                state.getBlock().getName(), updated), false);
        return updated;
    }

    private static int golems(CommandSourceStack source, ServerPlayer player) {
        var level = source.getLevel();
        var settlement = TownHallData.identityForOwner(SettlementOwner.of(player));
        var rows = GolemRoster.snapshot(level, settlement);
        if (rows.isEmpty()) {
            source.sendSuccess(() -> tr("golems_empty", player.getDisplayName()), false);
            return 0;
        }
        source.sendSuccess(() -> tr("golems_title", player.getDisplayName()), false);
        for (var row : rows) {
            source.sendSuccess(() -> tr("golem", row.name(), row.status()), false);
        }
        return rows.size();
    }

    private static int colony(CommandSourceStack source, ServerPlayer player) {
        var level = source.getLevel();
        var settlement = TownHallData.get(level).forOwner(SettlementOwner.of(player));
        if (settlement == null) {
            source.sendFailure(tr("colony_missing", player.getDisplayName()));
            return 0;
        }
        var location = settlement.location();
        var pos = location.origin();
        var records = GolemRecords.get(level);
        source.sendSuccess(() -> tr("colony", player.getDisplayName(), settlement.level(),
                pos.getX(), pos.getY(), pos.getZ(), location.dimension().toString()), false);
        source.sendSuccess(() -> tr("workers", records.admittedCount(settlement.id()), settlement.workerCapacity(),
                records.waitingCount(settlement.id())), false);
        var hallLevel = source.getServer().getLevel(ResourceKey.create(Registries.DIMENSION, location.dimension()));
        boolean hallLoaded = hallLevel != null && hallLevel.hasChunkAt(pos);
        source.sendSuccess(() -> tr("colony_territory", settlement.territory(),
                tr(hallLoaded ? "loaded" : "unloaded")), false);
        var roster = GolemRoster.currentSnapshot(hallLevel == null ? level : hallLevel, settlement.id());
        source.sendSuccess(() -> tr(roster.isEmpty() ? "no_colony_golems" : "colony_golems"), false);
        for (var row : roster) source.sendSuccess(() -> tr("golem", row.name(), row.status()), false);
        if (hallLevel != null) {
            var workplaces = WorkerActivity.Extension.colonyWorkplaces(hallLevel, settlement.id());
            source.sendSuccess(() -> tr(workplaces.isEmpty() ? "no_workplaces" : "workplaces"), false);
            for (var workplace : workplaces) source.sendSuccess(() -> workplace, false);
        }
        return 1;
    }

    private static Component tr(String name, Object... args) {
        return Component.translatable("clockwork_core.command." + name, args);
    }
}
