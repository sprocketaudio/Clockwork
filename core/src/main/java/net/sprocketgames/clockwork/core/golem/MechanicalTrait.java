package net.sprocketgames.clockwork.core.golem;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;
import net.minecraft.network.chat.Component;
import net.minecraft.util.StringRepresentable;

public enum MechanicalTrait implements StringRepresentable {
    PRECISE_GEARS(GolemBonus.EXTRA_YIELD, 10, 100),
    EFFICIENT_MECHANISMS(GolemBonus.TOOL_SAVING, 10, 50),
    SMOOTH_GEARS(GolemBonus.GREASE_SAVING, 20, 75),
    HARDY_CONSTRUCTION(GolemBonus.WEAR_SAVING, 20, 75),
    NIMBLE_MECHANISMS(GolemBonus.WALK_SPEED, 10, 50),
    REINFORCED_CHASSIS(GolemBonus.CARGO, 4, 4);

    static final List<MechanicalTrait> ALL = List.of(values());
    final GolemBonus effect;
    final int defaultValue;
    final int maximum;

    MechanicalTrait(GolemBonus effect, int defaultValue, int maximum) {
        this.effect = effect;
        this.defaultValue = defaultValue;
        this.maximum = maximum;
    }

    public static MechanicalTrait forIdentity(UUID id) {
        var roll = UUID.nameUUIDFromBytes(("clockwork.mechanical_trait:" + id).getBytes(StandardCharsets.UTF_8));
        return ALL.get(Math.floorMod(roll.hashCode(), ALL.size()));
    }

    static MechanicalTrait read(String name) {
        return ALL.stream().filter(trait -> Objects.equals(trait.getSerializedName(), name)).findFirst().orElse(null);
    }

    public int bonus(GolemBonus requested) {
        return effect == requested ? GolemProgressionSettings.traitValue(this) : 0;
    }

    public Component label() {
        return Component.translatable("clockwork_core.golem.trait." + getSerializedName());
    }

    public List<Component> tooltip() {
        return List.of(label(), Component.translatable("clockwork_core.golem.trait." + getSerializedName() + ".flavour"),
                Component.translatable("clockwork_core.golem.trait.effect",
                        new GolemBonus.Amount(effect, GolemProgressionSettings.traitValue(this)).description()));
    }

    @Override
    public String getSerializedName() {
        return name().toLowerCase(Locale.ROOT);
    }
}
