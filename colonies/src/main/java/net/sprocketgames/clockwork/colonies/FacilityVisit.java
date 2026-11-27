package net.sprocketgames.clockwork.colonies;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.AbstractChestBlock;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.AABB;
import net.sprocketgames.clockwork.core.building.CenteredMiniature;
import net.sprocketgames.clockwork.core.golem.MaintenanceSettings;
import net.sprocketgames.clockwork.core.golem.MiniatureGolem;
import org.jspecify.annotations.Nullable;

/** The short walk from the normal navigation endpoint into a captured building. */
final class FacilityVisit {
    static final int HANDLING_TICKS = 24;
    private static final double ARRIVAL_DISTANCE_SQUARED = 0.025 * 0.025;
    private static final int FARM_TEND_TICKS = 28;
    private static final int BLOCKED_AFTER_TICKS = 40;
    private static final double FLOOR_TOLERANCE = 0.08;

    private final ColoniesData.Facility facility;
    private final ColoniesData.Plot plot;
    private final Vec3 approach;
    private final Vec3 station;
    private final @Nullable Vec3 patrolEnd;
    private final @Nullable Vec3 leftExit;
    private final @Nullable Vec3 rightExit;
    private final AABB routeBounds;
    private final AABB aisle;
    private final Vec3 lookAt;
    private final int chestLane;
    private State state = State.APPROACH;
    private long lastStep = Long.MIN_VALUE;
    private long lastProgress;
    private long nextObstructionReport;
    private @Nullable Vec3 walkingTarget;
    private long tendUntil;
    private boolean farEnd;
    private int farmStop;
    private boolean pastDoor;
    private @Nullable Vec3 exitSide;

    private FacilityVisit(ColoniesData.Facility facility, Vec3 sourceStation, @Nullable Vec3 sourcePatrolEnd) {
        this(facility, sourceStation, sourcePatrolEnd, -1);
    }

    private FacilityVisit(ColoniesData.Facility facility, Vec3 sourceStation, @Nullable Vec3 sourcePatrolEnd, int chestLane) {
        this.facility = facility;
        this.chestLane = chestLane;
        plot = facility.plot();
        var kind = facility.kind();
        var layout = kind.layout(plot.compact());
        double outside = (-layout.insetZ() - 0.17) / CenteredMiniature.SCALE;
        approach = world(layout, new Vec3(sourceStation.x, 1, outside));
        station = world(layout, sourceStation);
        patrolEnd = sourcePatrolEnd == null ? null : world(layout, sourcePatrolEnd);
        // A worker may be behind the chest stop when the world loads or another golem pushes it.
        var aisleEnd = chestLane >= 0 ? world(layout, new Vec3(sourceStation.x, 1, layout.sourceDepth() - 0.5))
                : patrolEnd == null ? station : patrolEnd;
        var bounds = new AABB(approach, aisleEnd);
        if (kind == FacilityKind.REPAIR_STATION) {
            leftExit = world(layout, new Vec3((-0.25 - layout.insetX()) / CenteredMiniature.SCALE, 1, outside));
            double right = layout.footprintWidth() + 0.25 - layout.insetX();
            rightExit = world(layout, new Vec3(right / CenteredMiniature.SCALE, 1, outside));
            bounds = bounds.minmax(new AABB(leftExit, rightExit));
        } else {
            leftExit = null;
            rightExit = null;
        }
        routeBounds = bounds.inflate(1, 0.5, 1);
        aisle = new AABB(approach, aisleEnd).inflate(0.14, FLOOR_TOLERANCE, 0.14);
        var workDirection = switch (kind) {
            case WAREHOUSE -> new Vec3(chestLane == 0 ? 1 : -1, 0, 0);
            case FARM -> new Vec3(-1, 0, 0);
            case HUSBANDRY -> new Vec3(-1, 0, 0);
            default -> new Vec3(0, 0, 1);
        };
        lookAt = world(layout, sourceStation.add(workDirection));
    }

