
package net.sprocketgames.clockwork.core.townhall;

import java.util.UUID;
import net.minecraft.world.level.storage.SavedDataStorage;

/** Additional territory and admission capacity supplied by a gameplay extension. */
public record TownHallExpansion(int territory, int workers) {
    static final TownHallExpansion NONE = new TownHallExpansion(0, 0);
    private static Source source = (storage, id) -> NONE;

    public static void register(Source extension) {
        source = extension;
    }

    static TownHallExpansion get(SavedDataStorage storage, UUID colony) {
        return source.get(storage, colony);
    }

    @FunctionalInterface
    public interface Source {
        TownHallExpansion get(SavedDataStorage storage, UUID colony);
    }
}
