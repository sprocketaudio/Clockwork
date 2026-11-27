package net.sprocketgames.clockwork.core.golem;

import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.block.WeatheringCopper.WeatherState;
import net.sprocketgames.clockwork.core.building.ClaimAccess;
import net.sprocketgames.clockwork.core.menu.DetailsMenu;
import net.minecraft.util.StringUtil;
import net.minecraft.world.inventory.AnvilMenu;
import net.minecraft.world.InteractionHand;
import net.minecraft.server.level.ServerPlayer;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import com.mojang.serialization.Codec;
import net.minecraft.resources.Identifier;
import net.sprocketgames.clockwork.core.CoreContent;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.jspecify.annotations.Nullable;

public final class MiniatureStatueData extends BlockEntity {
    private static final Codec<Map<Identifier, Integer>> DISCOVERY_SKILLS = Codec.unboundedMap(Identifier.CODEC, Codec.intRange(0, Integer.MAX_VALUE));
    @Nullable StatueIdentity identity;
    @Nullable Component name;
    private @Nullable Boolean creativePlacementWaxed;

    public MiniatureStatueData(BlockPos pos, BlockState state) {
        super(CoreContent.MINIATURE_STATUE_DATA.get(), pos, state);
    }

    public @Nullable Component name() {
        return name;
    }

    /** World generation stores the identity locally. Recovery claims it on the server thread. */
    public void seedDiscovery(UUID id, UUID token, Component name, MechanicalTrait trait,
                              Map<Identifier, Integer> experience) {
        identity = new StatueIdentity(id, token, false);
        this.name = name;
        var seed = getPersistentData();
        seed.putString("discovery_trait", trait.name());
        seed.store("discovery_experience", DISCOVERY_SKILLS, experience);
        setChanged();
    }

    GolemRecords.@Nullable Entry resolve(ServerLevel level) {
        if (identity == null) return null;
        var records = GolemRecords.get(level);
        var seed = getPersistentData();
        if (!isDiscoveryStatue()) return records.find(identity.id(), identity.token(), GolemRecords.Form.STATUE);
        return records.discoverStatue(identity.id(), identity.token(), MechanicalTrait.valueOf(seed.getStringOr("discovery_trait", "PRECISE_GEARS")),
                discoveryExperience());
    }

    boolean isDiscoveryStatue() {
        return getPersistentData().contains("discovery_trait");
    }

    public Map<Identifier, Integer> discoveryExperience() {
        var seed = getPersistentData();
        if (seed.contains("discovery_experience")) return seed.read("discovery_experience", DISCOVERY_SKILLS).orElse(Map.of());
        // Discoveries generated before multi-profession rewards store a single skill.
        int xp = seed.getIntOr("discovery_xp", 0);
        var skill = Identifier.tryParse(seed.getStringOr("discovery_skill", "clockwork_colonies:mine"));
        return xp > 0 && skill != null ? Map.of(skill, xp) : Map.of();
    }

    public boolean waxed() {
        return identity != null && identity.waxed();
    }

    public boolean registered(ServerLevel level) {
        if (identity == null) {
            return false;
        }
        var entry = GolemRecords.get(level).find(identity.id(), identity.token(), GolemRecords.Form.STATUE);
        return entry != null && entry.membership() == GolemRecords.Membership.ADMITTED;
    }

    void set(GolemRecords.Entry entry, @Nullable Component name, boolean waxed) {
        set(entry, name, waxed, snapshot().read("weather_state", WeatherState.CODEC).orElse(WeatherState.OXIDIZED));
    }

    void set(GolemRecords.Entry entry, @Nullable Component name, boolean waxed, WeatherState finish) {
        this.identity = new StatueIdentity(entry.id(), entry.token(), waxed);
        this.name = name;
        this.finish = finish;
        if (level instanceof ServerLevel server && entry.settlement().isPresent()) {
            GolemRecords.get(server).observe(entry, GolemRoster.Sighting.of(server, worldPosition, name));
        }
        setChanged();
        if (level != null) {
            var state = getBlockState();
            level.sendBlockUpdated(worldPosition, state, state, Block.UPDATE_CLIENTS);
        }
    }

    void prepareCreativePlacement(ServerLevel level, boolean waxed, WeatherState finish) {
        this.finish = finish;
        creativePlacementWaxed = waxed;
        // NeoForge calls onPlace on acceptance when item placement is capturing snapshots.
        if (!level.captureBlockSnapshots) finishCreativePlacement(level);
    }

