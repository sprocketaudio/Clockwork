package net.sprocketgames.clockwork.colonies.client;

import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.sprocketgames.clockwork.colonies.WorkplaceMenu;

final class WorkplaceScreen extends ProducerScreen {
    WorkplaceScreen(WorkplaceMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
    }

}
