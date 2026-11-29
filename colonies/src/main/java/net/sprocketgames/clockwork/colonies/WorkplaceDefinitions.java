package net.sprocketgames.clockwork.colonies;

import com.google.gson.JsonElement;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.mojang.logging.LogUtils;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DynamicOps;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Predicate;
import net.minecraft.resources.FileToIdConverter;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.neoforged.neoforge.common.conditions.ConditionalOps;

final class WorkplaceDefinitions {
    private WorkplaceDefinitions() {}

    static <T> Map<Identifier, T> load(ResourceManager manager, String category, DynamicOps<JsonElement> ops, Codec<T> codec) {
        return load(manager, category, ops, codec, id -> true);
    }

    static <T> Map<Identifier, T> load(ResourceManager manager, String category, DynamicOps<JsonElement> ops, Codec<T> codec,
                                       Predicate<Identifier> accepts) {
        var files = FileToIdConverter.json(ClockworkColonies.WORKPLACE_DATA + category);
        Map<PackResources, Map<Identifier, Resource>> byPack = new HashMap<>();
        files.listMatchingResourceStacksFromNamespace(manager, ClockworkColonies.MOD_ID).forEach((file, stack) -> {
            var id = files.fileToId(file);
            if (accepts.test(id)) {
                for (var resource : stack) {
                    byPack.computeIfAbsent(resource.source(), ignored -> new TreeMap<>()).put(id, resource);
                }
            }
        });

        var conditionalCodec = ConditionalOps.createConditionalCodec(codec);
        for (var pack : manager.listPacks().toList().reversed()) {
            var resources = byPack.get(pack);
            if (resources == null) continue;
            Map<Identifier, T> definitions = new TreeMap<>();
            resources.forEach((id, resource) -> {
                try (var reader = resource.openAsReader()) {
                    conditionalCodec.parse(ops, JsonParser.parseReader(reader))
                            .ifSuccess(value -> value.ifPresent(definition -> definitions.put(id, definition)))
                            .ifError(error -> LogUtils.getLogger().error("Couldn't parse workplace definition {} from {}: {}",
                                    files.idToFile(id), resource.sourcePackId(), error.message()));
                } catch (IOException | JsonParseException | IllegalArgumentException exception) {
                    LogUtils.getLogger().error("Couldn't read workplace definition {} from {}",
                            files.idToFile(id), resource.sourcePackId(), exception);
                }
            });
            if (!definitions.isEmpty()) return definitions;
        }
        return Map.of();
    }
}