    void finishCreativePlacement(ServerLevel level) {
        var waxed = creativePlacementWaxed;
        if (waxed == null) return;
        creativePlacementWaxed = null;
        set(GolemRecords.get(level).createStatue(), null, waxed, finish);
    }

    CompoundTag snapshot() {
        return getPersistentData().getCompound("clockwork_body").map(CompoundTag::copy).orElseGet(CompoundTag::new);
    }

    void setSnapshot(CompoundTag body) {
        if (!body.isEmpty()) getPersistentData().put("clockwork_body", body.copy());
        setChanged();
    }

    private Vec3 offset = Vec3.ZERO;

    public Vec3 offset() { return offset; }

    void freezeAt(Vec3 position) {
        offset = position.subtract(Vec3.atBottomCenterOf(worldPosition));
    }

    private WeatherState finish =
            WeatherState.OXIDIZED;

    public WeatherState finish() { return finish; }

    public Component profileName() {
        return name == null ? CoreContent.MINIATURE_GOLEM.get().getDescription() : name;
    }

    void openProfile(ServerPlayer player, GolemRecords.Entry entry) {
        var trait = entry.startingTrait();
        var lines = List.<Component>of(Component.translatable("clockwork_core.golem.frozen"),
                Component.translatable("clockwork_core.golem.oxidation", Component.translatable("clockwork_core.golem.oxidation." + finish.getSerializedName())),
                Component.translatable("clockwork_core.golem.trait.label", trait.label()));
        DetailsMenu.openStatue(player, this, lines,
                ProfessionSkill.views(entry.experience(), entry.mastered(), null), trait.tooltip(), MiniatureGolem.maintenanceView(entry),
                WorkerActivity.Extension.cargo(player.level(), entry, null).orElse(null), entry.mayManage(player.level(), player) && !player.isSpectator()
                        && ClaimAccess.canEdit(player.level(), player, InteractionHand.MAIN_HAND, worldPosition));
    }

    public boolean rename(ServerPlayer player, String value) {
        if (isRemoved() || level != player.level() || !player.isWithinBlockInteractionRange(worldPosition, 1)) return false;
        var entry = resolve(player.level());
        if (entry == null || !entry.mayManage(player.level(), player) || player.isSpectator()
                || !ClaimAccess.canEdit(player.level(), player, InteractionHand.MAIN_HAND, worldPosition)
                || value.length() > AnvilMenu.MAX_NAME_LENGTH) return false;
        String filtered = StringUtil.filterText(value).strip();
        set(entry, filtered.isEmpty() ? null : Component.literal(filtered), waxed(), finish);
        return true;
    }

    void setWaxed(boolean waxed) {
        if (identity != null) {
            identity = new StatueIdentity(identity.id(), identity.token(), waxed);
            setChanged();
        }
    }

    @Override
    protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        if (identity != null) {
            output.store("golem", UUIDUtil.CODEC, identity.id());
            output.store("token", UUIDUtil.CODEC, identity.token());
            output.putBoolean("waxed", identity.waxed());
        }
        if (!offset.equals(Vec3.ZERO)) output.store("frozen_offset", Vec3.CODEC, offset);
        output.store("finish", WeatherState.CODEC, finish);
        output.storeNullable("name", ComponentSerialization.CODEC, name);
    }

    @Override
    public void removeComponentsFromTag(ValueOutput output) {
        super.removeComponentsFromTag(output);
        // Pick Block provides the finish, pose and wax coating through the item.
        for (String key : List.of("golem", "token", "name", "waxed", "finish", "frozen_offset", "NeoForgeData")) {
            output.discard(key);
        }
    }

    @Override
    protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        offset = input.read("frozen_offset", Vec3.CODEC).orElse(Vec3.ZERO);
        finish = input.read("finish", WeatherState.CODEC).orElse(WeatherState.OXIDIZED);
        var id = input.read("golem", UUIDUtil.CODEC).orElse(null);
        var token = input.read("token", UUIDUtil.CODEC).orElse(null);
        identity = id == null || token == null ? null : new StatueIdentity(id, token, input.getBooleanOr("waxed", false));
        name = input.read("name", ComponentSerialization.CODEC).orElse(null);
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        var tag = new CompoundTag();
        if (!offset.equals(Vec3.ZERO)) tag.store("frozen_offset", Vec3.CODEC, offset);
        tag.store("finish", WeatherState.CODEC, finish);
        if (name != null) {
            tag.store("name", ComponentSerialization.CODEC, name);
        }
        return tag;
    }

    @Override
    public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
