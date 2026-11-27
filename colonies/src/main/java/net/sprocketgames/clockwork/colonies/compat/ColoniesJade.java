package net.sprocketgames.clockwork.colonies.compat;

import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.chat.ComponentUtils;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.sprocketgames.clockwork.colonies.ClockworkColonies;
import net.sprocketgames.clockwork.colonies.FacilityBlock;
import net.sprocketgames.clockwork.colonies.FacilityKind;
import net.sprocketgames.clockwork.colonies.HusbandryWork;
import net.sprocketgames.clockwork.colonies.ProducerWork;
import net.sprocketgames.clockwork.core.animal.AnimalData;
import net.sprocketgames.clockwork.core.client.gui.ClockworkUi;
import net.sprocketgames.clockwork.core.golem.MiniatureGolem;
import snownee.jade.api.BlockAccessor;
import snownee.jade.api.EntityAccessor;
import snownee.jade.api.IBlockComponentProvider;
import snownee.jade.api.IEntityComponentProvider;
import snownee.jade.api.IServerDataProvider;
import snownee.jade.api.ITooltip;
import snownee.jade.api.IWailaClientRegistration;
import snownee.jade.api.IWailaCommonRegistration;
import snownee.jade.api.IWailaPlugin;
import snownee.jade.api.JadeIds;
import snownee.jade.api.WailaPlugin;
import snownee.jade.api.config.IPluginConfig;
import snownee.jade.api.ui.Element;

@WailaPlugin
public final class ColoniesJade implements IWailaPlugin {
    private static final Identifier STATUS = ClockworkColonies.id("workplace_status");
    private static final Identifier GOLEM_CARGO = ClockworkColonies.id("work_batch"); // Keep existing Jade settings.
    private static final String CARGO_ITEMS = "clockwork_cargo_items";
    private static final com.mojang.serialization.Codec<List<ItemStack>> CARGO_CODEC = ItemStack.OPTIONAL_CODEC.listOf(0, 4);

    @Override
    public void register(IWailaCommonRegistration registration) {
        registration.registerBlockDataProvider(WorkplaceStatusData.INSTANCE, FacilityBlock.class);
        registration.registerEntityDataProvider(GolemCargoData.INSTANCE, MiniatureGolem.class);
    }

    @Override
    public void registerClient(IWailaClientRegistration registration) {
        registration.registerBlockComponent(WorkplaceStatus.INSTANCE, FacilityBlock.class);
        registration.registerEntityComponent(GolemCargo.INSTANCE, MiniatureGolem.class);
    }

    private enum GolemCargoData implements IServerDataProvider<EntityAccessor> {
        INSTANCE;

        @Override
        public void appendServerData(CompoundTag data, EntityAccessor accessor) {
            if (accessor.getLevel() instanceof ServerLevel level && accessor.getEntity() instanceof MiniatureGolem worker) {
                worker.cargo(level).ifPresent(cargo -> {
                    data.putInt("clockwork_cargo_count", cargo.count());
                    data.putInt("clockwork_cargo_capacity", cargo.capacity());
                    data.store(CARGO_ITEMS, CARGO_CODEC, cargo.items());
                });
                writeStatus(data, level, worker);
            }
        }

        @Override
        public Identifier getUid() {
            return GOLEM_CARGO;
        }
    }

    private enum GolemCargo implements IEntityComponentProvider {
        INSTANCE;

        @Override
        public void appendTooltip(ITooltip tooltip, EntityAccessor accessor, IPluginConfig config) {
            var data = accessor.getServerData();
            showStatus(tooltip, data);
            data.getInt("clockwork_cargo_capacity").ifPresent(capacity -> {
                tooltip.add(Component.translatable("clockwork_colonies.jade.cargo", data.getIntOr("clockwork_cargo_count", 0), capacity));
                data.read(CARGO_ITEMS, CARGO_CODEC).filter(items -> !items.isEmpty())
                        .ifPresent(items -> tooltip.add(new CargoSlots(items)));
            });
        }

        @Override
        public Identifier getUid() {
            return GOLEM_CARGO;
        }
    }

    private static final class CargoSlots extends Element {
        private static final int SLOT_SIZE = 18;
        private final List<ItemStack> items;

        CargoSlots(List<ItemStack> items) {
            this.items = items;
            width = SLOT_SIZE * items.size();
            height = SLOT_SIZE;
        }

