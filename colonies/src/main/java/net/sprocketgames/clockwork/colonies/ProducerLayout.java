package net.sprocketgames.clockwork.colonies;

public final class ProducerLayout {
    public static final int WIDTH = 302;
    public static final int HEIGHT = 244;
    public static final int PANEL_Y = 38;
    public static final int PANEL_HEIGHT = 104;
    public static final int PANEL_LABEL_Y = PANEL_Y + 8;
    public static final int EQUIPMENT_X = 12;
    public static final int EQUIPMENT_WIDTH = 173;
    public static final int WORKER_X = 191;
    public static final int WORKER_WIDTH = 99;
    public static final int PRIMARY_X = 22;
    public static final int RIGHT_SUPPLY_X = 157;
    public static final int SUPPLY_RIGHT_EDGE = RIGHT_SUPPLY_X + 17;
    public static final int MIDDLE_SUPPLY_X = (PRIMARY_X + RIGHT_SUPPLY_X) / 2;
    public static final int XP_METER_WIDTH = 100;
    public static final int SUPPLY_Y = PANEL_Y + 13;
    public static final int INVENTORY_X = (WIDTH - 9 * 18) / 2 + 1;
    public static final int INVENTORY_Y = 157;

    private ProducerLayout() {
    }

    static int supplyX(FacilityKind kind, int slot) {
        if (kind == FacilityKind.FORGE) {
            return PRIMARY_X + (RIGHT_SUPPLY_X - PRIMARY_X) * slot / ForgeCatalog.BLAZE_SLOT;
        }
        if (slot == kind.growerToolSlot()) {
            return PRIMARY_X;
        }
        if (slot == 0) {
            return kind.growsPlants() ? PRIMARY_X + 24 : PRIMARY_X;
        }
        if (slot == kind.secondPlantingSlot() || (kind == FacilityKind.HUSBANDRY && slot == HusbandryWork.SECOND_ANIMAL)) {
            return MIDDLE_SUPPLY_X;
        }
        if (kind == FacilityKind.MINE && slot >= MineSettings.FIRST_MACHINE_SLOT) {
            return MIDDLE_SUPPLY_X + (slot - MineSettings.FIRST_MACHINE_SLOT - 1) * 24;
        }
        return RIGHT_SUPPLY_X;
    }
}
