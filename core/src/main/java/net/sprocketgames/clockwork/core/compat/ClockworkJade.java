package net.sprocketgames.clockwork.core.compat;

import net.sprocketgames.clockwork.core.ClockworkCore;
import net.sprocketgames.clockwork.core.golem.MiniatureGolem;
import net.sprocketgames.clockwork.core.golem.GolemRecords;
import net.sprocketgames.clockwork.core.golem.MiniatureStatueBlock;
import net.sprocketgames.clockwork.core.golem.MiniatureStatueData;
import net.sprocketgames.clockwork.core.animal.MiniatureAnimalBlock;
import net.sprocketgames.clockwork.core.animal.MiniatureAnimalMarker;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.CopperGolemStatueBlock;
import snownee.jade.api.BlockAccessor;
import snownee.jade.api.EntityAccessor;
import snownee.jade.api.IBlockComponentProvider;
import snownee.jade.api.IEntityComponentProvider;
import snownee.jade.api.IServerDataProvider;
import snownee.jade.api.ITooltip;
import snownee.jade.api.IWailaClientRegistration;
import snownee.jade.api.IWailaCommonRegistration;
import snownee.jade.api.IWailaPlugin;
import snownee.jade.api.WailaPlugin;
import snownee.jade.api.JadeIds;
import snownee.jade.api.config.IPluginConfig;

@WailaPlugin
public final class ClockworkJade implements IWailaPlugin {
    private static final Identifier ID = Identifier.fromNamespaceAndPath(ClockworkCore.MOD_ID, "golem_status");
    private static final Identifier STATUE = Identifier.fromNamespaceAndPath(ClockworkCore.MOD_ID, "statue_status");

    @Override
    public void register(IWailaCommonRegistration registration) {
        registration.registerEntityDataProvider(GolemStatusData.INSTANCE, MiniatureGolem.class);
        registration.registerBlockDataProvider(StatueStatusData.INSTANCE, MiniatureStatueBlock.class);
    }

    @Override
    public void registerClient(IWailaClientRegistration registration) {
        registration.registerEntityComponent(GolemStatus.INSTANCE, MiniatureGolem.class);
        registration.registerBlockComponent(StatueStatus.INSTANCE, MiniatureStatueBlock.class);
        registration.registerBlockComponent(StatueStatus.INSTANCE, MiniatureAnimalBlock.class);
    }

    private enum StatueStatusData implements IServerDataProvider<BlockAccessor> {
        INSTANCE;

        @Override
        public void appendServerData(CompoundTag data, BlockAccessor accessor) {
            if (!(accessor.getLevel() instanceof ServerLevel level) || !(accessor.getBlockEntity() instanceof MiniatureStatueData statue)) {
                return;
            }
            boolean admitted = statue.registered(level);
            var colony = MiniatureStatueBlock.revivalSite(level, accessor.getPlayer(), accessor.getPosition());
            var eligibility = colony == null ? "statue_needs_colony" : statue.waxed() ? "statue_waxed"
                    : !admitted && GolemRecords.get(level).admittedCount(colony.id()) >= colony.workerCapacity()
                        ? "statue_capacity" : "statue_revivable";
            data.putBoolean("clockwork_registered", admitted);
            data.putString("clockwork_revival", eligibility);
        }

        @Override
        public Identifier getUid() {
            return STATUE;
        }
    }

    private enum StatueStatus implements IBlockComponentProvider {
        INSTANCE;

        @Override
        public void appendTooltip(ITooltip tooltip, BlockAccessor accessor, IPluginConfig config) {
            if (accessor.getBlockEntity() instanceof MiniatureAnimalMarker marker && marker.animal() != null) {
                var animal = marker.animal();
                tooltip.replace(JadeIds.CORE_OBJECT_NAME, animal.name().orElseGet(() ->
                        Component.translatable("clockwork_core.animal.miniature", animal.speciesName())));
                if (animal.name().isPresent()) {
                    tooltip.add(animal.speciesName());
                }
                tooltip.add(Component.translatable("clockwork_core.animal.statue"));
                animal.variantName().ifPresent(tooltip::add);
            } else if (accessor.getBlockEntity() instanceof MiniatureStatueData statue) {
                if (statue.name() != null) {
                    tooltip.replace(JadeIds.CORE_OBJECT_NAME, statue.name());
                }
                tooltip.add(Component.translatable("clockwork_core.golem.frozen"));
                tooltip.add(Component.translatable("clockwork_core.golem.statue_pose."
                        + accessor.getBlockState().getValue(CopperGolemStatueBlock.POSE).getSerializedName()));
                var data = accessor.getServerData();
                if (data.getBooleanOr("clockwork_registered", false)) {
                    tooltip.add(Component.translatable("clockwork_core.golem.statue_retains_slot"));
                }
                data.getString("clockwork_revival").ifPresent(value -> {
                    var message = Component.translatable("clockwork_core.golem." + value);
                    tooltip.add(value.equals("statue_revivable") ? message : message.withStyle(ChatFormatting.GOLD));
                });
            }
        }

        @Override
        public Identifier getUid() {
            return STATUE;
        }
    }

    private enum GolemStatusData implements IServerDataProvider<EntityAccessor> {
        INSTANCE;

        @Override
        public void appendServerData(CompoundTag data, EntityAccessor accessor) {
            if (accessor.getEntity() instanceof MiniatureGolem golem) {
                data.putString("clockwork_status", golem.statusKey());
                if (accessor.getLevel() instanceof ServerLevel level) {
                    golem.workplace(level).ifPresent(job -> {
                        data.store("clockwork_role", ComponentSerialization.CODEC, job.role());
                        data.putInt("clockwork_skill_level", net.sprocketgames.clockwork.core.golem.ProfessionSkill.level(
                                golem.professionExperience(level, job.skill())));
                        data.store("clockwork_workplace", ComponentSerialization.CODEC, job.name());
                        if (job.location() != null) {
                            data.store("clockwork_location", BlockPos.CODEC, job.location());
                        }
                    });
                }
            }
        }

        @Override
        public Identifier getUid() {
            return ID;
        }
    }

    private enum GolemStatus implements IEntityComponentProvider {
        INSTANCE;

        @Override
        public void appendTooltip(ITooltip tooltip, EntityAccessor accessor, IPluginConfig config) {
            var data = accessor.getServerData();
            var role = data.read("clockwork_role", ComponentSerialization.CODEC);
            data.getString("clockwork_status").filter(status -> !status.equals("admitted") || role.isEmpty()).ifPresent(status -> {
                var message = Component.translatable("clockwork_core.golem.status." + status);
                tooltip.add(status.equals("waiting") ? message.withStyle(ChatFormatting.GOLD) : message);
            });
            role.ifPresent(tooltip::add);
            data.read("clockwork_workplace", ComponentSerialization.CODEC).ifPresent(name -> {
                var location = data.read("clockwork_location", BlockPos.CODEC);
                tooltip.add(location.map(pos -> Component.translatable("clockwork_core.golem.workplace_location",
                                name, pos.getX(), pos.getY(), pos.getZ()))
                        .orElseGet(() -> Component.translatable("clockwork_core.golem.workplace", name)));
            });
            data.getInt("clockwork_skill_level").ifPresent(level -> tooltip.add(
                    Component.translatable("clockwork_core.golem.jade_skill_level", level)));
        }

        @Override
        public Identifier getUid() {
            return ID;
        }
    }
}
