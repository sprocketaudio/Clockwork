package net.sprocketgames.clockwork.colonies.client;

import java.util.ArrayList;
import java.util.List;
import java.util.function.ObjIntConsumer;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.Font;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.util.FormattedCharSequence;
import net.sprocketgames.clockwork.colonies.ColoniesContent;
import net.sprocketgames.clockwork.colonies.FacilityKind;
import net.sprocketgames.clockwork.colonies.RepairStationMenu;
import net.sprocketgames.clockwork.colonies.WorkplaceProgressView;

final class WorkplaceXpTooltip {
    private WorkplaceXpTooltip() {}

    static List<FormattedCharSequence> lines(Font font, FacilityKind kind, WorkplaceProgressView progress) {
        return lines(font, progress, (lines, level) -> addBenefits(lines, kind, level));
    }

    static List<FormattedCharSequence> repairStationLines(Font font, RepairStationMenu menu) {
        return lines(font, menu.progress(), (lines, level) -> {
            lines.add(text("xp_repair_gears", menu.capacity(0, level)));
            lines.add(text("xp_repair_grease", menu.capacity(1, level)));
        });
    }

    private static List<FormattedCharSequence> lines(Font font, WorkplaceProgressView progress,
                                                     ObjIntConsumer<List<Component>> addBenefits) {
        var lines = new ArrayList<Component>();
        if (progress.isMaxLevel()) {
            lines.add(text("xp_max"));
        } else {
            lines.add(text("xp_progress", progress.experience(), progress.nextThreshold()));
            if (progress.isReady()) {
                var kit = progress.level() == 1 ? ColoniesContent.WORKPLACE_UPGRADE_KIT_2 : ColoniesContent.WORKPLACE_UPGRADE_KIT_3;
                lines.add(text("xp_ready", kit.get().getDefaultInstance().getHoverName()));
                lines.add(text("xp_install"));
            } else {
                lines.add(text("xp_locked", progress.level() + 1));
            }
        }
        lines.add(text("xp_current_benefits", progress.level()).withStyle(ChatFormatting.GREEN));
        addBenefits.accept(lines, progress.level());
        if (!progress.isMaxLevel()) {
            int next = progress.level() + 1;
            lines.add(text("xp_next_benefits", next).withStyle(ChatFormatting.GOLD));
            addBenefits.accept(lines, next);
        }
        return lines.stream().flatMap(line -> font.split(line, 210).stream()).toList();
    }

    private static void addBenefits(List<Component> lines, FacilityKind kind, int level) {
        switch (kind) {
            case MINE -> lines.add(text(level == 1 ? "xp_machinery_one" : "xp_machinery_many", level));
            case FARM, LUMBERYARD -> lines.add(text(level == 1 ? "xp_planting_one" : "xp_planting_many"));
            case HUSBANDRY -> lines.add(text(level < 3 ? "xp_animals_one" : "xp_animals_many"));
            case FORGE -> {
                lines.add(text(level == 1 ? "xp_forge_inputs_one" : "xp_forge_inputs_many", level));
                lines.add(text("xp_forge_yield", level));
            }
            case WAREHOUSE -> lines.add(text(level == 1 ? "xp_haulers_one" : "xp_haulers_many", level));
            default -> { }
        }
        if (kind != FacilityKind.WAREHOUSE) {
            lines.add(text(level == 1 ? "xp_focus_one" : "xp_focus_many", level));
        }
    }

    private static MutableComponent text(String key, Object... arguments) {
        return Component.translatable("clockwork_colonies.ui." + key, arguments);
    }
}