    private Vec3 world(CenteredMiniature layout, Vec3 source) {
        return Vec3.atLowerCornerOf(plot.origin()).add(layout.position(source.x, source.y, source.z,
                facility.kind().rotation(plot.facing())));
    }

    static double entranceSourceX(ColoniesData.Facility facility) {
        return switch (facility.kind()) {
            case MINE -> 3;
            case REPAIR_STATION -> 4.65;
            case FARM, FORGE -> 5;
            case LUMBERYARD -> 8.5;
            case QUARRY -> 8;
            case HUSBANDRY, WAREHOUSE -> facility.kind().layout(facility.plot().compact()).sourceWidth() / 2.0;
        };
    }

    private static @Nullable FacilityVisit create(ColoniesData.Facility facility) {
        double x = entranceSourceX(facility);
        return switch (facility.kind()) {
            case MINE -> new FacilityVisit(facility, new Vec3(x, 1, 3.35), null);
            case WAREHOUSE -> warehouseLane(facility, 1);
            case REPAIR_STATION -> new FacilityVisit(facility, new Vec3(x, 1, 2.1), null);
            case FARM -> new FacilityVisit(facility, new Vec3(x, 1, 3.5), new Vec3(x, 1, 9.5));
            case HUSBANDRY -> new FacilityVisit(facility, new Vec3(x, 1, 2.1), new Vec3(x, 1, 10.2));
            // Tend the middle tree in the front row from just inside the open side, clear of low leaves.
            case LUMBERYARD -> new FacilityVisit(facility, new Vec3(x, 1, 0.375), null);
            case QUARRY -> new FacilityVisit(facility, new Vec3(x, 1, 7), null);
            case FORGE -> new FacilityVisit(facility, new Vec3(x, 1, 2), null);
        };
    }

    private static FacilityVisit warehouseLane(ColoniesData.Facility facility, int lane) {
        // The first chest projects into the aisle. Stop at its front edge.
        return new FacilityVisit(facility, new Vec3(lane == 0 ? 3.3 : 10.7, 1, 3.3), null, lane);
    }

    static boolean atEntranceOrVisiting(ServerLevel level, MiniatureGolem worker, ColoniesData.Facility facility) {
        var visit = ColoniesData.get(level).visit(worker);
        return visit != null && visit.matches(facility) && visit.routeBounds.contains(worker.position())
                || ProducerWork.near(worker, ProducerWork.entrance(facility));
    }

    static boolean nearSite(ServerLevel level, MiniatureGolem worker, ColoniesData.Facility facility) {
        var repair = facility.kind() == FacilityKind.REPAIR_STATION ? FacilityMarker.at(level, facility) : null;
        return atEntranceOrVisiting(level, worker, facility)
                || repair != null && repair.waitingForRepair(worker)
                || worker.getNavigation().isDone() && onPlot(level, worker) == facility;
    }

    static boolean exiting(ServerLevel level, MiniatureGolem worker) {
        var visit = ColoniesData.get(level).visit(worker);
        return visit != null && visit.state == State.EXITING;
    }

