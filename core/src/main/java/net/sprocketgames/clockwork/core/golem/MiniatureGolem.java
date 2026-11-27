package net.sprocketgames.clockwork.core.golem;

import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.level.block.CopperGolemStatueBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.item.component.CustomData;
import net.sprocketgames.clockwork.core.CoreContent;
import net.sprocketgames.clockwork.core.ClockworkCore;
import net.sprocketgames.clockwork.core.StatusMessage;
import net.sprocketgames.clockwork.core.building.ClaimAccess;
import net.sprocketgames.clockwork.core.building.SupportedBuilding;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.sprocketgames.clockwork.core.menu.DetailsMenu;
import net.sprocketgames.clockwork.core.townhall.SettlementOwner;
import net.sprocketgames.clockwork.core.townhall.TownHallData;
import net.sprocketgames.clockwork.core.trail.GolemTrails;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.StringUtil;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.control.JumpControl;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.entity.animal.golem.CopperGolem;
import net.minecraft.world.entity.animal.golem.CopperGolemState;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AnvilMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.WeatheringCopper.WeatherState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

public class MiniatureGolem extends CopperGolem {
    public static final double SCALE = 0.25;
    private static final AttributeModifier SCALED_WALK = new AttributeModifier(
            Identifier.fromNamespaceAndPath(ClockworkCore.MOD_ID, "scaled_walk"),
            SCALE - 1.0, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
    private static final Identifier WALK_BONUS = Identifier.fromNamespaceAndPath(ClockworkCore.MOD_ID, "nimble_mechanisms");
    private static final EntityDataAccessor<ItemStack> DISPLAYED_CARGO =
            SynchedEntityData.defineId(MiniatureGolem.class, EntityDataSerializers.ITEM_STACK);
    private static final EntityDataAccessor<Float> WALK_ANIMATION_RATE =
            SynchedEntityData.defineId(MiniatureGolem.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Optional<Component>> WORK_WARNING =
            SynchedEntityData.defineId(MiniatureGolem.class, EntityDataSerializers.OPTIONAL_COMPONENT);
    private @Nullable UUID token;
    private @Nullable UUID warningDestination;
    private long lastWarningTick;
    private int walkBonus;
    private int lastAnimationLubrication = -1;
    private boolean indoorAnimation;
    private boolean lastIndoorAnimation;
    private boolean initialOxidationSynced;
    private boolean usingWorkHands;
    private boolean frozenInPlace;
    private long nextFreezeExitCheck;
    private double sinceFootstep;
    private boolean groundedShortStep;
    private GolemRecords.Membership membership = GolemRecords.Membership.UNREGISTERED;

    public MiniatureGolem(EntityType<? extends MiniatureGolem> type, Level level) {
        super(type, level);
        getAttribute(Attributes.SCALE).setBaseValue(SCALE);
        getAttribute(Attributes.MOVEMENT_SPEED).addOrUpdateTransientModifier(SCALED_WALK);
        refreshDimensions();
        jumpControl = new JumpControl(this) {
            @Override
            public void jump() {
                // Vanilla requests a jump if any part of the current block's shape rises above the feet.
                // A miniature can be standing on clear ground beside a fence in that same block.
                if (getMoveControl().getWantedY() - getY() > maxUpStep() || isInLiquid()
                        || !(level().getBlockState(blockPosition()).getBlock() instanceof SupportedBuilding)) {
                    super.jump();
                }
            }
        };
    }

    @Override
    protected PathNavigation createNavigation(Level level) {
        return new MiniatureGolemNavigation(this, level);
    }

    public boolean canApproachWaypoint(BlockPos pos) {
        return MiniatureGolemNavigation.clearWaypoint(this, pos);
    }

    protected final void suspendNaturalWeathering() { nextWeatheringTick = Long.MAX_VALUE; }

    protected final boolean isWaxCoated() { return nextWeatheringTick == IGNORE_WEATHERING_TICK; }

    protected @Nullable UUID identityToken() { return token; }

    public String statusKey() { return membership.getSerializedName(); }

    protected void setIdentityToken(UUID token) {
        this.token = token;
    }

    void setMembership(GolemRecords.Membership membership) {
        this.membership = membership;
    }

    public GolemRecords.Membership membership() {
        return membership;
    }

    public @Nullable UUID settlement(ServerLevel level) {
        var entry = record(level);
        return entry == null ? null : entry.settlement().orElse(null);
    }

    protected GolemRecords.@Nullable Entry record(ServerLevel level) {
        return token == null ? null : GolemRecords.get(level).find(getUUID(), token, GolemRecords.Form.LIVING);
    }

    public void gainExperience(ServerLevel level, Identifier skill) {
        var entry = record(level);
        if (entry != null) {
            GolemRecords.get(level).gainExperience(entry, skill);
        }
    }

    public void recordCompletedWork(ServerLevel level, boolean delivery) {
        var entry = record(level);
        if (entry != null) {
            GolemMilestones.workCompleted(level, entry, delivery);
        }
    }

    public void recordWorkplaceAssignment(ServerPlayer player, UUID facility) {
        var entry = record(player.level());
        if (entry != null) {
            GolemMilestones.workplaceAssigned(player, entry, facility);
        }
    }

    public void recordService(ServerLevel level, boolean repaired, boolean greased, boolean restarted, @Nullable ServerPlayer player) {
        var entry = record(level);
        if (entry != null) {
            GolemMilestones.serviced(level, entry, repaired, greased, restarted, player);
        }
    }

    public int workYield(ServerLevel level, Identifier skill) {
        int completed = professionExperience(level, skill);
        long cycle = (long) completed + 1;
        int cadence = mechanicalTrait(level).bonus(GolemBonus.EXTRA_YIELD);
        return 1 + (ProfessionSkill.earnsYieldBonus(completed) ? 1 : 0)
                + (cadence > 0 && cycle % cadence == 0 ? 1 : 0);
    }

    public int professionExperience(ServerLevel level, Identifier skill) {
        var entry = record(level);
        return entry == null ? 0 : entry.experience().getOrDefault(skill, 0);
    }

    public int condition(ServerLevel level) {
        var entry = record(level);
        return entry == null ? MaintenanceSettings.maxCondition() : entry.maintenance().condition();
    }

    public void setCondition(ServerLevel level, int condition) {
        setMaintenance(level, condition, lubrication(level));
    }

    public int lubrication(ServerLevel level) {
        var entry = record(level);
        return entry == null ? MaintenanceSettings.maxLubrication() : entry.maintenance().lubrication();
    }

    public void setMaintenance(ServerLevel level, int condition, int lubrication) {
        var entry = record(level);
        if (entry != null) {
            int previousCondition = entry.maintenance().condition();
            int previousLubrication = entry.maintenance().lubrication();
            GolemRecords.get(level).setMaintenance(entry, Math.clamp(condition, 0, MaintenanceSettings.maxCondition()),
                    Math.clamp(lubrication, 0, MaintenanceSettings.maxLubrication()));
            GolemMilestones.maintenanceChanged(level, entry, previousCondition, previousLubrication);
        }
    }

    public void recordActiveWork(ServerLevel level, int ticks) {
        var entry = record(level);
        if (entry != null) {
            int previousCondition = entry.maintenance().condition();
            int previousLubrication = entry.maintenance().lubrication();
            GolemRecords.get(level).recordActiveWork(entry, ticks);
            if (previousCondition > 0 && entry.maintenance().condition() == 0) {
                GolemMilestones.maintenanceChanged(level, entry, previousCondition, previousLubrication);
            }
        }
    }

    public MechanicalTrait mechanicalTrait(ServerLevel level) {
        var entry = record(level);
        return entry == null || entry.startingTrait() == null ? MechanicalTrait.forIdentity(getUUID()) : entry.startingTrait();
    }

    public boolean hasMastery(ServerLevel level, Identifier skill) {
        var entry = record(level);
        return entry != null && entry.mastered().contains(skill);
    }

    public int workBonus(ServerLevel level, Identifier skill, GolemBonus effect) {
        var mastery = ProfessionSkill.mastery(skill);
        int earned = mastery != null && hasMastery(level, skill) ? mastery.bonus().forEffect(effect) : 0;
        return mechanicalTrait(level).bonus(effect) + earned;
    }

    private void updateWalkingSpeed(GolemRecords.Entry entry) {
        var trait = entry.startingTrait();
        int bonus = trait == null ? 0 : trait.bonus(GolemBonus.WALK_SPEED);
        if (walkBonus != bonus) {
            walkBonus = bonus;
            getAttribute(Attributes.MOVEMENT_SPEED).addOrUpdateTransientModifier(
                    new AttributeModifier(WALK_BONUS, bonus / 100.0, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
        }
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(DISPLAYED_CARGO, ItemStack.EMPTY);
        builder.define(WALK_ANIMATION_RATE, 1.0F);
        builder.define(WORK_WARNING, Optional.empty());
    }

    public Optional<Component> workWarning() {
        return entityData.get(WORK_WARNING);
    }

    public void reportBlockedRoute(UUID destination, Component name) {
        reportWorkWarning(destination, Component.translatable("clockwork_core.golem.route_blocked", name));
    }

    public void reportFullStorage(UUID destination, Component name) {
        reportWorkWarning(destination, Component.translatable("clockwork_core.golem.storage_full", name));
    }

    private void reportWorkWarning(UUID destination, Component message) {
        warningDestination = destination;
        lastWarningTick = level().getGameTime();
        entityData.set(WORK_WARNING, Optional.of(message));
    }

    public void resumeRoute(UUID destination) {
        if (destination.equals(warningDestination)) {
            clearWorkWarning();
        }
    }

    public void clearWorkWarning() {
        if (warningDestination != null) {
            warningDestination = null;
            entityData.set(WORK_WARNING, Optional.empty());
        }
    }

    public void showCargo(ItemStack stack) {
        if (!level().isClientSide() && !ItemStack.matches(entityData.get(DISPLAYED_CARGO), stack)) {
            entityData.set(DISPLAYED_CARGO, stack.copy());
        }
    }

    @Override
    public ItemStack getMainHandItem() {
        if (level().isClientSide()) {
            ItemStack displayed = entityData.get(DISPLAYED_CARGO);
            if (!displayed.isEmpty()) {
                return displayed;
            }
        }
        return super.getMainHandItem();
    }

    @Override
    public void tick() {
        if (level() instanceof ServerLevel level && token != null) {
            var records = GolemRecords.get(level);
            if (records.superseded(getUUID(), token)) {
                discard();
                return;
            }
            var pending = records.pendingFreeze(getUUID(), token);
            if (pending != null) {
                freezeForRemoval(level, pending);
                return;
            }
        }
        Vec3 before = position();
        groundedShortStep = false;
        super.tick();
        if (!(level() instanceof ServerLevel server) || !canTravel()
                || !isAlive() || !(onGround() || groundedShortStep) || isInWater() || isPassenger()) {
            sinceFootstep = 0;
            return;
        }
        Vec3 after = position();
        double dx = after.x - before.x;
        double dz = after.z - before.z;
        double distanceSquared = dx * dx + dz * dz;
        if (distanceSquared > 0.25 * 0.25 || Math.abs(after.y - before.y) > 0.08) {
            sinceFootstep = 0;
            return;
        }
        if (distanceSquared <= 0.002 * 0.002) {
            return;
        }
        double distance = Math.sqrt(distanceSquared);
        double travelled = sinceFootstep + distance;
        if (travelled >= GolemTrails.STEP_DISTANCE) {
            for (double next = GolemTrails.STEP_DISTANCE - sinceFootstep; next <= distance; next += GolemTrails.STEP_DISTANCE) {
                leaveFootstep(server, before.lerp(after, next / distance));
            }
        }
        sinceFootstep = travelled % GolemTrails.STEP_DISTANCE;
    }

    protected void leaveFootstep(ServerLevel server, Vec3 feet) {
        var id = settlement(server);
        var town = id == null ? null : TownHallData.get(server).settlement(id);
        if (town != null && town.location().dimension().equals(server.dimension().identifier())) GolemTrails.tread(server, town, feet);
    }

    @Override
    protected void customServerAiStep(ServerLevel level) {
        // Keep vanilla animations active while leaving chest sorting out of the worker lifecycle.
        if (token != null) {
            var entry = GolemRecords.get(level).find(getUUID(), token, GolemRecords.Form.LIVING);
            if (entry != null) {
                if (!initialOxidationSynced) {
                    initialOxidationSynced = true;
                    boolean oxidized = getWeatherState() == WeatherState.OXIDIZED;
                    if (entry.history().fullyOxidized != oxidized) {
                        entry.history().fullyOxidized = oxidized;
                        GolemRecords.get(level).setDirty();
                    }
                }
                membership = entry.membership();
                updateWalkingSpeed(entry);
                int lubrication = entry.maintenance().lubrication();
                if (lastAnimationLubrication != lubrication || lastIndoorAnimation != indoorAnimation) {
                    lastAnimationLubrication = lubrication;
                    lastIndoorAnimation = indoorAnimation;
                    float factor = (float)MaintenanceSettings.speedMultiplier(lubrication);
                    // Navigation applies speed to both the movement attribute input and the forward drive.
                    // A short indoor step uses its requested multiplier only once.
                    entityData.set(WALK_ANIMATION_RATE, indoorAnimation ? factor : factor * factor);
                }
                int smokeInterval = MaintenanceSettings.smokeInterval(entry.maintenance().condition());
                if (smokeInterval > 0 && tickCount % smokeInterval == 0) {
                    level.sendParticles(ParticleTypes.SMOKE, getX(), getY() + getBbHeight(), getZ(),
                            smokeInterval == 1 ? 1 : 2, 0.08, 0.03, 0.08, 0.01);
                }
            }
        }
        usingWorkHands = false;
        if (membership == GolemRecords.Membership.ADMITTED) {
            WorkerActivity.Extension.tick(level, this);
        }
        if (warningDestination != null && level.getGameTime() - lastWarningTick >= 120) {
            clearWorkWarning();
        }
        if (!usingWorkHands && getState() != CopperGolemState.IDLE) {
            setState(CopperGolemState.IDLE);
        }
    }

    public void playWorkHands(boolean depositing) {
        usingWorkHands = true;
        var animation = depositing ? CopperGolemState.DROPPING_ITEM
                : entityData.get(DISPLAYED_CARGO).isEmpty() ? CopperGolemState.GETTING_NO_ITEM : CopperGolemState.DROPPING_NO_ITEM;
        setState(animation);
    }

    /** Take a collision-resolved step inside a miniature, where a vanilla path node spans the whole room. */
    public void stepToward(Vec3 target, double speedMultiplier) {
        stepToward(target, speedMultiplier, false);
    }

    public void stepToward(Vec3 target, double speedMultiplier, boolean stayOnFloor) {
        stepToward(target, getAttributeValue(Attributes.MOVEMENT_SPEED) * 0.42 * speedMultiplier, stayOnFloor, true);
    }

    public void stepAtTravelPace(Vec3 target, double navigationSpeed, boolean stayOnFloor) {
        double speed = getAttributeValue(Attributes.MOVEMENT_SPEED) * navigationSpeed;
        // On ordinary ground, navigation uses speed for both acceleration and forward input.
        // Account for the input damping and the velocity retained between ticks.
        double stride = speed * (speed / SCALE) * 0.98 / (1 - 0.6 * 0.91);
        stepToward(target, stride, stayOnFloor, false);
    }

    private void stepToward(Vec3 target, double stride, boolean stayOnFloor, boolean indoorStep) {
        var difference = new Vec3(target.x - getX(), 0, target.z - getZ());
        double distance = difference.horizontalDistance();
        if (distance < 0.001) {
            return;
        }
        getNavigation().stop();
        indoorAnimation = indoorStep;
        double step = Math.min(distance, stride);
        var motion = difference.scale(step / distance);
        if (stayOnFloor) {
            // Allow the shallow transition from terrain to the miniature floor.
            var swept = getBoundingBox().expandTowards(motion).deflate(1e-6);
            var clearance = swept.setMinY(swept.minY + 0.02);
            if (level().getBlockCollisions(this, clearance).iterator().hasNext()) {
                return;
            }
        }
        faceWork(target);
        setZza(0);
        setDeltaMovement(0, getDeltaMovement().y, 0);
        // Check floor contact during the short step so ground navigation can take over on exit.
        move(MoverType.SELF, motion.add(0, -0.001, 0));
        // Vanilla's later movement pass can clear floor contact after this short step.
        groundedShortStep |= onGround();
    }

    public void faceWork(Vec3 target) {
        float yaw = (float) Math.toDegrees(Math.atan2(target.z - getZ(), target.x - getX())) - 90;
        setYRot(yaw);
        setYHeadRot(yaw);
        setYBodyRot(yaw);
    }

    protected boolean canTravel() {
        return membership == GolemRecords.Membership.ADMITTED;
    }

    @Override
    public void travel(Vec3 movement) {
        if (canTravel() || level().isClientSide()) {
            super.travel(movement);
        } else {
            setDeltaMovement(Vec3.ZERO);
        }
    }

    @Override
    public void setSpeed(float speed) {
        super.setSpeed(speed);
        if (speed > 0) {
            indoorAnimation = false;
        }
        // Mob also uses speed as the forward input. Apply the size multiplier only once.
        setZza(speed / (float) SCALE);
    }

    @Override
    protected void updateWalkAnimation(float distance) {
        // The vanilla empty-handed and carrying animations both use this input.
        // Keep a visible step at miniature speeds, and leave stopped golems still.
        float unscaled = distance / ((float)SCALE * entityData.get(WALK_ANIMATION_RATE));
        super.updateWalkAnimation(distance < 0.001F ? 0 : Math.max(0.065F, unscaled));
    }

    @Override
    public boolean isPushable() {
        return !frozenInPlace && membership == GolemRecords.Membership.ADMITTED;
    }

    public boolean mayRename(ServerPlayer player) {
        var level = player.level();
        if (!isAlive() || player.isSpectator() || level() != level || !player.isWithinEntityInteractionRange(this, 1)) {
            return false;
        }
        var entry = record(level);
        if (entry == null || !ClaimAccess.canEdit(level, player, InteractionHand.MAIN_HAND, blockPosition())) {
            return false;
        }
        return entry.mayManage(level, player);
    }

    public boolean mayService(ServerLevel level, Player player, InteractionHand hand) {
        var entry = record(level);
        if (entry == null) entry = GolemRecords.get(level).pendingFreeze(getUUID(), token);
        return !player.isSpectator() && ClaimAccess.canEdit(level, player, hand, blockPosition())
                && (entry == null ? token == null && membership == GolemRecords.Membership.UNREGISTERED
                        : entry.settlement().isEmpty() || entry.mayManage(level, player));
    }

    public boolean rename(ServerPlayer player, String name) {
        if (name.length() > AnvilMenu.MAX_NAME_LENGTH || !mayRename(player)) {
            return false;
        }
        String filtered = StringUtil.filterText(name).strip();
        setCustomName(filtered.isEmpty() ? null : Component.literal(filtered));
        if (!filtered.isEmpty()) {
            setPersistenceRequired();
        }
        return true;
    }

    @Override
    public InteractionResult interact(Player player, InteractionHand hand, Vec3 location) {
        if (player.getItemInHand(hand).is(Items.NAME_TAG)) {
            if (player instanceof ServerPlayer serverPlayer) {
                StatusMessage.show(serverPlayer, Component.translatable("clockwork_core.golem.rename_in_profile"));
                return InteractionResult.SUCCESS_SERVER.withoutItem();
            }
            return InteractionResult.CONSUME;
        }
        return super.interact(player, hand, location);
    }

    @Override
    public InteractionResult mobInteract(Player player, InteractionHand hand) {
        var stack = player.getItemInHand(hand);
        if (stack.getItem() instanceof CopperTongs tongs) return tongs.takeLiving(player, hand, this);
        if (level() instanceof ServerLevel server && token != null) {
            var pending = GolemRecords.get(server).pendingFreeze(getUUID(), token);
            if (pending != null) return interactWhileFrozen(server, pending, player, hand);
        }
        boolean axe = stack.is(ItemTags.AXES);
        if (axe || stack.is(Items.HONEYCOMB)) {
            return interactWithCoating(player, hand, axe);
        }
        if (hand == InteractionHand.MAIN_HAND && stack.isEmpty()) {
            var offhand = player.getOffhandItem();
            if (offhand.getItem() instanceof CopperTongs || net.sprocketgames.clockwork.core.oxidation.WaterBottleOxidation.isWaterBottle(offhand) || offhand.is(Items.HONEYCOMB) || offhand.is(ItemTags.AXES) || WorkerActivity.Extension.isServiceItem(offhand)) {
                return InteractionResult.PASS;
            }
        }
        if (player instanceof ServerPlayer serverPlayer) {
            var service = WorkerActivity.Extension.service(serverPlayer, this, hand);
            if (service != InteractionResult.PASS) {
                return service;
            }
            var workplace = workplace(serverPlayer.level());
            Component status = switch (membership) {
                case UNREGISTERED -> Component.translatable("clockwork_core.golem.unregistered");
                case WAITING -> Component.translatable("clockwork_core.golem.waiting");
                case ADMITTED -> workplace.map(WorkerActivity.Workplace::role)
                        .orElseGet(() -> Component.translatable("clockwork_core.golem.admitted"));
            };
            var body = new ArrayList<Component>();
            body.add(statusKey().equals(membership.getSerializedName()) ? status
                    : Component.translatable("clockwork_core.golem.status." + statusKey()));
            workplace.ifPresent(job -> body.add(Component.translatable("clockwork_core.golem.workplace", job.name())));
            body.add(Component.translatable("clockwork_core.golem.oxidation", Component.translatable("clockwork_core.golem.oxidation."
                    + getWeatherState().name().toLowerCase(java.util.Locale.ROOT))));
            var trait = mechanicalTrait(serverPlayer.level());
            body.add(Component.translatable("clockwork_core.golem.trait.label", trait.label()));
            var entry = record(serverPlayer.level());
            var experience = entry == null ? Map.<Identifier, Integer>of() : entry.experience();
            var currentSkill = workplace.map(WorkerActivity.Workplace::skill).orElse(null);
            DetailsMenu.openGolem(serverPlayer, this, body, ProfessionSkill.views(experience,
                            entry == null ? java.util.Set.of() : entry.mastered(), currentSkill), trait.tooltip(),
                    viewer -> isAlive() && viewer.level() == level() && viewer.isWithinEntityInteractionRange(this, 1),
                    () -> maintenanceView(serverPlayer.level()));
            return InteractionResult.SUCCESS_SERVER;
        }
        return InteractionResult.CONSUME;
    }

    public WorkerActivity.Diagnostic diagnostic(ServerLevel level) {
        String state;
        if (GolemRecords.get(level).pendingFreeze(getUUID(), token) != null) {
            state = "frozen";
        } else if (membership == GolemRecords.Membership.WAITING) {
            state = "waiting";
        } else if (condition(level) == 0) {
            state = "stopped";
        } else {
            var work = WorkerActivity.Extension.diagnostic(level, this);
            if (work != null) return work;
            state = "idle";
        }
        return new WorkerActivity.Diagnostic(Component.translatable("clockwork_core.command.state." + state), null);
    }

    public Optional<WorkerActivity.Workplace> workplace(ServerLevel level) {
        return WorkerActivity.Extension.workplace(level, this);
    }

    public Optional<WorkerActivity.Cargo> cargo(ServerLevel level) {
        var entry = record(level);
        return entry == null ? Optional.empty() : WorkerActivity.Extension.cargo(level, entry, this);
    }

    private InteractionResult interactWithCoating(Player player, InteractionHand hand, boolean axe) {
        if (!(player instanceof ServerPlayer serverPlayer)) {
            return InteractionResult.CONSUME;
        }
        if (!mayService(serverPlayer.level(), player, hand)) return InteractionResult.FAIL;
        var previous = getWeatherState();
        boolean changed = super.mobInteract(player, hand).consumesAction();
        trackOxidation(previous);
        String feedback;
        if (!axe) {
            feedback = changed ? "waxed" : "already_waxed";
        } else if (!changed) {
            feedback = "nothing_to_scrape";
        } else {
            feedback = getWeatherState() == previous ? "wax_removed" : "patina_scraped";
        }
        StatusMessage.show(serverPlayer, Component.translatable("clockwork_core.golem." + feedback));
        return InteractionResult.SUCCESS_SERVER;
    }

    @Override
    public void setWeatherState(WeatherState state) {
        var previous = getWeatherState();
        super.setWeatherState(state);
        trackOxidation(previous);
    }

    @Override
    public void thunderHit(ServerLevel level, LightningBolt lightning) {
        var previous = getWeatherState();
        super.thunderHit(level, lightning);
        trackOxidation(previous);
    }

    private void trackOxidation(WeatherState previous) {
        boolean oxidized = getWeatherState() == WeatherState.OXIDIZED;
        if (oxidized == (previous == WeatherState.OXIDIZED) || token == null || !(level() instanceof ServerLevel server)) {
            return;
        }
        var entry = record(server);
        if (entry != null && entry.history().fullyOxidized != oxidized) {
            entry.history().fullyOxidized = oxidized;
            GolemRecords.get(server).setDirty();
            if (oxidized) {
                entry.settlement().ifPresent(settlement -> GolemMilestones.rosterChanged(server, settlement));
            }
        }
    }

    private DetailsMenu.MaintenanceState maintenanceView(ServerLevel level) {
        var entry = record(level);
        return maintenanceView(entry);
    }

    static DetailsMenu.MaintenanceState maintenanceView(GolemRecords.@Nullable Entry entry) {
        int condition = entry == null ? MaintenanceSettings.maxCondition() : entry.maintenance().condition();
        int lubrication = entry == null ? MaintenanceSettings.maxLubrication() : entry.maintenance().lubrication();
        int speed = (int) Math.round(MaintenanceSettings.speedMultiplier(lubrication) * 100);
        return new DetailsMenu.MaintenanceState(
                Math.ceilDiv(condition * 100, MaintenanceSettings.maxCondition()),
                Math.ceilDiv(lubrication * 100, MaintenanceSettings.maxLubrication()),
                speed, MaintenanceSettings.needsGears(condition));
    }

    void suspendWork(ServerLevel level) {
        WorkerActivity.Extension.suspend(level, this);
        getNavigation().stop();
        setDeltaMovement(Vec3.ZERO);
        setState(CopperGolemState.IDLE);
    }

    // Two miniatures can share a cell or stand inside a building that must remain intact.
    private InteractionResult interactWhileFrozen(ServerLevel level, GolemRecords.Entry entry, Player player, InteractionHand hand) {
        if (player.isSpectator() || !entry.mayManage(level, player) || !ClaimAccess.canEdit(level, player, hand, blockPosition())) {
            return InteractionResult.FAIL;
        }
        var stack = player.getItemInHand(hand);
        if (stack.is(Items.HONEYCOMB) || stack.is(ItemTags.AXES) && isWaxCoated()) {
            return interactWithCoating(player, hand, stack.is(ItemTags.AXES));
        }
        if (stack.is(ItemTags.AXES)) {
            var hall = MiniatureStatueBlock.revivalSite(level, player, blockPosition());
            if (hall == null || entry.settlement().filter(hall.id()::equals).isEmpty()) {
                if (player instanceof ServerPlayer actor) StatusMessage.show(actor, Component.translatable("clockwork_core.golem.statue_outside"));
                return InteractionResult.SUCCESS_SERVER;
            }
            setMembership(GolemRecords.get(level).revive(entry, hall.id(), hall.workerCapacity()).membership());
            frozenInPlace = false;
            nextFreezeExitCheck = 0;
            nextWeatheringTick = -1L;
            stack.hurtAndBreak(1, player, hand.asEquipmentSlot());
            MiniatureStatueBlock.playRevivalEffects(level, blockPosition());
            return InteractionResult.SUCCESS_SERVER;
        }
        return InteractionResult.PASS;
    }

    @Override
    public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
        var records = GolemRecords.get(level);
        var pending = records.pendingFreeze(getUUID(), token);
        if (pending == null) return super.hurtServer(level, source, amount);
        if (!(source.getDirectEntity() instanceof ServerPlayer player) || player.isSpectator()
                || !pending.mayManage(level, player) || !ClaimAccess.canEdit(level, player, InteractionHand.MAIN_HAND, blockPosition())) return false;
        var body = CopperTongs.snapshot(level, this);
        GolemRoster.recordDeparture(level, pending, GolemRoster.Sighting.of(level, blockPosition(), getCustomName()), false);
        var packed = StatueIdentity.item(records.pickUp(pending), getCustomName(), isWaxCoated());
        CustomData.update(DataComponents.CUSTOM_DATA, packed, tag -> tag.put("body", body));
        WorkerActivity.Extension.unregister(level, getUUID());
        Block.popResource(level, blockPosition(), packed);
        pending.settlement().ifPresent(id -> GolemMilestones.rosterChanged(level, id));
        discard();
        return true;
    }

    void freezeForRemoval(ServerLevel level, GolemRecords.Entry entry) {
        if (!frozenInPlace) {
            suspendWork(level);
            frozenInPlace = true;
        }
        if (isRemoved()) return;
        var tile = blockPosition();
        var frozenPosition = position();
        var state = CoreContent.MINIATURE_STATUE.get().defaultBlockState()
                .setValue(CopperGolemStatueBlock.FACING, getDirection());
        if (!CopperTongs.canSetStatue(level, tile)) {
            long now = level.getGameTime();
            if (now < nextFreezeExitCheck || !(level.getBlockState(tile).getBlock() instanceof SupportedBuilding building)) return;
            nextFreezeExitCheck = now + 20;
            var outside = building.nearestOpenEdge(tile, level.getBlockState(tile), pos ->
                    level.isInWorldBounds(pos) && level.getWorldBorder().isWithinBounds(pos) && level.hasChunkAt(pos)
                            && level.isEmptyBlock(pos) && SupportedBuilding.supported(level, pos)
                            && level.isUnobstructed(state, pos, CollisionContext.empty()));
            if (outside == null) return;
            tile = outside;
            frozenPosition = Vec3.atBottomCenterOf(outside);
        }
        var body = CopperTongs.snapshot(level, this);
        if (level.setBlockAndUpdate(tile, state)
                && level.getBlockEntity(tile) instanceof MiniatureStatueData data) {
            data.freezeAt(frozenPosition);
            data.setSnapshot(body);
            data.set(entry, getCustomName(), isWaxCoated());
            GolemRecords.get(level).place(entry);
            discard();
        }
    }

    public void freezeIntoMiniature(ServerLevel level) {
        var entry = record(level);
        var cover = level.getBlockState(blockPosition());
        if (entry == null || !cover.isAir() && !(cover.canBeReplaced()
                && cover.getFluidState().isEmpty() && !cover.hasBlockEntity())) {
            return;
        }
        var records = GolemRecords.get(level);
        if (!level.setBlockAndUpdate(blockPosition(), CoreContent.MINIATURE_STATUE.get().defaultBlockState()
                .setValue(CopperGolemStatueBlock.FACING, getDirection()))) {
            return;
        }
        if (level.getBlockEntity(blockPosition()) instanceof MiniatureStatueData data) {
            data.set(entry, getCustomName(), false);
            records.freeze(entry);
            entry.settlement().ifPresent(settlement -> GolemMilestones.rosterChanged(level, settlement));
            playSound(SoundEvents.COPPER_GOLEM_BECOME_STATUE);
            discard();
        }
    }

    @Override
    public void remove(RemovalReason reason) {
        if (token != null && level() instanceof ServerLevel server) {
            var records = GolemRecords.get(server);
            var entry = records.find(getUUID(), token, GolemRecords.Form.LIVING);
            if (entry != null && entry.settlement().isPresent()) {
                var sighting = GolemRoster.Sighting.of(server, blockPosition(), getCustomName());
                if (reason == RemovalReason.KILLED) {
                    GolemRoster.recordDeparture(server, entry, sighting, true);
                } else {
                    records.observe(entry, sighting);
                }
            }
            if (entry != null && reason == RemovalReason.KILLED) {
                records.retire(entry);
                WorkerActivity.Extension.retire(server, this);
                entry.settlement().ifPresent(settlement -> GolemMilestones.rosterChanged(server, settlement));
            }
        }
        super.remove(reason);
    }

    @Override
    public void addAdditionalSaveData(ValueOutput output) {
        super.addAdditionalSaveData(output);
        output.storeNullable("clockwork_token", UUIDUtil.CODEC, token);
        if (level() instanceof ServerLevel server) {
            var entry = record(server);
            if (entry != null && entry.settlement().isPresent()) {
                GolemRecords.get(server).observe(entry, GolemRoster.Sighting.of(server, blockPosition(), getCustomName()));
            }
        }
    }

    @Override
    public void readAdditionalSaveData(ValueInput input) {
        token = null;
        initialOxidationSynced = false;
        super.readAdditionalSaveData(input);
        var scale = getAttribute(Attributes.SCALE);
        double savedScale = scale.getBaseValue();
        if (savedScale == 0.5 || savedScale == 1.0 / 3.0 || savedScale == 1.0 / 6.0) {
            scale.setBaseValue(SCALE);
        }
        getAttribute(Attributes.MOVEMENT_SPEED).addOrUpdateTransientModifier(SCALED_WALK);
        refreshDimensions();
        token = input.read("clockwork_token", UUIDUtil.CODEC).orElse(null);
    }

}
