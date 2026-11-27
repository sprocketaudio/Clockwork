package net.sprocketgames.clockwork.colonies.client;

import net.neoforged.api.distmarker.Dist;
import net.sprocketgames.clockwork.colonies.GoodsView;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;
import net.neoforged.neoforge.client.network.event.RegisterClientPayloadHandlersEvent;
import net.sprocketgames.clockwork.colonies.ClockworkColonies;
import net.sprocketgames.clockwork.colonies.ColoniesContent;
import net.sprocketgames.clockwork.colonies.FacilityKind;
import net.sprocketgames.clockwork.colonies.FacilityName;
import net.sprocketgames.clockwork.colonies.MineCatalog;
import net.sprocketgames.clockwork.colonies.RepairStationMenu;
import net.sprocketgames.clockwork.colonies.TradeMenu;
import net.sprocketgames.clockwork.colonies.WorkplaceMenu;
import net.sprocketgames.clockwork.colonies.WorkplaceView;
import net.sprocketgames.clockwork.colonies.WarehouseMenu;
import net.sprocketgames.clockwork.colonies.WarehouseView;

@EventBusSubscriber(modid = ClockworkColonies.MOD_ID, value = Dist.CLIENT)
public final class ColonyScreens {
    private ColonyScreens() {
    }

    @SubscribeEvent
    public static void register(RegisterMenuScreensEvent event) {
        event.<WorkplaceMenu, AbstractContainerScreen<WorkplaceMenu>>register(ColoniesContent.WORKPLACE_MENU.get(),
                (menu, inventory, title) -> menu.kind() == FacilityKind.MINE
                ? new MineScreen(menu, inventory, title) : new WorkplaceScreen(menu, inventory, title));
        event.register(ColoniesContent.WAREHOUSE_MENU.get(), WarehouseScreen::new);
        event.register(ColoniesContent.REPAIR_STATION_MENU.get(), RepairStationScreen::new);
        event.register(ColoniesContent.TRADE_MENU.get(), TradeScreen::new);
    }

    @SubscribeEvent
    public static void registerPayloads(RegisterClientPayloadHandlersEvent event) {
        event.register(FacilityName.Update.TYPE, (packet, context) -> packet.apply(context.player().containerMenu));
        event.register(TradeMenu.Update.TYPE, (packet, context) -> packet.apply(context.player().containerMenu));
        event.register(RepairStationMenu.ProgressUpdate.TYPE, (packet, context) -> packet.apply(context.player().containerMenu));
        event.register(WarehouseView.Update.TYPE, (packet, context) -> {
            if (context.player().containerMenu instanceof WarehouseMenu menu && menu.containerId == packet.menuId()) {
                menu.accept(packet.view());
            }
        });
        event.register(WorkplaceView.Update.TYPE, (packet, context) -> {
            if (context.player().containerMenu instanceof WorkplaceMenu menu && menu.containerId == packet.menuId()) {
                menu.accept(packet.view());
            }
        });
        event.register(GoodsView.Update.TYPE, (packet, context) -> {
            if (context.player().containerMenu instanceof WorkplaceMenu menu && menu.containerId == packet.menuId()) {
                menu.accept(packet.goods());
            }
        });
        event.register(MineCatalog.Sync.TYPE, (packet, context) -> ClientMining.update(packet));
    }
}