        @Override
        public Component getNarration() {
            return ComponentUtils.formatList(items.stream().filter(stack -> !stack.isEmpty())
                    .map(stack -> Component.translatable("clockwork_colonies.jade.cargo_stack", stack.getCount(), stack.getHoverName()))
                    .toList(), ComponentUtils.DEFAULT_NO_STYLE_SEPARATOR);
        }

        @Override
        public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
            var font = Minecraft.getInstance().font;
            for (int slot = 0; slot < items.size(); slot++) {
                int x = getX() + slot * SLOT_SIZE;
                int y = getY();
                ClockworkUi.sprite(graphics, "item_slot_normal_18", x, y);
                var stack = items.get(slot);
                if (!stack.isEmpty()) {
                    graphics.fakeItem(stack, x + 1, y + 1);
                    graphics.itemDecorations(font, stack, x + 1, y + 1);
                }
            }
        }
    }

    private static boolean writeStatus(CompoundTag data, ServerLevel level, MiniatureGolem worker) {
        var warning = worker.workWarning();
        if (warning.isPresent()) {
            data.store("clockwork_work_warning", ComponentSerialization.CODEC, warning.get());
            return true;
        }
        if (ProducerWork.delivering(level, worker)) {
            data.putBoolean("clockwork_delivering", true);
            return true;
        }
        return false;
    }

    private static void showStatus(ITooltip tooltip, CompoundTag data) {
        data.read("clockwork_work_warning", ComponentSerialization.CODEC)
                .ifPresent(warning -> tooltip.add(warning.copy().withStyle(ChatFormatting.RED)));
        if (data.getBooleanOr("clockwork_delivering", false)) {
            tooltip.add(Component.translatable("clockwork_colonies.jade.delivering"));
        }
    }

    private enum WorkplaceStatusData implements IServerDataProvider<BlockAccessor> {
        INSTANCE;

        @Override
        public void appendServerData(CompoundTag data, BlockAccessor accessor) {
            if (!(accessor.getLevel() instanceof ServerLevel level)) {
                return;
            }
            var facility = FacilityBlock.find(level, accessor.getPosition(), accessor.getBlockState());
            if (facility == null) {
                return;
            }
            if (facility.hasDistinctName()) {
                data.store("clockwork_name", ComponentSerialization.CODEC, facility.displayName());
            }
            if (!FacilityBlock.belongsTo(level, accessor.getPlayer(), facility)) {
                return;
            }
            if (facility.worker() != null && level.getEntity(facility.worker()) instanceof MiniatureGolem worker
                    && !writeStatus(data, level, worker)) {
                ProducerWork.batchProgress(level, worker).ifPresent(progress -> data.putInt("clockwork_work_batch", progress));
            }
            boolean goodsBlocked = facility.goodsBlocked();
            if (goodsBlocked) data.putBoolean("clockwork_goods_blocked", true);
            if (facility.kind() == FacilityKind.HUSBANDRY) {
                data.putInt("clockwork_husbandry_level", facility.level());
                data.putBoolean("clockwork_husbandry_staffed", facility.worker() != null);
                for (int slot = 0; slot < 2; slot++) {
                    var animal = HusbandryWork.animal(facility, slot);
                    if (animal != null) {
                        data.store("clockwork_animal_" + slot, AnimalData.CODEC, animal);
                    }
                }
            } else if (facility.kind().growsPlants()) {
                data.putBoolean("clockwork_grower_staffed", facility.worker() != null);
                var kind = facility.kind();
                if (!kind.acceptsGrowerTool(facility.inventory().getItem(kind.growerToolSlot()))) {
                    data.putString("clockwork_grower_tool_warning", kind == FacilityKind.FARM ? "jade.grower.needs_hoe" : "jade.grower.needs_axe");
                }
                data.putInt("clockwork_growth", facility.inventory().getItem(0).isEmpty() ? -1 : facility.growth());
            } else if (facility.kind().usesPickaxe()) {
                data.putBoolean("clockwork_staffed", facility.worker() != null);
                data.putBoolean("clockwork_pickaxe", !facility.inventory().getItem(0).isEmpty());
                data.putString("clockwork_extraction", facility.kind().getSerializedName());
                if (facility.kind() == FacilityKind.MINE) {
                    data.putInt("clockwork_mine_level", facility.level());
                }
            } else if (facility.kind() == FacilityKind.FORGE) {
                data.putInt("clockwork_forge_level", facility.level());
                data.putBoolean("clockwork_forge_staffed", facility.worker() != null);
                data.putBoolean("clockwork_forge_ready", !goodsBlocked && facility.canSmelt(level));
            } else {
                int used = 0;
                for (int slot = 0; slot < facility.inventory().getContainerSize(); slot++) {
                    if (!facility.inventory().getItem(slot).isEmpty()) {
                        used++;
                    }
                }
                data.putInt("clockwork_used", used);
            }
        }

        @Override
        public Identifier getUid() {
            return STATUS;
        }
    }

    private static void addWarning(ITooltip tooltip, String key) {
        tooltip.add(Component.translatable("clockwork_colonies." + key).withStyle(ChatFormatting.GOLD));
    }

    private enum WorkplaceStatus implements IBlockComponentProvider {
        INSTANCE;

        @Override
        public void appendTooltip(ITooltip tooltip, BlockAccessor accessor, IPluginConfig config) {
            var data = accessor.getServerData();
            data.read("clockwork_name", ComponentSerialization.CODEC).ifPresent(name -> tooltip.replace(JadeIds.CORE_OBJECT_NAME, name));
            data.getInt("clockwork_mine_level").ifPresent(level -> tooltip.add(
                    Component.translatable("clockwork_colonies.ui.level", level)));
            boolean goodsBlocked = data.getBooleanOr("clockwork_goods_blocked", false);
            data.getInt("clockwork_forge_level").ifPresent(level -> {
                tooltip.add(Component.translatable("clockwork_colonies.ui.level", level));
                if (!data.getBooleanOr("clockwork_forge_staffed", false)) {
                    addWarning(tooltip, "jade.no_worker");
                } else if (!goodsBlocked) {
                    if (data.getBooleanOr("clockwork_forge_ready", false)) {
                        tooltip.add(Component.translatable("clockwork_colonies.jade.forge.ready"));
                    } else {
                        addWarning(tooltip, "ui.forge_not_ready");
                    }
                }
            });
            data.getInt("clockwork_husbandry_level").ifPresent(level -> {
                tooltip.add(Component.translatable("clockwork_colonies.ui.level", level));
                if (!data.getBooleanOr("clockwork_husbandry_staffed", false)) {
                    addWarning(tooltip, "jade.no_worker");
                }
                if (!data.contains("clockwork_animal_0") && !data.contains("clockwork_animal_1")) {
                    addWarning(tooltip, "jade.husbandry.empty");
                }
                for (int slot = 0; slot < 2; slot++) {
                    data.read("clockwork_animal_" + slot, AnimalData.CODEC).ifPresent(animal -> {
                        var description = animal.variantName().<Component>map(variant ->
                                Component.translatable("clockwork_colonies.jade.husbandry.variant", animal.speciesName(), variant))
                                .orElseGet(animal::speciesName);
                        tooltip.add(Component.translatable("clockwork_colonies.jade.husbandry.animal", description));
                    });
                }
            });
            if (data.contains("clockwork_staffed")) {
                if (!data.getBooleanOr("clockwork_staffed", false)) {
                    addWarning(tooltip, "jade.no_worker");
                } else {
                    boolean tool = data.getBooleanOr("clockwork_pickaxe", false);
                    String key = tool ? "staffed" : "needs_tool";
                    var status = Component.translatable(
                            "clockwork_colonies.jade." + data.getStringOr("clockwork_extraction", "mine") + "." + key);
                    tooltip.add(tool ? status : status.withStyle(ChatFormatting.GOLD));
                }
            }
            data.getInt("clockwork_used").ifPresent(used -> tooltip.add(
                    Component.translatable("clockwork_colonies.jade.warehouse", used, FacilityKind.WAREHOUSE.inventorySize)));
            data.getInt("clockwork_growth").ifPresent(growth -> {
                if (!data.getBooleanOr("clockwork_grower_staffed", false)) {
                    addWarning(tooltip, "jade.no_worker");
                }
                data.getString("clockwork_grower_tool_warning").ifPresent(key -> addWarning(tooltip, key));
                if (growth < 0) {
                    addWarning(tooltip, "jade.grower.needs_planting");
                } else {
                    tooltip.add(Component.translatable("clockwork_colonies.jade.grower.growth",
                            growth * 100 / net.sprocketgames.clockwork.colonies.Planting.GROWTH_STEPS));
                }
            });
            showStatus(tooltip, data);
            if (goodsBlocked) addWarning(tooltip, "jade.goods_blocked");
            data.getInt("clockwork_work_batch").ifPresent(progress ->
                    tooltip.add(Component.translatable("clockwork_colonies.jade.work_batch", progress)));
        }

        @Override
        public Identifier getUid() {
            return STATUS;
        }
    }
}