    static boolean enter(ServerLevel level, MiniatureGolem worker, ColoniesData.Facility facility, double speed) {
        var data = ColoniesData.get(level);
        var visit = data.visit(worker);
        if (visit != null && (!visit.matches(facility) || visit.state == State.EXITING)) {
            leave(level, worker);
            return false;
        }
        if (aboveWarehouseFloor(level, worker, facility)) {
            recoverWarehouseFloor(level, worker, data, facility, visit);
            return false;
        }
        if (visit == null) {
            if (facility.kind() == FacilityKind.REPAIR_STATION) {
                var marker = FacilityMarker.at(level, facility);
                if (marker == null) {
                    return false;
                }
                int position = marker.reserveRepair(level, worker, facility);
                if (position >= 0) {
                    waitOutside(level, worker, facility, speed, -0.26, 0.5 + position * 0.24);
                    return false;
                }
            }
            visit = facility.kind() == FacilityKind.WAREHOUSE ? reserveWarehouse(level, worker, facility) : create(facility);
            if (visit == null) {
                // Both aisles are reserved. Keep the carrier and its cargo outside.
                if (facility.kind() == FacilityKind.WAREHOUSE && onPlot(level, worker) != facility) {
                    waitOutside(level, worker, facility, speed, 0, 0.65);
                }
                return false;
            }
            if (onPlot(level, worker) == facility && visit.aisle.contains(worker.position())) {
                visit.state = State.ENTERING;
            }
            data.setVisit(worker, visit);
        }
        if (visit.serviceLane() >= 0) {
            var marker = FacilityMarker.at(level, facility);
            if (marker == null || !marker.reserveLane(level, worker, visit.serviceLane())) {
                return false;
            }
        }
        if (visit.state == State.APPROACH && visit.walk(level, worker, visit.approach, speed)) {
            visit.state = State.ENTERING;
        }
        if (visit.state == State.ENTERING && visit.walk(level, worker, visit.station, speed)) {
            visit.state = State.AT_WORK;
            visit.tendUntil = level.getGameTime() + FARM_TEND_TICKS;
            visit.farmStop = 0;
            worker.faceWork(visit.lookAt);
        }
        return visit.state == State.AT_WORK;
    }

    private static void waitOutside(ServerLevel level, MiniatureGolem worker, ColoniesData.Facility facility, double speed,
                                    double fromCenter, double setback) {
        var plot = facility.plot();
        var layout = facility.kind().layout(plot.compact());
        var rotation = facility.kind().rotation(plot.facing());
        double front = (-layout.insetZ() - setback) / CenteredMiniature.SCALE;
        double x = layout.sourceWidth() * 0.5 + fromCenter / CenteredMiniature.SCALE;
        var waiting = Vec3.atLowerCornerOf(plot.origin()).add(layout.position(x, 1, front, rotation));
        if (!at(worker, waiting) && level.isPositionEntityTicking(BlockPos.containing(waiting))) {
            worker.stepToward(waiting, speed * MaintenanceSettings.speedMultiplier(worker.lubrication(level)),
                    facility.kind() == FacilityKind.WAREHOUSE);
        }
    }

    private static @Nullable FacilityVisit reserveWarehouse(ServerLevel level, MiniatureGolem worker, ColoniesData.Facility facility) {
        var marker = FacilityMarker.at(level, facility);
        if (marker == null) {
            return null;
        }
        // A reloaded carrier already inside should stay in its own aisle.
        if (onPlot(level, worker) == facility) {
            var recovered = warehouseAisleAt(facility, worker.position());
            if (recovered != null) {
                return marker.reserveLane(level, worker, recovered.chestLane) ? recovered : null;
            }
        }
        if (marker.reserveLane(level, worker, 1)) {
            return warehouseLane(facility, 1);
        }
        return marker.reserveLane(level, worker, 0) ? warehouseLane(facility, 0) : null;
    }

    private static @Nullable FacilityVisit warehouseAisleAt(ColoniesData.Facility facility, Vec3 position) {
        for (int lane = 0; lane < 2; lane++) {
            var visit = warehouseLane(facility, lane);
            if (visit.aisle.contains(position)) {
                return visit;
            }
        }
        return null;
    }

    private static boolean aboveWarehouseFloor(ServerLevel level, MiniatureGolem worker, ColoniesData.Facility facility) {
        return facility.kind() == FacilityKind.WAREHOUSE && !worker.isPassenger()
                && worker.getY() - facility.plot().origin().getY() > FLOOR_TOLERANCE
                && onPlot(level, worker) == facility;
    }

    static void beginTransferExit(ColoniesData data, MiniatureGolem worker, ColoniesData.Facility facility, Vec3 point) {
        var visit = create(facility);
        if (visit == null) return;
        visit.exitSide = ProducerWork.transferApproach(facility, point);
        visit.pastDoor = true;
        visit.state = State.EXITING;
        data.setVisit(worker, visit);
    }

