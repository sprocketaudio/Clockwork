package net.sprocketgames.clockwork.colonies;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.AABB;
import net.sprocketgames.clockwork.core.golem.GolemRecords;
import net.sprocketgames.clockwork.core.golem.MiniatureGolem;

final class WorkerRoster {
    private WorkerRoster() {}

    static List<WorkplaceView.Candidate> available(ServerLevel level, ColoniesData data, ColoniesData.Facility facility, BlockPos tile) {
        var range = new AABB(tile).inflate(32, 64, 32);
        return GolemRecords.get(level).admittedWorkers(facility.settlement()).stream().map(level::getEntity)
                .filter(MiniatureGolem.class::isInstance).map(MiniatureGolem.class::cast)
                .filter(worker -> eligible(level, data, facility, tile, worker, range))
                .map(worker -> new WorkplaceView.Candidate(worker.getUUID(), worker.getDisplayName(), worker.blockPosition()))
                .toList();
    }

    static boolean eligible(ServerLevel level, ColoniesData data, ColoniesData.Facility facility, BlockPos tile, MiniatureGolem worker) {
        return eligible(level, data, facility, tile, worker, new AABB(tile).inflate(32, 64, 32));
    }

    private static boolean eligible(ServerLevel level, ColoniesData data, ColoniesData.Facility facility,
                                    BlockPos tile, MiniatureGolem worker, AABB range) {
        return range.contains(worker.position()) && worker.distanceToSqr(tile.getCenter()) <= 64 * 64
                && worker.isAlive() && worker.membership() == GolemRecords.Membership.ADMITTED
                && facility.settlement().equals(worker.settlement(level)) && data.assignment(worker.getUUID()) == null;
    }
}
