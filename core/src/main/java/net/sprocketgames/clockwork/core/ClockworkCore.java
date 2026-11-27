package net.sprocketgames.clockwork.core;

import net.sprocketgames.clockwork.core.golem.MaintenanceSettings;
import net.sprocketgames.clockwork.core.advancement.ColonyEventTrigger;
import net.sprocketgames.clockwork.core.building.PlacementPreviewQuery;
import net.sprocketgames.clockwork.core.golem.GolemProgressionSettings;
import net.sprocketgames.clockwork.core.menu.MenuRename;
import net.sprocketgames.clockwork.core.oxidation.WaterBottleOxidation;
import net.sprocketgames.clockwork.core.townhall.TownHallProtection;
import net.sprocketgames.clockwork.core.townhall.TownHallAdvancement;
import net.sprocketgames.clockwork.core.townhall.TownHallFence;
import net.sprocketgames.clockwork.core.townhall.TownHallSettings;
import net.sprocketgames.clockwork.core.trail.GolemTrails;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.ModContainer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;

@Mod(ClockworkCore.MOD_ID)
public final class ClockworkCore {
    public static final String MOD_ID = "clockwork_core";

    public ClockworkCore(IEventBus modBus, ModContainer container) {
        MaintenanceSettings.register(container);
        GolemProgressionSettings.register(container);
        TownHallSettings.register(container);
        CoreContent.register(modBus);
        GolemTrails.register(modBus);
        TownHallFence.register(modBus);
        ColonyEventTrigger.register(modBus);
        modBus.addListener(MenuRename::register);
        modBus.addListener(net.sprocketgames.clockwork.core.townhall.TownHallOptions::registerPayloads);
        modBus.addListener(PlacementPreviewQuery::register);
        NeoForge.EVENT_BUS.register(WaterBottleOxidation.class);
        NeoForge.EVENT_BUS.register(TownHallProtection.class);
        NeoForge.EVENT_BUS.addListener(ClockworkCommands::register);
        NeoForge.EVENT_BUS.addListener(GolemDiagnostics::tick);
        NeoForge.EVENT_BUS.addListener(GolemDiagnostics::clear);
        NeoForge.EVENT_BUS.addListener(TownHallAdvancement::tick);
    }
}