    static boolean recoverAdjacentWarehouseChest(ServerLevel level, MiniatureGolem worker, ColoniesData data) {
        if (!worker.onGround() || worker.isPassenger() || (worker.tickCount + worker.getId()) % 10 != 0) return false;
        var support = worker.getOnPos();
        if (!level.hasChunkAt(support) || !(level.getBlockState(support).getBlock() instanceof AbstractChestBlock<?>)) {
            return false;
        }
        var settlement = worker.settlement(level);
        for (var direction : Direction.Plane.HORIZONTAL) {
            var pos = support.relative(direction);
            var facility = level.hasChunkAt(pos) ? FacilityBlock.find(level, pos, level.getBlockState(pos)) : null;
            if (facility != null && facility.kind() == FacilityKind.WAREHOUSE && facility.settlement().equals(settlement)
                    && worker.getY() > facility.plot().origin().getY() + FLOOR_TOLERANCE
                    && ProducerWork.available(level, facility)) {
                recoverWarehouseFloor(level, worker, data, facility, data.visit(worker));
                return true;
            }
        }
        return false;
    }

    private static void recoverWarehouseFloor(ServerLevel level, MiniatureGolem worker, ColoniesData data,
                                              ColoniesData.Facility facility, @Nullable FacilityVisit visit) {
        // A perched carrier cannot finish a floor-level visit. Free its reservation while it waits for a landing.
        if (visit != null) {
            visit.release(level, worker, data);
        }
        var marker = FacilityMarker.at(level, facility);
        if (marker == null) {
            return;
        }
        var first = warehouseLane(facility, 0);
        var second = warehouseLane(facility, 1);
        if (worker.distanceToSqr(first.station) > worker.distanceToSqr(second.station)) {
            var other = first;
            first = second;
            second = other;
        }
        if (!first.landInAisle(level, worker, data, marker)) {
            second.landInAisle(level, worker, data, marker);
        }
    }

    private boolean landInAisle(ServerLevel level, MiniatureGolem worker, ColoniesData data, FacilityMarker marker) {
        var route = station.subtract(approach);
        double position = Math.clamp(worker.position().subtract(approach).dot(route) / route.lengthSqr(), 0, 1);
        var feet = approach.lerp(station, position);
        var box = worker.getBoundingBox().move(feet.subtract(worker.position())).deflate(1e-6);
        if (!level.isPositionEntityTicking(BlockPos.containing(feet))
                || !level.noCollision(worker, box)
                || !level.getBlockCollisions(worker, box.move(0, -0.025, 0)).iterator().hasNext()
                || !level.getEntitiesOfClass(MiniatureGolem.class, box, other -> other != worker && other.isAlive()).isEmpty()
                || !marker.reserveLane(level, worker, chestLane)) {
            return false;
        }
        worker.getNavigation().stop();
        worker.setDeltaMovement(Vec3.ZERO);
        worker.snapTo(feet);
        state = State.ENTERING;
        data.setVisit(worker, this);
        return true;
    }

    static boolean leave(ServerLevel level, MiniatureGolem worker) {
        var data = ColoniesData.get(level);
        var visit = data.visit(worker);
        var current = visit == null ? onPlot(level, worker) : visit.facility;
        if (current != null && aboveWarehouseFloor(level, worker, current)) {
            recoverWarehouseFloor(level, worker, data, current, visit);
            return false;
        }
        if (visit == null) {
            // A saved golem can load inside a building without its transient route.
            if (current == null) {
                return true;
            }
            visit = current.kind() == FacilityKind.WAREHOUSE ? warehouseAisleAt(current, worker.position()) : create(current);
            if (visit == null || !visit.aisle.contains(worker.position())) {
                return true;
            }
            if (visit.serviceLane() >= 0) {
                var marker = FacilityMarker.at(level, current);
                if (marker == null || !marker.reserveLane(level, worker, visit.serviceLane())) {
                    return false;
                }
            }
            data.setVisit(worker, visit);
        }
        if (!visit.plot.equals(visit.facility.plot()) || !visit.routeBounds.contains(worker.position())) {
            visit.release(level, worker, data);
            return true;
        }
        visit.state = State.EXITING;
        if (!visit.pastDoor) {
            visit.pastDoor = visit.walk(level, worker, visit.approach, 1);
            if (!visit.pastDoor) {
                return false;
            }
            visit.exitSide = visit.chooseExit(level, worker, data.assignment(worker.getUUID()));
        }
        // Clear the front of the station before regular navigation can start again.
        var side = visit.exitSide;
        if (side != null && clearExit(level, worker, side) && !visit.walk(level, worker, side, 1)) {
            return false;
        }
        visit.release(level, worker, data);
        return true;
    }

