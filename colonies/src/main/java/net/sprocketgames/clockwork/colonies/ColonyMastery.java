package net.sprocketgames.clockwork.colonies;

import java.util.Locale;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.sprocketgames.clockwork.core.golem.GolemBonus;
import net.sprocketgames.clockwork.core.golem.ProfessionSkill;

enum ColonyMastery {
    PROSPECTOR(FacilityKind.MINE.skillId(), GolemBonus.WORK_SPEED, 20),
    SURE_STRIKE(FacilityKind.QUARRY.skillId(), GolemBonus.WORK_SPEED, 20),
    GREEN_THUMB(FacilityKind.FARM.skillId(), GolemBonus.GROWTH_START, 2),
    TIMBERWISE(FacilityKind.LUMBERYARD.skillId(), GolemBonus.GROWTH_SPEED, 20),
    SWIFT_COURIER(HaulerWork.SKILL, GolemBonus.LOADED_SPEED, 20),
    MASTER_METALLURGIST(FacilityKind.FORGE.skillId(), GolemBonus.FUEL_SAVING, 20),
    GENTLE_HANDLER(FacilityKind.HUSBANDRY.skillId(), GolemBonus.FEED_SAVING, 25);

    private final Identifier skill;
    private final ProfessionSkill.Mastery mastery;

    ColonyMastery(Identifier skill, GolemBonus effect, int value) {
        this.skill = skill;
        var name = Component.translatable("clockwork_colonies.mastery." + name().toLowerCase(Locale.ROOT));
        mastery = new ProfessionSkill.Mastery(name, new GolemBonus.Amount(effect, value));
    }

    static final java.util.List<Identifier> SKILLS = java.util.Arrays.stream(values()).map(profession -> profession.skill).toList();

    static void register() {
        for (var profession : values()) {
            var skill = profession.skill;
            java.util.function.IntFunction<Component> benefit = switch (profession) {
                case SWIFT_COURIER -> level -> Component.translatable("clockwork_colonies.skill.hauling_capacity", HaulerWork.capacity(level));
                case MASTER_METALLURGIST -> level -> Component.translatable("clockwork_colonies.skill.metallurgy_speed", ForgeWork.skillSpeed(level));
                default -> ProfessionSkill::productionBenefit;
            };
            ProfessionSkill.register(skill, Component.translatable(skill.toLanguageKey("skill")), benefit, profession.mastery);
        }
    }
}
