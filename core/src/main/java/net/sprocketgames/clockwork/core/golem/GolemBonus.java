package net.sprocketgames.clockwork.core.golem;

import java.util.Locale;
import net.minecraft.network.chat.Component;

public enum GolemBonus {
    EXTRA_YIELD, TOOL_SAVING, GREASE_SAVING, WEAR_SAVING, WALK_SPEED, CARGO, WORK_SPEED, GROWTH_SPEED, GROWTH_START, LOADED_SPEED,
    FUEL_SAVING, FEED_SAVING;

    public record Amount(GolemBonus effect, int value) {
        public int forEffect(GolemBonus requested) {
            return effect == requested ? value : 0;
        }

        public Component description() {
            return Component.translatable("clockwork_core.golem.bonus." + effect.name().toLowerCase(Locale.ROOT), value);
        }
    }
}
