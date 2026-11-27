package net.sprocketgames.clockwork.colonies;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.sprocketgames.clockwork.core.StatusMessage;

final class WorkplaceUpgrades {
    private WorkplaceUpgrades() {
    }

    static InteractionResult install(ServerPlayer player, ColoniesData.Facility facility, ItemStack kit, int targetLevel, Thresholds thresholds) {
        int level = facility.level();
        if (level >= WorkplaceProgress.MAX_LEVEL) {
            return refuse(player, "maximum");
        }
        if (targetLevel != level + 1) {
            return refuse(player, "wrong_level", level + 1);
        }
        var progress = thresholds.view(facility.progress());
        if (!progress.isReady()) {
            return refuse(player, "needs_xp", progress.nextThreshold() - progress.experience(), targetLevel);
        }
        facility.progress().changeLevel(targetLevel);
        kit.consume(1, player);
        StatusMessage.show(player, message("installed", facility.displayName(), targetLevel));
        return InteractionResult.SUCCESS_SERVER;
    }

    static InteractionResult refuse(ServerPlayer player, String key, Object... args) {
        StatusMessage.show(player, message(key, args));
        return InteractionResult.FAIL;
    }

    private static Component message(String key, Object... args) {
        return Component.translatable("clockwork_colonies.workplace_upgrade." + key, args);
    }

    record Thresholds(int levelTwo, int levelThree) {
        static final Thresholds STANDARD = new Thresholds(100, 300);
        static final Thresholds INDUSTRIAL = new Thresholds(250, 750);
        static final Thresholds REPAIR_STATION = new Thresholds(5, 15);
        private static final Codec<Integer> XP = Codec.intRange(1, Integer.MAX_VALUE);
        static final Codec<Thresholds> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                XP.fieldOf("level_2").forGetter(Thresholds::levelTwo),
                XP.fieldOf("level_3").forGetter(Thresholds::levelThree)
        ).apply(instance, Thresholds::new));

        int next(int level) {
            return switch (level) {
                case 1 -> levelTwo;
                case 2 -> levelThree;
                default -> 0;
            };
        }

        WorkplaceProgressView view(WorkplaceProgress progress) {
            progress.normalizeExperience(this);
            return new WorkplaceProgressView(progress.level(), progress.experience(), next(progress.level()));
        }
    }
}
