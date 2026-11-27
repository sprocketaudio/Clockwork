package net.sprocketgames.clockwork.colonies;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.sprocketgames.clockwork.colonies.ColoniesData.Facility;
import net.sprocketgames.clockwork.core.golem.WorkerActivity.Diagnostic;
import org.jspecify.annotations.Nullable;

final class WorkplaceDiagnostics {
    private WorkplaceDiagnostics() {}

    static Diagnostic state(Enum<?> state, @Nullable Facility destination) {
        return state(state.name().toLowerCase(Locale.ROOT), destination);
    }

    static Diagnostic state(String state, @Nullable Facility destination) {
        return new Diagnostic(Component.translatable("clockwork_colonies.diagnostic.state." + state),
                destination == null ? null : location(destination));
    }

    static List<Component> colony(ServerLevel level, UUID settlement) {
        var data = ColoniesData.get(level);
        var facilities = new ArrayList<>(data.producers(settlement));
        facilities.addAll(data.warehouses(settlement));
        facilities.addAll(data.repairStations(settlement));
        return facilities.stream().filter(facility -> facility.plot() != null).map(facility ->
                (Component) Component.translatable("clockwork_colonies.diagnostic.workplace", location(facility),
                        facility.level(), Component.translatable("clockwork_colonies.diagnostic.site." + siteStatus(level, facility))))
                .toList();
    }

    private static String siteStatus(ServerLevel level, Facility facility) {
        if (!ProducerWork.loaded(level, facility)) return "unloaded";
        if (!ProducerWork.available(level, facility)) return "unavailable";
        var marker = FacilityMarker.at(level, facility);
        if (marker != null && marker.active()) return "active";
        if (facility.kind().produces() && facility.worker() == null) return "unstaffed";
        return "idle";
    }

    private static Component location(Facility facility) {
        var plot = facility.plot();
        if (plot == null) return facility.displayName();
        var pos = plot.origin();
        return Component.translatable("clockwork_colonies.diagnostic.location", facility.displayName(),
                pos.getX(), pos.getY(), pos.getZ(), plot.dimension().toString());
    }
}
