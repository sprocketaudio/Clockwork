package net.sprocketgames.clockwork.core;

import net.sprocketgames.clockwork.core.golem.CopperTongs;
import net.sprocketgames.clockwork.core.golem.MiniatureGolem;
import net.sprocketgames.clockwork.core.golem.MiniatureStatueBlock;
import net.sprocketgames.clockwork.core.golem.MiniatureStatueData;
import net.sprocketgames.clockwork.core.golem.MiniatureStatueItem;
import net.sprocketgames.clockwork.core.golem.ShrinkingMachineBlock;
import net.sprocketgames.clockwork.core.golem.ShrinkingMachineData;
import net.sprocketgames.clockwork.core.golem.ShrinkingMachineItem;
import net.minecraft.world.level.material.PushReaction;
import net.sprocketgames.clockwork.core.animal.CageItem;
import net.sprocketgames.clockwork.core.animal.MiniatureAnimalBlock;
import net.sprocketgames.clockwork.core.animal.MiniatureAnimalItem;
import net.sprocketgames.clockwork.core.animal.MiniatureAnimalMarker;
import net.sprocketgames.clockwork.core.menu.DetailsMenu;
import net.sprocketgames.clockwork.core.townhall.TownHallBlock;
import net.sprocketgames.clockwork.core.townhall.TownHallItem;
import net.sprocketgames.clockwork.core.townhall.TownHallMarker;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.Identifier;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.animal.golem.CopperGolem;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.material.PushReaction;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.common.extensions.IMenuTypeExtension;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class CoreContent {
    private static final DeferredRegister.Blocks COLONY_BLOCKS = DeferredRegister.createBlocks("clockwork_colonies");
    private static final DeferredRegister.Items SHARED_ITEMS = DeferredRegister.createItems("clockwork_colonies");
    public static final DeferredItem<Item> GEAR_ASSEMBLY = SHARED_ITEMS.registerSimpleItem("gear_assembly");
    public static final DeferredItem<Item> REINFORCED_HOUSING = SHARED_ITEMS.registerSimpleItem("reinforced_housing");
    public static final DeferredItem<Item> DRIVE_SHAFT = SHARED_ITEMS.registerSimpleItem("drive_shaft");
    public static final DeferredItem<Item> WORKPLACE_UPGRADE_KIT_2 = SHARED_ITEMS.registerItem("workplace_upgrade_kit_2",
            properties -> new WorkplaceUpgradeKit(properties, 2));
    public static final DeferredItem<Item> WORKPLACE_UPGRADE_KIT_3 = SHARED_ITEMS.registerItem("workplace_upgrade_kit_3",
            properties -> new WorkplaceUpgradeKit(properties, 3));
    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(ClockworkCore.MOD_ID);
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(ClockworkCore.MOD_ID);
    private static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES =
            DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, ClockworkCore.MOD_ID);
    private static final DeferredRegister<EntityType<?>> ENTITIES =
            DeferredRegister.create(Registries.ENTITY_TYPE, ClockworkCore.MOD_ID);
    private static final DeferredRegister<MenuType<?>> MENUS = DeferredRegister.create(Registries.MENU, ClockworkCore.MOD_ID);
    public static final DeferredHolder<MenuType<?>, MenuType<DetailsMenu>> DETAILS_MENU =
            MENUS.register("details", () -> IMenuTypeExtension.create(DetailsMenu::read));

    public static final DeferredBlock<TownHallBlock> TOWN_HALL =
            COLONY_BLOCKS.registerBlock("town_hall", TownHallBlock::new, properties ->
                    properties.strength(2.0F).noOcclusion().pushReaction(PushReaction.BLOCK).noLootTable());
    public static final DeferredItem<TownHallItem> TOWN_HALL_ITEM =
            SHARED_ITEMS.registerItem("town_hall", properties -> new TownHallItem(TOWN_HALL.get(), properties.useBlockDescriptionPrefix()));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<TownHallMarker>> TOWN_HALL_MARKER =
            BLOCK_ENTITIES.register("town_hall", () -> new BlockEntityType<>(TownHallMarker::new, TOWN_HALL.get()));
    public static final DeferredBlock<ShrinkingMachineBlock> SHRINKING_MACHINE =
            BLOCKS.registerBlock("shrinking_machine", ShrinkingMachineBlock::new, properties -> properties.noOcclusion().pushReaction(PushReaction.BLOCK).strength(2.5F));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<ShrinkingMachineData>> SHRINKING_MACHINE_DATA =
            BLOCK_ENTITIES.register("shrinking_machine", () ->
                    new BlockEntityType<>(ShrinkingMachineData::new, SHRINKING_MACHINE.get()));
    public static final DeferredItem<BlockItem> SHRINKING_MACHINE_ITEM = ITEMS.registerItem("shrinking_machine",
            properties -> new ShrinkingMachineItem(SHRINKING_MACHINE.get(), properties.useBlockDescriptionPrefix()));
    public static final DeferredItem<CopperTongs> COPPER_TONGS =
            ITEMS.registerItem("copper_tongs", CopperTongs::new);
    public static final DeferredItem<CageItem> CAGE =
            ITEMS.registerItem("cage", properties -> new CageItem(properties.stacksTo(1)));
    public static final DeferredBlock<MiniatureAnimalBlock> MINIATURE_ANIMAL =
            BLOCKS.registerBlock("miniature_animal", MiniatureAnimalBlock::new, properties ->
                    properties.strength(0.5F).noOcclusion().pushReaction(PushReaction.BLOCK).noLootTable());
    public static final DeferredItem<MiniatureAnimalItem> MINIATURE_ANIMAL_ITEM =
            ITEMS.registerItem("miniature_animal", properties ->
                    new MiniatureAnimalItem(MINIATURE_ANIMAL.get(), properties.useBlockDescriptionPrefix().stacksTo(1)));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<MiniatureAnimalMarker>> MINIATURE_ANIMAL_MARKER =
            BLOCK_ENTITIES.register("miniature_animal", () -> new BlockEntityType<>(MiniatureAnimalMarker::new, MINIATURE_ANIMAL.get()));
    public static final DeferredBlock<MiniatureStatueBlock> MINIATURE_STATUE =
            BLOCKS.registerBlock("miniature_statue", MiniatureStatueBlock::new, properties ->
                    properties.strength(0.8F).noOcclusion().pushReaction(PushReaction.BLOCK).noLootTable());
    public static final DeferredItem<MiniatureStatueItem> MINIATURE_STATUE_ITEM = ITEMS.registerItem("miniature_statue",
            properties -> new MiniatureStatueItem(MINIATURE_STATUE.get(), properties.useBlockDescriptionPrefix().stacksTo(1)));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<MiniatureStatueData>> MINIATURE_STATUE_DATA =
            BLOCK_ENTITIES.register("miniature_statue", () -> new BlockEntityType<>(MiniatureStatueData::new, MINIATURE_STATUE.get()));
    public static final DeferredHolder<EntityType<?>, EntityType<MiniatureGolem>> MINIATURE_GOLEM =
            ENTITIES.register("miniature_golem", id -> EntityType.Builder.of(MiniatureGolem::new, MobCategory.MISC)
                    .sized(EntityType.COPPER_GOLEM.getDimensions().width(), EntityType.COPPER_GOLEM.getDimensions().height())
                    .eyeHeight(EntityType.COPPER_GOLEM.getDimensions().eyeHeight()).clientTrackingRange(6)
                    .build(ResourceKey.create(Registries.ENTITY_TYPE, id)));

    private static final DeferredRegister<CreativeModeTab> CREATIVE_TABS =
            DeferredRegister.create(Registries.CREATIVE_MODE_TAB, ClockworkCore.MOD_ID);
    public static final ResourceKey<CreativeModeTab> CLOCKWORK_TAB =
            ResourceKey.create(Registries.CREATIVE_MODE_TAB, Identifier.fromNamespaceAndPath(ClockworkCore.MOD_ID, "clockwork"));

    static {
        CREATIVE_TABS.register(CLOCKWORK_TAB.identifier().getPath(), () -> CreativeModeTab.builder()
                .title(Component.translatable("itemGroup.clockwork_core.clockwork"))
                .icon(() -> {
                    var icon = new ItemStack(TOWN_HALL_ITEM.get());
                    icon.set(DataComponents.ITEM_MODEL, Identifier.fromNamespaceAndPath(ClockworkCore.MOD_ID, "golem_tab_icon"));
                    return icon;
                })
                .displayItems((parameters, output) -> {
                    output.accept(TOWN_HALL_ITEM.get());
                    output.accept(SHRINKING_MACHINE_ITEM.get());
                })
                .build());
    }

    private CoreContent() {
    }

    public static void register(IEventBus bus) {
        CREATIVE_TABS.register(bus);
        BLOCKS.register(bus);
        COLONY_BLOCKS.register(bus);
        ITEMS.register(bus);
        SHARED_ITEMS.register(bus);
        BLOCK_ENTITIES.register(bus);
        ENTITIES.register(bus);
        MENUS.register(bus);
        bus.addListener(CoreContent::registerAttributes);
        bus.addListener(CoreContent::addCreativeItems);
    }

    private static void registerAttributes(EntityAttributeCreationEvent event) {
        event.put(MINIATURE_GOLEM.get(), CopperGolem.createAttributes().build());
    }

    private static void addCreativeItems(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey() == CreativeModeTabs.INGREDIENTS || event.getTabKey().equals(CLOCKWORK_TAB)) {
            event.accept(GEAR_ASSEMBLY.get());
            event.accept(REINFORCED_HOUSING.get());
            event.accept(DRIVE_SHAFT.get());
            event.accept(WORKPLACE_UPGRADE_KIT_2.get());
            event.accept(WORKPLACE_UPGRADE_KIT_3.get());
        }
        if (event.getTabKey() == CreativeModeTabs.FUNCTIONAL_BLOCKS) {
            event.accept(TOWN_HALL_ITEM.get());
            event.accept(SHRINKING_MACHINE_ITEM.get());
        }
        if (event.getTabKey() == CreativeModeTabs.FUNCTIONAL_BLOCKS || event.getTabKey().equals(CLOCKWORK_TAB)) {
            event.accept(CAGE.get());
            event.accept(COPPER_TONGS.get());
        }
    }
}
