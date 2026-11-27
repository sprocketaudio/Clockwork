package net.sprocketgames.clockwork.core.animal;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.rabbit.Rabbit;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import net.sprocketgames.clockwork.core.ClockworkCore;
import org.jspecify.annotations.Nullable;

public record AnimalData(Identifier species, CompoundTag properties, Optional<Component> name) {
    public static final TagKey<EntityType<?>> CAPTURABLE = TagKey.create(Registries.ENTITY_TYPE,
            Identifier.fromNamespaceAndPath(ClockworkCore.MOD_ID, "cage_animals"));
    private static final String KEY = "clockwork_animal";
    private static final List<String> APPEARANCE = List.of("Age", "Color", "Sheared", "RabbitType", "variant");
    public static final Codec<AnimalData> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Identifier.CODEC.fieldOf("species").forGetter(AnimalData::species),
            CompoundTag.CODEC.fieldOf("properties").forGetter(AnimalData::properties),
            ComponentSerialization.CODEC.optionalFieldOf("name").forGetter(AnimalData::name)
    ).apply(instance, AnimalData::new));

    public static boolean canCapture(Animal animal) {
        return animal.is(CAPTURABLE) && !(animal instanceof Rabbit rabbit && rabbit.getVariant() == Rabbit.Variant.EVIL)
                && animal.isAlive() && !animal.isPassenger() && !animal.isVehicle() && !animal.isLeashed()
                && !(animal instanceof TamableAnimal pet && pet.isTame());
    }

    public static AnimalData capture(Animal animal) {
        var output = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, animal.registryAccess());
        animal.saveWithoutId(output);
        return new AnimalData(BuiltInRegistries.ENTITY_TYPE.getKey(animal.getType()), appearance(output.buildResult()),
                Optional.ofNullable(animal.getCustomName()));
    }

    public static @Nullable AnimalData read(ItemStack stack) {
        var custom = stack.get(DataComponents.CUSTOM_DATA);
        return custom == null ? null : custom.copyTag().read(KEY, CODEC).orElse(null);
    }

    public ItemStack store(ItemStack stack) {
        var tag = new CompoundTag();
        tag.store(KEY, CODEC, this);
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
        return stack;
    }

    public Component speciesName() {
        return BuiltInRegistries.ENTITY_TYPE.getOptional(species)
                .map(EntityType::getDescription).orElseGet(() -> Component.literal(species.toString()));
    }

    public Optional<Component> variantName() {
        if (properties.contains("Color")) {
            return Optional.of(Component.translatable("color.minecraft." + woolColor().getSerializedName()));
        }
        if (properties.contains("RabbitType")) {
            var variant = Rabbit.Variant.byId(properties.getIntOr("RabbitType", 0));
            return Optional.of(Component.translatable("clockwork_core.animal.rabbit." + variant.getSerializedName()));
        }
        return properties.getString("variant").flatMap(value -> Optional.ofNullable(Identifier.tryParse(value)))
                .map(id -> Component.translatableWithFallback(id.toLanguageKey("variant"), id.getPath().replace('_', ' ')));
    }

    public DyeColor woolColor() {
        return DyeColor.byId(properties.getIntOr("Color", 0));
    }

    /** Creates an untracked render model. It is never added to a level. */
    public @Nullable Animal renderModel(Level level) {
        var type = BuiltInRegistries.ENTITY_TYPE.getOptional(species).orElse(null);
        if (type == null || !(type.create(level, EntitySpawnReason.LOAD) instanceof Animal animal)) {
            return null;
        }
        animal.load(TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), appearance(properties)));
        // Age is not synchronized by load on a client-only model.
        animal.setBaby(properties.getIntOr("Age", 0) < 0);
        return animal;
    }

    private static CompoundTag appearance(CompoundTag source) {
        var result = new CompoundTag();
        for (var key : APPEARANCE) {
            var value = source.get(key);
            if (value != null) {
                result.put(key, value.copy());
            }
        }
        return result;
    }
}
