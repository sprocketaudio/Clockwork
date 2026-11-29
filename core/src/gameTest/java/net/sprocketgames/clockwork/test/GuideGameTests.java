package net.sprocketgames.clockwork.test;

import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import net.minecraft.gametest.framework.GameTestHelper;
import net.sprocketgames.clockwork.core.client.gui.GuideTopic;

final class GuideGameTests {
    private GuideGameTests() {}

    static void tips(GameTestHelper test) {
        try (var stream = GuideTopic.class.getResourceAsStream("/assets/clockwork_core/lang/en_us.json")) {
            test.assertTrue(stream != null, "The guide language file is packaged");
            var language = JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8)).getAsJsonObject();
            var available = GuideTopic.class.getDeclaredMethod("available", boolean.class);
            available.setAccessible(true);
            for (boolean colonies : new boolean[] {false, true}) {
                var topics = (List<?>) available.invoke(null, colonies);
                test.assertValueEqual(topics.subList(0, 2), List.of(GuideTopic.START, GuideTopic.TIPS), "Tips are immediately after Getting Started");
            }
            test.assertValueEqual(GuideTopic.forPath("copper_tongs"), GuideTopic.GOLEMS, "Item help keeps its destination");
            test.assertValueEqual(GuideTopic.forPath("mine"), GuideTopic.MINING, "Workplace help keeps its destination");
            test.assertValueEqual(language.get("clockwork_core.guide.tips.title").getAsString(), "Tips & Tricks", "Tips have a translated title");
            for (int index = 1; index <= 11; index++) {
                String key = "clockwork_core.guide.tips.text." + index;
                test.assertTrue(language.has(key + ".heading") && !language.get(key + ".heading").getAsString().isBlank()
                        && language.has(key) && !language.get(key).getAsString().isBlank(),
                        "Tip " + index + " has a translated heading and explanation");
            }
        } catch (IOException | ReflectiveOperationException exception) {
            throw new AssertionError(exception);
        }
        test.succeed();
    }
}
