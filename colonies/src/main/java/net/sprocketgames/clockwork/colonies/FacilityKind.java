package net.sprocketgames.clockwork.colonies;

import com.google.common.base.Suppliers;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Supplier;
import net.sprocketgames.clockwork.core.building.CenteredMiniature;
import net.sprocketgames.clockwork.core.building.MiniatureStructure;
import net.sprocketgames.clockwork.core.building.MiniatureRuin;
import net.minecraft.core.Direction;
import net.minecraft.util.StringRepresentable;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Rotation;
import org.jspecify.annotations.Nullable;

public enum FacilityKind implements StringRepresentable {
    MINE("mine", new CenteredMiniature(5, 8, 2, 2), MineSettings.INVENTORY_SIZE, 2),
    WAREHOUSE("warehouse", new CenteredMiniature(14, 13, 4, 4), 27, 2),
    FARM("farm", new CenteredMiniature(10, 14, 3, 4), 4, 2),
    LUMBERYARD("lumberyard", new CenteredMiniature(16, 14, 4, 4), 4, 2),
    QUARRY("quarry", new CenteredMiniature(16, 16, 4, 4), 2, 2),
    REPAIR_STATION("repair_station", new CenteredMiniature(8, 6, 2, 2), RepairStock.SIZE, 2),
    FORGE("forge", new CenteredMiniature(8, 6, 2, 2), 5, 2),
    HUSBANDRY("husbandry", new CenteredMiniature(16, 14, 4, 4), 3, 2);

    private final String id;
    public static final Direction SOURCE_FACING = Direction.NORTH;
    public final CenteredMiniature layout;
    private final CenteredMiniature legacyLayout;
    private final Supplier<MiniatureStructure> structure = Suppliers.memoize(this::loadStructure);
    private final Supplier<Map<Integer, MiniatureStructure>> upgradedModels = Suppliers.memoize(this::loadUpgradedModels);
    private final Supplier<MiniatureStructure> ruin = Suppliers.memoize(this::loadRuin);
    public final int inventorySize;
    public final int clearanceHeight;

    FacilityKind(String id, CenteredMiniature legacyLayout, int inventorySize, int clearanceHeight) {
        this.id = id;
        this.legacyLayout = legacyLayout;
        this.layout = new CenteredMiniature(legacyLayout.sourceWidth(), legacyLayout.sourceDepth());
        this.inventorySize = inventorySize;
        this.clearanceHeight = clearanceHeight;
    }

    public CenteredMiniature layout(boolean compact) {
        return compact ? layout : legacyLayout;
    }

    public MiniatureStructure structure() {
        return structure.get();
    }

    public MiniatureStructure ruinedStructure() {
        return ruin.get();
    }

    private MiniatureStructure loadRuin() {
        return this == FARM ? GrowthGeometry.ruinedFarm() : new MiniatureStructure(MiniatureRuin.damaged(structure().blocks()));
    }

    public int appearanceForLevel(int level) {
        for (int appearance = Math.min(level, WorkplaceProgress.MAX_LEVEL); appearance > 1; appearance--) {
            if (upgradedModels.get().containsKey(appearance)) {
                return appearance;
            }
        }
        return 1;
    }

    public MiniatureStructure structure(int level) {
        int appearance = appearanceForLevel(level);
        return appearance == 1 ? structure() : upgradedModels.get().get(appearance);
    }

    private Map<Integer, MiniatureStructure> loadUpgradedModels() {
        var models = new HashMap<Integer, MiniatureStructure>();
        for (int level = 2; level <= WorkplaceProgress.MAX_LEVEL; level++) {
            String path = structurePath(level);
            if (FacilityKind.class.getResource(path) != null) {
                models.put(level, MiniatureStructure.read(FacilityKind.class, path));
            }
        }
        return Map.copyOf(models);
    }

    private String structurePath(int level) {
        return "/data/clockwork_colonies/structure/" + id + "/level_" + level + ".nbt";
    }

    private MiniatureStructure loadStructure() {
        return MiniatureStructure.read(FacilityKind.class, structurePath(1));
    }

    @Override
    public String getSerializedName() {
        return id;
    }

    public Component displayName() {
        return Component.translatable("block.clockwork_colonies." + id);
    }

    Identifier skillId() {
        return ClockworkColonies.id(id);
    }

    public Rotation rotation(Direction facing) {
        return CenteredMiniature.rotation(SOURCE_FACING, facing);
    }

    public boolean growsPlants() {
        return this == FARM || this == LUMBERYARD;
    }

    public boolean usesPickaxe() {
        return this == MINE || this == QUARRY;
    }

    boolean produces() {
        return usesPickaxe() || growsPlants() || this == FORGE || this == HUSBANDRY;
    }

    public int secondPlantingSlot() {
        return this == FARM ? 2 : this == LUMBERYARD ? 1 : -1;
    }

    public int workplaceToolSlot() {
        return usesPickaxe() ? 0 : growerToolSlot();
    }

    public int growerToolSlot() {
        return growsPlants() ? 3 : -1;
    }

    public boolean acceptsGrowerTool(ItemStack stack) {
        return growsPlants() && stack.is(this == FARM ? ItemTags.HOES : ItemTags.AXES);
    }

    public int boneMealSlot() {
        return this == FARM ? 1 : this == LUMBERYARD ? 2 : -1;
    }

    boolean isPlantingSlot(int slot) {
        return growsPlants() && (slot == 0 || slot == secondPlantingSlot());
    }

    int supplySlot(ItemStack stack, @Nullable MineCatalog catalog) {
        if (usesPickaxe() && stack.is(ItemTags.PICKAXES)) {
            return 0;
        }
        if (usesPickaxe() && stack.is(Items.TNT)) {
            return 1;
        }
        if (!growsPlants()) return -1;
        if (acceptsGrowerTool(stack)) return growerToolSlot();
        if (stack.is(Items.BONE_MEAL)) return boneMealSlot();
        var planting = catalog == null ? MineCatalog.ClientSources.planting(this, stack.getItem())
                : catalog.planting(this, stack.getItem());
        return planting == null ? -1 : 0;
    }
}
