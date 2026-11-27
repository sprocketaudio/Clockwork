package net.sprocketgames.clockwork.core.golem;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

@FunctionalInterface
public interface WorkerActivity {
    void tick(ServerLevel level, MiniatureGolem worker);

    default void suspend(ServerLevel level, MiniatureGolem worker) {}

    default void retire(ServerLevel level, MiniatureGolem worker) {
        unregister(level, worker.getUUID());
    }

    default void unregister(ServerLevel level, UUID worker) {
    }

    default Optional<Workplace> workplace(ServerLevel level, MiniatureGolem worker) {
        return Optional.empty();
    }

    default Optional<Cargo> cargo(ServerLevel level, GolemRecords.Entry golem, @Nullable MiniatureGolem living) {
        return Optional.empty();
    }

    default @Nullable Diagnostic diagnostic(ServerLevel level, MiniatureGolem worker) {
        return null;
    }

    default List<Component> colonyWorkplaces(ServerLevel level, UUID settlement) {
        return List.of();
    }

    record Diagnostic(Component state, @Nullable Component destination, int batchProgress, @Nullable Component lastSkip) {
        public Diagnostic(Component state, @Nullable Component destination, int batchProgress) {
            this(state, destination, batchProgress, null);
        }

        public Diagnostic(Component state, @Nullable Component destination) {
            this(state, destination, -1, null);
        }
    }

    interface Cargo {
        int slots();
        int slotLimit();
        int capacity();
        int count();
        List<ItemStack> items();
        boolean mayEdit(ServerPlayer player);
        void update(List<ItemStack> items, int replacedSlot);
    }

    default InteractionResult service(ServerPlayer player, MiniatureGolem worker, InteractionHand hand) {
        return InteractionResult.PASS;
    }

    default boolean isServiceItem(ItemStack item) {
        return false;
    }

    record Workplace(Component name, Identifier skill, Component role, @Nullable BlockPos location) {
        public Workplace(Component name, Identifier skill) {
            this(name, skill, name, null);
        }

        public Workplace(Component name, Identifier skill, Component role) {
            this(name, skill, role, null);
        }
    }

    final class Extension {
        private static WorkerActivity activity = (level, worker) -> {};

        private Extension() {
        }

        public static void register(WorkerActivity behavior) {
            activity = behavior;
        }

        static void tick(ServerLevel level, MiniatureGolem worker) {
            activity.tick(level, worker);
        }

        static void suspend(ServerLevel level, MiniatureGolem worker) { activity.suspend(level, worker); }

        static void retire(ServerLevel level, MiniatureGolem worker) {
            activity.retire(level, worker);
        }

        static void unregister(ServerLevel level, UUID worker) {
            activity.unregister(level, worker);
        }

        static Optional<Workplace> workplace(ServerLevel level, MiniatureGolem worker) {
            return activity.workplace(level, worker);
        }

        static Optional<Cargo> cargo(ServerLevel level, GolemRecords.Entry golem, @Nullable MiniatureGolem living) {
            return activity.cargo(level, golem, living);
        }

        static InteractionResult service(ServerPlayer player, MiniatureGolem worker, InteractionHand hand) {
            return activity.service(player, worker, hand);
        }

        public static List<Component> colonyWorkplaces(ServerLevel level, UUID settlement) {
            return activity.colonyWorkplaces(level, settlement);
        }

        static @Nullable Diagnostic diagnostic(ServerLevel level, MiniatureGolem worker) {
            return activity.diagnostic(level, worker);
        }

        static boolean isServiceItem(ItemStack item) {
            return activity.isServiceItem(item);
        }
    }
}