    private @Nullable Vec3 chooseExit(ServerLevel level, MiniatureGolem worker, ColoniesData.@Nullable Facility workplace) {
        if (facility.kind() == FacilityKind.FORGE) {
            // Hand back to block navigation from the entrance so the first turn clears the Forge walls.
            return Vec3.atBottomCenterOf(ProducerWork.entrance(facility));
        }
        if (leftExit == null || rightExit == null) {
            return null;
        }
        var leftToRight = rightExit.subtract(leftExit);
        var center = leftExit.add(leftToRight.scale(0.5));
        boolean leaveToLeft = workplace != null && workplace.plot() != null
                && Vec3.atBottomCenterOf(ProducerWork.entrance(workplace)).subtract(center).dot(leftToRight.normalize()) < -0.5;
        var preferred = leaveToLeft ? leftExit : rightExit;
        return clearExit(level, worker, preferred) ? preferred : leaveToLeft ? rightExit : leftExit;
    }

    private static boolean clearExit(ServerLevel level, MiniatureGolem worker, Vec3 side) {
        var step = new Vec3(side.x - worker.getX(), 0, side.z - worker.getZ());
        return level.isPositionEntityTicking(BlockPos.containing(side))
                && !level.getBlockCollisions(worker, worker.getBoundingBox().expandTowards(step).deflate(1e-6)).iterator().hasNext();
    }

    void release(ServerLevel level, MiniatureGolem worker, ColoniesData data) {
        var marker = serviceLane() < 0 ? null : FacilityMarker.at(level, facility);
        if (marker != null) {
            marker.releaseLane(worker, serviceLane());
        }
        data.setVisit(worker, null);
    }

    boolean holdsLane(MiniatureGolem worker, java.util.UUID facilityId, int lane) {
        return facility.id().equals(facilityId) && plot.equals(facility.plot())
                && serviceLane() == lane && routeBounds.contains(worker.position());
    }

    private int serviceLane() {
        return facility.kind() == FacilityKind.REPAIR_STATION ? 0 : chestLane;
    }

    static boolean working(ServerLevel level, MiniatureGolem worker, ColoniesData.Facility facility) {
        var visit = ColoniesData.get(level).visit(worker);
        return visit != null && visit.matches(facility) && visit.state == State.AT_WORK
                && (visit.patrolEnd == null ? at(worker, visit.station)
                        : worker.distanceToSqr(visit.station) <= visit.station.distanceToSqr(visit.patrolEnd) + 0.12);
    }

    static boolean resume(ServerLevel level, MiniatureGolem worker, ColoniesData.Facility facility) {
        var visit = ColoniesData.get(level).visit(worker);
        if (visit == null) {
            return onPlot(level, worker) == facility && enter(level, worker, facility, 1);
        }
        if (!visit.matches(facility) || !visit.routeBounds.contains(worker.position()) || visit.state == State.EXITING) {
            return false;
        }
        visit.state = visit.aisle.contains(worker.position()) ? State.ENTERING : State.APPROACH;
        return enter(level, worker, facility, 1);
    }

    static void showWork(ServerLevel level, MiniatureGolem worker, ColoniesData.Facility facility) {
        var visit = ColoniesData.get(level).visit(worker);
        if (visit == null || visit.patrolEnd == null || visit.tend(level, worker)) {
            worker.playWorkHands(false);
        }
        FacilityMarker.showActivity(level, facility, -1);
    }

