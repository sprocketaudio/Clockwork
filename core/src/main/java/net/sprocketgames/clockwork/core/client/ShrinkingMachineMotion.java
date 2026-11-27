package net.sprocketgames.clockwork.core.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

record ShrinkingMachineMotion(List<Part> hardware, Part input, Part output) {
    private static final String RESOURCE = "/assets/clockwork_core/shrinking_machine.motion.json";
    private static final Vec3 UNIT_SCALE = new Vec3(1, 1, 1);

    static ShrinkingMachineMotion load() {
        try (var stream = Objects.requireNonNull(ShrinkingMachineMotion.class.getResourceAsStream(RESOURCE), RESOURCE);
             var reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
            var clip = JsonParser.parseReader(reader).getAsJsonObject();
            var holds = new LinkedHashMap<String, Float>();
            for (var rule : clip.getAsJsonArray("step_after")) {
                var hold = rule.getAsJsonObject();
                holds.put(hold.get("part").getAsString() + "/" + hold.get("channel").getAsString(),
                        hold.get("time").getAsFloat());
            }
            var parts = new LinkedHashMap<String, Part>();
            var tracks = clip.getAsJsonObject("tracks");
            var sockets = clip.getAsJsonObject("attachments");
            for (var entry : clip.getAsJsonObject("parts").entrySet()) {
                String name = entry.getKey();
                var definition = entry.getValue().getAsJsonObject();
                var track = tracks.has(name) ? tracks.getAsJsonObject(name) : new JsonObject();
                float fit = sockets.has(name) ? sockets.getAsJsonObject(name).get("fit_height_or_max_extent").getAsFloat() : 0;
                parts.put(name, new Part(Identifier.parse(definition.get("model").getAsString()),
                        vector(definition.getAsJsonArray("pivot")), fit,
                        channel(track, "position", Vec3.ZERO, holds, name),
                        channel(track, "rotation", Vec3.ZERO, holds, name),
                        channel(track, "scale", UNIT_SCALE, holds, name)));
            }
            var input = Objects.requireNonNull(parts.remove("input_display"));
            var output = Objects.requireNonNull(parts.remove("output_display"));
            return new ShrinkingMachineMotion(List.copyOf(parts.values()), input, output);
        } catch (IOException error) {
            throw new UncheckedIOException("Could not read Shrinking Machine motion", error);
        }
    }

    private static Channel channel(JsonObject track, String name, Vec3 fallback, Map<String, Float> holds, String part) {
        var keys = new ArrayList<Key>();
        if (track.has(name)) {
            for (var entry : track.getAsJsonArray(name)) {
                var key = entry.getAsJsonArray();
                keys.add(new Key(key.get(0).getAsFloat(), vector(key.get(1).getAsJsonArray())));
            }
        }
        return new Channel(List.copyOf(keys), fallback, holds.getOrDefault(part + "/" + name, -1F));
    }

    private static Vec3 vector(JsonArray value) {
        return new Vec3(value.get(0).getAsDouble(), value.get(1).getAsDouble(), value.get(2).getAsDouble());
    }

    record Part(Identifier model, Vec3 pivot, float fit, Channel translation, Channel rotation, Channel scale) {
        boolean apply(PoseStack pose, float seconds) {
            Vec3 size = scale.sample(seconds);
            if (size.x == 0 || size.y == 0 || size.z == 0) {
                return false;
            }
            Vec3 position = translation.sample(seconds).add(pivot);
            pose.translate(position.x / 16, position.y / 16, position.z / 16);
            Vec3 angle = rotation.sample(seconds);
            if (!angle.equals(Vec3.ZERO)) {
                pose.mulPose(Axis.XP.rotationDegrees((float) angle.x));
                pose.mulPose(Axis.YP.rotationDegrees((float) angle.y));
                pose.mulPose(Axis.ZP.rotationDegrees((float) angle.z));
            }
            pose.scale((float) size.x, (float) size.y, (float) size.z);
            if (fit == 0) {
                pose.translate(-pivot.x / 16, -pivot.y / 16, -pivot.z / 16);
            }
            return true;
        }
    }

    record Key(float seconds, Vec3 value) {}

    record Channel(List<Key> keys, Vec3 fallback, float holdAfter) {
        Vec3 sample(float seconds) {
            if (keys.isEmpty()) {
                return fallback;
            }
            Key from = keys.getFirst();
            if (seconds <= from.seconds()) {
                return from.value();
            }
            for (int i = 1; i < keys.size(); i++) {
                Key to = keys.get(i);
                if (seconds < to.seconds()) {
                    if (from.seconds() == holdAfter) {
                        return from.value();
                    }
                    return from.value().lerp(to.value(), Mth.inverseLerp(seconds, from.seconds(), to.seconds()));
                }
                from = to;
            }
            return from.value();
        }
    }
}
