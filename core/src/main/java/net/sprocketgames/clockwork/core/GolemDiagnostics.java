package net.sprocketgames.clockwork.core;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.sprocketgames.clockwork.core.golem.MiniatureGolem;
import net.sprocketgames.clockwork.core.golem.MiniatureStatueData;
import net.sprocketgames.clockwork.core.golem.WorkerActivity;
import org.jspecify.annotations.Nullable;

final class GolemDiagnostics {
    private static final int SAMPLE_INTERVAL = 20;
    private static final int TRACE_SECONDS = 30;
    private static final Map<UUID, Trace> TRACES = new HashMap<>();

    private GolemDiagnostics() {}

    static int inspect(CommandSourceStack source, ServerPlayer player) {
        var sight = look(player);
        if (sight.worker() != null) {
            var worker = sight.worker();
            var level = player.level();
            source.sendSuccess(() -> location("inspect_at", worker.getDisplayName(), worker.blockPosition(), level), false);
            var job = worker.workplace(level);
            source.sendSuccess(() -> tr("assignment", job.map(WorkerActivity.Workplace::name)
                    .orElseGet(() -> tr("unassigned"))), false);
            source.sendSuccess(() -> Sample.read(level, worker).summary(), false);
            return 1;
        }
        if (sight.statue() != null) {
            var statue = sight.statue();
            source.sendSuccess(() -> location("inspect_at", statue.profileName(), statue.getBlockPos(), player.level()), false);
            source.sendSuccess(() -> tr("state.frozen"), false);
            return 1;
        }
        source.sendFailure(tr("look_at_golem"));
        return 0;
    }

    static int toggle(CommandSourceStack source, ServerPlayer player) {
        var id = player.getUUID();
        if (TRACES.containsKey(id)) return stop(source, player);
        var worker = look(player).worker();
        if (worker == null) {
            source.sendFailure(tr("look_at_living_golem"));
            return 0;
        }
        var level = player.level();
        var initial = Sample.read(level, worker);
        long end = level.getServer().overworld().getGameTime() + TRACE_SECONDS * 20L;
        TRACES.put(id, new Trace(level.dimension(), worker.getUUID(), end, initial));
        source.sendSuccess(() -> tr("debug_started", worker.getDisplayName(), TRACE_SECONDS), false);
        source.sendSuccess(initial::summary, false);
        return 1;
    }

    static int stop(CommandSourceStack source, ServerPlayer player) {
        boolean stopped = TRACES.remove(player.getUUID()) != null;
        source.sendSuccess(() -> tr(stopped ? "debug_stopped" : "debug_inactive"), false);
        return stopped ? 1 : 0;
    }

    static void tick(ServerTickEvent.Post event) {
        var server = event.getServer();
        if (TRACES.isEmpty() || server.getTickCount() % SAMPLE_INTERVAL != 0) return;
        long now = server.overworld().getGameTime();
        var entries = TRACES.entrySet().iterator();
        while (entries.hasNext()) {
            var entry = entries.next();
            var player = server.getPlayerList().getPlayer(entry.getKey());
            var trace = entry.getValue();
            if (player == null || !Commands.hasPermission(Commands.LEVEL_ADMINS).test(player.createCommandSourceStack())) {
                entries.remove();
                continue;
            }
            if (now >= trace.end()) {
                player.sendSystemMessage(tr("debug_expired"));
                entries.remove();
                continue;
            }
            var level = server.getLevel(trace.dimension());
            if (level == null || !(level.getEntity(trace.worker()) instanceof MiniatureGolem worker) || !worker.isAlive()) {
                player.sendSystemMessage(tr("debug_unavailable"));
                entries.remove();
                continue;
            }
            var sample = Sample.read(level, worker);
            if (!sample.equals(trace.last())) {
                player.sendSystemMessage(tr("debug_update", worker.getDisplayName(), sample.summary()));
                entry.setValue(new Trace(trace.dimension(), trace.worker(), trace.end(), sample));
            }
        }
    }

    static void clear(ServerStoppedEvent event) {
        TRACES.clear();
    }

    private static Sight look(ServerPlayer player) {
        var level = player.level();
        var eye = player.getEyePosition();
        double reach = player.entityInteractionRange();
        var ray = player.getViewVector(1).scale(reach);
        var blockHit = player.pick(reach, 1, false);
        var entityHit = ProjectileUtil.getEntityHitResult(player, eye, eye.add(ray),
                player.getBoundingBox().expandTowards(ray).inflate(1), Entity::isPickable,
                eye.distanceToSqr(blockHit.getLocation()));
        if (entityHit != null) {
            return new Sight(entityHit.getEntity() instanceof MiniatureGolem worker && worker.isAlive() ? worker : null, null);
        }
        if (blockHit.getType() == HitResult.Type.BLOCK && blockHit instanceof BlockHitResult hit
                && level.getBlockEntity(hit.getBlockPos()) instanceof MiniatureStatueData statue) {
            return new Sight(null, statue);
        }
        return new Sight(null, null);
    }

    private static Component location(String key, Component name, BlockPos pos, ServerLevel level) {
        return tr(key, name, pos.getX(), pos.getY(), pos.getZ(), level.dimension().identifier().toString());
    }

    private static Component tr(String key, Object... args) {
        return Component.translatable("clockwork_core.command." + key, args);
    }

    private record Sight(@Nullable MiniatureGolem worker, @Nullable MiniatureStatueData statue) {}

    private record Trace(ResourceKey<Level> dimension, UUID worker, long end, Sample last) {}

    private record Sample(WorkerActivity.Diagnostic work, @Nullable Component warning, @Nullable BlockPos pathTarget,
                          boolean completePath, int cargo) {
        static Sample read(ServerLevel level, MiniatureGolem worker) {
            var path = worker.getNavigation().getPath();
            boolean navigating = path != null && !path.isDone();
            return new Sample(worker.diagnostic(level), worker.workWarning().orElse(null),
                    navigating ? path.getTarget() : null, navigating && path.canReach(),
                    worker.cargo(level).map(WorkerActivity.Cargo::count).orElse(0));
        }

        Component summary() {
            var result = tr("behaviour", work.state()).copy();
            if (work.destination() != null) result.append(" | ").append(tr("destination", work.destination()));
            if (pathTarget != null) {
                result.append(" | ").append(tr(completePath ? "path_target" : "partial_path",
                        pathTarget.getX(), pathTarget.getY(), pathTarget.getZ()));
            } else {
                result.append(" | ").append(tr("no_path"));
            }
            result.append(" | ").append(tr("cargo", cargo));
            if (work.batchProgress() >= 0) result.append(" | ").append(tr("batch", work.batchProgress()));
            if (warning != null) result.append(" | ").append(tr("warning", warning));
            if (work.lastSkip() != null) result.append("\n").append(work.lastSkip());
            return result;
        }
    }
}