    static void showHandling(ServerLevel level, MiniatureGolem worker, ColoniesData.Facility facility, boolean depositing) {
        worker.playWorkHands(depositing);
        var visit = ColoniesData.get(level).visit(worker);
        if (facility.kind() != FacilityKind.FORGE) {
            FacilityMarker.showActivity(level, facility, visit != null && visit.matches(facility) ? visit.chestLane : -1);
        }
    }

    private boolean tend(ServerLevel level, MiniatureGolem worker) {
        long now = level.getGameTime();
        if (now < tendUntil) {
            return true;
        }
        if (facility.kind() == FacilityKind.FARM) {
            return tendFarm(level, worker, now);
        }
        var target = farEnd ? station : patrolEnd;
        if (walk(level, worker, target, 0.8)) {
            farEnd = !farEnd;
            tendUntil = now + FARM_TEND_TICKS;
            worker.faceWork(target.add(lookAt.subtract(station)));
            return true;
        }
        return false;
    }

    private boolean tendFarm(ServerLevel level, MiniatureGolem worker, long now) {
        var end = java.util.Objects.requireNonNull(patrolEnd);
        int next = (farmStop + 1) % 6;
        var target = switch (next) {
            case 0 -> station;
            case 3 -> end;
            // Stop beside crops instead of looking into the copper dividers halfway along the beds.
            default -> station.lerp(end, 1.0 / 3.0);
        };
        if (!walk(level, worker, target, 0.8)) {
            return false;
        }
        farmStop = next;
        tendUntil = now + FARM_TEND_TICKS;
        var direction = lookAt.subtract(station);
        worker.faceWork(target.add(next >= 2 && next <= 4 ? direction.reverse() : direction));
        return true;
    }

    private boolean matches(ColoniesData.Facility other) {
        return facility == other && plot.equals(other.plot());
    }

    private static @Nullable ColoniesData.Facility onPlot(ServerLevel level, MiniatureGolem worker) {
        var pos = worker.blockPosition();
        return level.hasChunkAt(pos) ? FacilityBlock.find(level, pos, level.getBlockState(pos)) : null;
    }

    private static boolean at(MiniatureGolem worker, Vec3 point) {
        return Math.abs(point.y - worker.getY()) <= FLOOR_TOLERANCE
                && worker.position().subtract(point).horizontalDistanceSqr() <= ARRIVAL_DISTANCE_SQUARED;
    }

    private boolean walk(ServerLevel level, MiniatureGolem worker, Vec3 target, double speed) {
        if (at(worker, target)) {
            worker.resumeRoute(facility.id());
            return true;
        }
        long now = level.getGameTime();
        if (lastStep == now) {
            return false;
        }
        if (!target.equals(walkingTarget) || now - lastStep > 5) {
            walkingTarget = target;
            lastProgress = now;
        }
        lastStep = now;
        var between = target.subtract(worker.position());
        var next = worker.position().add(between.scale(Math.min(1, 0.15 / Math.max(between.length(), 0.001))));
        if (level.isPositionEntityTicking(BlockPos.containing(next))
                && level.isPositionEntityTicking(BlockPos.containing(target))) {
            if (state == State.AT_WORK) {
                worker.stepToward(target, speed * MaintenanceSettings.speedMultiplier(worker.lubrication(level)), chestLane >= 0);
            } else {
                worker.stepAtTravelPace(target, ProducerWork.travelSpeed(level, worker, speed), chestLane >= 0);
            }
            if (worker.position().subtract(target).horizontalDistanceSqr() < between.horizontalDistanceSqr() - 1e-6) {
                lastProgress = now;
                worker.resumeRoute(facility.id());
                return at(worker, target);
            } else if (now - lastProgress >= BLOCKED_AFTER_TICKS && now >= nextObstructionReport) {
                nextObstructionReport = now + 20;
                worker.reportBlockedRoute(facility.id(), facility.displayName());
            }
        } else {
            lastProgress = now;
        }
        return false;
    }

    boolean moving(long now) {
        return state != State.AT_WORK && lastStep >= now - 5 && lastProgress >= now - 5;
    }

    private enum State { APPROACH, ENTERING, AT_WORK, EXITING }
}
