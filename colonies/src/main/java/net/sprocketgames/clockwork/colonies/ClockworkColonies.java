package net.sprocketgames.clockwork.colonies;

import net.sprocketgames.clockwork.core.golem.WorkerActivity;
import net.sprocketgames.clockwork.core.townhall.TownHallAdvancement;
import net.minecraft.resources.Identifier;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

@Mod(ClockworkColonies.MOD_ID)
public final class ClockworkColonies {
    public static final String MOD_ID = "clockwork_colonies";
    static final String WORKPLACE_DATA = "clockwork/workplaces/";

    public ClockworkColonies(IEventBus modBus, ModContainer container) {
        DiscoveryFeature.register(modBus);
        RepairStock.register(container);
        TradeSettings.register(container);
        net.sprocketgames.clockwork.core.townhall.TownHallExpansion.register(
                (storage, colony) -> ColoniesData.get(storage).trade(colony).expansion());
        net.sprocketgames.clockwork.core.townhall.TownHallOptions.registerExtension(new ColonyTradeOptions());
        ColoniesContent.register(modBus);
        WorkerActivity.Extension.register(new ProducerWork());
        ColonyMastery.register();
        TownHallAdvancement.register(ColonyMilestones::check);
        modBus.addListener(ClockworkColonies::registerPayloads);
        NeoForge.EVENT_BUS.addListener(MineCatalog::addReloadListener);
        NeoForge.EVENT_BUS.addListener(ForgeCatalog::addReloadListener);
        NeoForge.EVENT_BUS.addListener(HusbandryCatalog::register);
        NeoForge.EVENT_BUS.addListener(MineCatalog::sync);
        NeoForge.EVENT_BUS.addListener(TradeCatalog::register);
    }

    private static void registerPayloads(RegisterPayloadHandlersEvent event) {
        var registrar = event.registrar("20");
        registrar.playToClient(FacilityName.Update.TYPE, FacilityName.Update.CODEC);
        registrar.playToClient(TradeMenu.Update.TYPE, TradeMenu.Update.CODEC);
        registrar.playToServer(TradeMenu.Select.TYPE, TradeMenu.Select.CODEC, (packet, context) -> {
            var player = context.player();
            if (player.containerMenu instanceof TradeMenu menu && menu.containerId == packet.menuId()) {
                menu.select(player, packet.slot(), packet.item());
            }
        });
        registrar.playToClient(RepairStationMenu.ProgressUpdate.TYPE, RepairStationMenu.ProgressUpdate.CODEC);
        registrar.playToClient(WarehouseView.Update.TYPE, WarehouseView.Update.CODEC);
        registrar.playToServer(WarehouseView.Change.TYPE, WarehouseView.Change.CODEC, (packet, context) -> {
            var player = context.player();
            if (player.containerMenu instanceof WarehouseMenu menu && menu.containerId == packet.menuId()) {
                menu.change(player, packet.revision(), packet.position(), packet.worker());
            }
        });
        registrar.playToClient(WorkplaceView.Update.TYPE, WorkplaceView.Update.STREAM_CODEC);
        registrar.playToClient(GoodsView.Update.TYPE, GoodsView.Update.CODEC);
        registrar.playToServer(GoodsView.Take.TYPE, GoodsView.Take.CODEC, (packet, context) -> {
            var player = context.player();
            if (player.containerMenu instanceof WorkplaceMenu menu && menu.containerId == packet.menuId()) {
                menu.takeGoods(player, packet.revision(), packet.stack());
            }
        });
        registrar.playToClient(MineCatalog.Sync.TYPE, MineCatalog.Sync.CODEC);
        registrar.playToServer(WorkplaceView.SelectFocus.TYPE, WorkplaceView.SelectFocus.CODEC, (packet, context) -> {
            var player = context.player();
            if (player.containerMenu instanceof WorkplaceMenu menu && menu.containerId == packet.menuId()) {
                menu.selectFocus(player, packet.revision(), packet.item());
            }
        });
        registrar.playToServer(WorkplaceView.AssignWorker.TYPE, WorkplaceView.AssignWorker.CODEC, (packet, context) -> {
            var player = context.player();
            if (player.containerMenu instanceof WorkplaceMenu menu && menu.containerId == packet.menuId()) {
                menu.assignWorker(player, packet.revision(), packet.worker());
            }
        });
    }

    public static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath(MOD_ID, path);
    }
}
