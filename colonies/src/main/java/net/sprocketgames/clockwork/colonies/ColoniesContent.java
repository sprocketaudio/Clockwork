package net.sprocketgames.clockwork.colonies;

import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.CreativeModeTab;
import java.util.List;
import net.sprocketgames.clockwork.core.CoreContent;

import net.minecraft.core.particles.ParticleType;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.level.material.PushReaction;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.common.extensions.IMenuTypeExtension;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ColoniesContent {
    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(ClockworkColonies.MOD_ID);
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(ClockworkColonies.MOD_ID);
    private static final DeferredRegister<BlockEntityType<?>> ENTITIES =
            DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, ClockworkColonies.MOD_ID);
    private static final DeferredRegister<MenuType<?>> MENUS = DeferredRegister.create(Registries.MENU, ClockworkColonies.MOD_ID);
    private static final DeferredRegister<ParticleType<?>> PARTICLES =
            DeferredRegister.create(Registries.PARTICLE_TYPE, ClockworkColonies.MOD_ID);
    public static final DeferredHolder<ParticleType<?>, SimpleParticleType> FORGE_SMOKE =
            PARTICLES.register("forge_smoke", () -> new SimpleParticleType(false));
    public static final DeferredHolder<ParticleType<?>, SimpleParticleType> FORGE_FLAME =
            PARTICLES.register("forge_flame", () -> new SimpleParticleType(false));
    public static final DeferredHolder<MenuType<?>, MenuType<WorkplaceMenu>> WORKPLACE_MENU =
            MENUS.register("workplace", () -> IMenuTypeExtension.create(WorkplaceMenu::read));
    public static final DeferredHolder<MenuType<?>, MenuType<WarehouseMenu>> WAREHOUSE_MENU =
            MENUS.register("warehouse", () -> new MenuType<>(WarehouseMenu::new, FeatureFlags.DEFAULT_FLAGS));
    public static final DeferredHolder<MenuType<?>, MenuType<RepairStationMenu>> REPAIR_STATION_MENU =
            MENUS.register("repair_station", () -> new MenuType<>(RepairStationMenu::new, FeatureFlags.DEFAULT_FLAGS));
    public static final DeferredHolder<MenuType<?>, MenuType<TradeMenu>> TRADE_MENU =
            MENUS.register("trade", () -> IMenuTypeExtension.create(TradeMenu::read));

    public static final DeferredBlock<FacilityBlock> MINE = block(FacilityKind.MINE);
    public static final DeferredBlock<FacilityBlock> WAREHOUSE = block(FacilityKind.WAREHOUSE);
    public static final DeferredBlock<FacilityBlock> FARM = block(FacilityKind.FARM);
    public static final DeferredBlock<FacilityBlock> LUMBERYARD = block(FacilityKind.LUMBERYARD);
    public static final DeferredBlock<FacilityBlock> QUARRY = block(FacilityKind.QUARRY);
    public static final DeferredBlock<FacilityBlock> REPAIR_STATION = block(FacilityKind.REPAIR_STATION);
    public static final DeferredBlock<FacilityBlock> FORGE = block(FacilityKind.FORGE);
    public static final DeferredBlock<FacilityBlock> HUSBANDRY = block(FacilityKind.HUSBANDRY);
    public static final DeferredItem<FacilityItem> MINE_ITEM = item(MINE);
    public static final DeferredItem<FacilityItem> WAREHOUSE_ITEM = item(WAREHOUSE);
    public static final DeferredItem<FacilityItem> FARM_ITEM = item(FARM);
    public static final DeferredItem<FacilityItem> LUMBERYARD_ITEM = item(LUMBERYARD);
    public static final DeferredItem<FacilityItem> QUARRY_ITEM = item(QUARRY);
    public static final DeferredItem<FacilityItem> REPAIR_STATION_ITEM = item(REPAIR_STATION);
    public static final DeferredItem<FacilityItem> FORGE_ITEM = item(FORGE);
    public static final DeferredItem<FacilityItem> HUSBANDRY_ITEM = item(HUSBANDRY);
    public static final DeferredItem<Item> ANIMAL_FEED = ITEMS.registerSimpleItem("animal_feed");
    public static final DeferredItem<Item> GEAR_ASSEMBLY = CoreContent.GEAR_ASSEMBLY;
    public static final DeferredItem<Item> LUBRICANT = ITEMS.registerSimpleItem("lubricant");
    public static final DeferredItem<Item> REINFORCED_HOUSING = CoreContent.REINFORCED_HOUSING;
    public static final DeferredItem<Item> DRIVE_SHAFT = CoreContent.DRIVE_SHAFT;
    public static final DeferredItem<Item> MECHANICAL_PISTON = ITEMS.registerSimpleItem("mechanical_piston");
    public static final DeferredItem<Item> ROTARY_BORER = ITEMS.registerSimpleItem("rotary_borer");
    public static final DeferredItem<Item> PERCUSSION_DRILL = ITEMS.registerSimpleItem("percussion_drill");
    public static final DeferredItem<Item> PRECISION_CORE_DRILL = ITEMS.registerSimpleItem("precision_core_drill");
    public static final DeferredItem<Item> WORKPLACE_UPGRADE_KIT_2 = CoreContent.WORKPLACE_UPGRADE_KIT_2;
    public static final DeferredItem<Item> WORKPLACE_UPGRADE_KIT_3 = CoreContent.WORKPLACE_UPGRADE_KIT_3;
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<FacilityMarker>> MARKER =
            ENTITIES.register("workplace", () -> new BlockEntityType<>(FacilityMarker::new, MINE.get(), WAREHOUSE.get(),
                    FARM.get(), LUMBERYARD.get(), QUARRY.get(), REPAIR_STATION.get(), FORGE.get(), HUSBANDRY.get()));

    private ColoniesContent() {
    }

    private static DeferredBlock<FacilityBlock> block(FacilityKind kind) {
        return BLOCKS.registerBlock(kind.getSerializedName(), props -> new FacilityBlock(kind, props),
                props -> {
                    props.strength(2.5F, 3600000).noOcclusion().noLootTable().pushReaction(PushReaction.BLOCK);
                    return kind.growsPlants() ? props.dynamicShape() : props;
                });
    }

    private static DeferredItem<FacilityItem> item(DeferredBlock<FacilityBlock> block) {
        return ITEMS.registerItem(block.getId().getPath(), props ->
                new FacilityItem(block.get(), props.useBlockDescriptionPrefix().stacksTo(1)));
    }

    static void register(IEventBus bus) {
        BLOCKS.register(bus);
        ITEMS.register(bus);
        ENTITIES.register(bus);
        MENUS.register(bus);
        PARTICLES.register(bus);
        bus.addListener(ColoniesContent::registerCapabilities);
        bus.addListener(ColoniesContent::addCreativeItems);
    }

    private static void registerCapabilities(RegisterCapabilitiesEvent event) {
        event.registerBlock(Capabilities.Item.BLOCK, (level, pos, state, entity, side) -> {
            if (level instanceof net.minecraft.server.level.ServerLevel server) {
                var facility = FacilityBlock.find(server, pos, state);
                return facility == null ? null : new WarehouseAccess(server, facility, FacilityBlock.origin(pos, state));
            }
            return null;
        }, WAREHOUSE.get());
    }

    private static void addCreativeItems(BuildCreativeModeTabContentsEvent event) {
        boolean clockworkTab = event.getTabKey().equals(CoreContent.CLOCKWORK_TAB);
        if (event.getTabKey() == CreativeModeTabs.FUNCTIONAL_BLOCKS || clockworkTab) {
            var buildings = List.of(MINE_ITEM.get(), WAREHOUSE_ITEM.get(), FARM_ITEM.get(), LUMBERYARD_ITEM.get(),
                    QUARRY_ITEM.get(), REPAIR_STATION_ITEM.get(), FORGE_ITEM.get(), HUSBANDRY_ITEM.get());
            if (clockworkTab) {
                var previous = new ItemStack(CoreContent.TOWN_HALL_ITEM.get());
                for (var building : buildings) {
                    var entry = new ItemStack(building);
                    event.insertAfter(previous, entry, CreativeModeTab.TabVisibility.PARENT_AND_SEARCH_TABS);
                    previous = entry;
                }
            } else {
                buildings.forEach(event::accept);
            }
        }
        if (event.getTabKey() == CreativeModeTabs.INGREDIENTS || clockworkTab) {
            event.accept(LUBRICANT.get());
            event.accept(ANIMAL_FEED.get());
            event.accept(MECHANICAL_PISTON.get());
            event.accept(ROTARY_BORER.get());
            event.accept(PERCUSSION_DRILL.get());
            event.accept(PRECISION_CORE_DRILL.get());
        }
    }
}
