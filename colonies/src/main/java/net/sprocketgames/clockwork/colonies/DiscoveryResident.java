package net.sprocketgames.clockwork.colonies;

import org.jspecify.annotations.Nullable;
import net.sprocketgames.clockwork.core.golem.WorkerActivity;
import net.sprocketgames.clockwork.core.golem.MechanicalTrait;
import net.sprocketgames.clockwork.core.golem.GolemRecords;
import net.minecraft.world.level.block.WeatheringCopper;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import com.mojang.serialization.Codec;
import java.util.Optional;
import java.util.Map;
import java.util.UUID;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.golem.CopperGolemState;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;
import net.sprocketgames.clockwork.core.building.DiscoverySalvage;
import net.sprocketgames.clockwork.core.golem.MiniatureGolem;

/** A settlement resident follows a local work route until recovered. */
public final class DiscoveryResident extends MiniatureGolem {
    private static final Codec<Map<Identifier, Integer>> SKILLS =
            Codec.unboundedMap(Identifier.CODEC, Codec.intRange(0, Integer.MAX_VALUE));
    private @Nullable MechanicalTrait startingTrait;
    private Map<Identifier, Integer> experience = Map.of();
    private List<BlockPos> route = List.of();
    private BlockPos workplace = BlockPos.ZERO;
    private int waypoint;
    private int direction = 1;
    private int dwell;

    public DiscoveryResident(EntityType<? extends DiscoveryResident> type, Level level) {
        super(type, level);
    }

    void station(BlockPos workplace, List<BlockPos> route, int offset) {
        this.workplace = workplace;
        this.route = List.copyOf(route);
        waypoint = offset % route.size();
        var start = Vec3.atBottomCenterOf(route.get(waypoint));
        snapTo(start.x, start.y, start.z, 0, 0);
        setPersistenceRequired();
    }

    @Override
    protected boolean canTravel() { return true; }

    @Override
    protected void leaveFootstep(ServerLevel level, Vec3 feet) {
        net.sprocketgames.clockwork.core.trail.GolemTrails.treadWithin(level, pos ->
                (pos.getX() >> 4) == (workplace.getX() >> 4) && (pos.getZ() >> 4) == (workplace.getZ() >> 4), feet);
    }

    @Override
    protected void customServerAiStep(ServerLevel level) {
        if (getWeatherState() == WeatheringCopper.WeatherState.OXIDIZED
                && !isWaxCoated()) {
            freezeIntoMiniature(level);
            if (!isAlive()) return;
        }
        if (route.isEmpty() || !level.hasChunkAt(workplace)) return;
        if (!(level.getBlockEntity(workplace) instanceof FacilityMarker marker) || DiscoverySalvage.table(marker) == null) {
            if (identityToken() != null) {
                GolemRecords.get(level).retireIndependent(getUUID(), identityToken());
            }
            discard();
            return;
        }
        var target = route.get(waypoint);
        float snow = net.sprocketgames.clockwork.core.trail.TrailSurface.snowHeight(level.getBlockState(target));
        var feet = Vec3.atBottomCenterOf(target).add(0, Math.max(0, snow - 0.125F), 0);
        if (position().distanceToSqr(feet) > 0.13) {
            setState(CopperGolemState.IDLE);
            // The generated walk already consists of adjacent, checked surface steps.
            // Vanilla navigation can skip its final one-block node at miniature scale.
            if (feet.y() > getY() + 0.4 && onGround()) getJumpControl().jump();
            stepToward(feet, 1);
            return;
        }
        getNavigation().stop();
        boolean atWork = waypoint == route.size() - 1;
        if (atWork) {
            faceWork(Vec3.atCenterOf(workplace));
            playWorkHands(false);
            if (tickCount % 4 == 0) marker.discoveryActivity(level);
        }
        if (atWork || waypoint == 0) {
            if (++dwell < (atWork ? 120 : 35)) return;
            dwell = 0;
            direction = atWork ? -1 : 1;
        }
        waypoint += direction;
    }

    void seedRewards(UUID token, MechanicalTrait trait,
                     Map<Identifier, Integer> skills) {
        setIdentityToken(token);
        startingTrait = trait;
        experience = skills;
        suspendNaturalWeathering();
    }

    @Override
    public String statusKey() { return "independent"; }

    @Override
    protected GolemRecords.@Nullable Entry record(ServerLevel level) {
        if (identityToken() == null) setIdentityToken(getUUID());
        return GolemRecords.get(level).discoverLiving(getUUID(), identityToken(),
                startingTrait == null ? MechanicalTrait.forIdentity(getUUID()) : startingTrait, experience);
    }

    @Override
    public Optional<WorkerActivity.Workplace> workplace(ServerLevel level) {
        if (!level.hasChunkAt(workplace) || !(level.getBlockState(workplace).getBlock() instanceof FacilityBlock block)) return Optional.empty();
        var skill = block.kind() == FacilityKind.WAREHOUSE ? HaulerWork.SKILL : block.kind().skillId();
        if (!ColonyMastery.SKILLS.contains(skill)) return Optional.empty();
        return Optional.of(new WorkerActivity.Workplace(
                block.getName(), skill, Component.translatable(skill.toLanguageKey("role")), workplace));
    }

    @Override
    public void addAdditionalSaveData(ValueOutput output) {
        super.addAdditionalSaveData(output);
        output.putBoolean("resident_finish_saved", true);
        if (startingTrait != null) output.putString("resident_trait", startingTrait.name());
        output.store("resident_skills", SKILLS, experience);
        output.store("workplace", BlockPos.CODEC, workplace);
        output.store("route", BlockPos.CODEC.listOf(2, 196), route);
        output.putInt("waypoint", waypoint);
        output.putInt("direction", direction);
        output.putInt("dwell", dwell);
    }

    @Override
    public void readAdditionalSaveData(ValueInput input) {
        super.readAdditionalSaveData(input);
        if (!input.getBooleanOr("resident_finish_saved", false)) suspendNaturalWeathering();
        startingTrait = input.getString("resident_trait").map(MechanicalTrait::valueOf).orElse(null);
        experience = input.read("resident_skills", SKILLS).orElse(Map.of());
        workplace = input.read("workplace", BlockPos.CODEC).orElse(BlockPos.ZERO);
        route = input.read("route", BlockPos.CODEC.listOf(2, 196)).orElse(List.of());
        waypoint = Math.clamp(input.getIntOr("waypoint", 0), 0, Math.max(0, route.size() - 1));
        direction = input.getIntOr("direction", 1) < 0 ? -1 : 1;
        dwell = input.getIntOr("dwell", 0);
    }
}
