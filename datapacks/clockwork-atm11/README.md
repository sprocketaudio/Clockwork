# Clockwork: ATM11 compatibility

This datapack is for All the Mods 11 0.15.0-beta on Minecraft 26.1.2 with Clockwork: Core and Clockwork: Colonies 1.0.

- The Mine unlocks modded metals, minerals and gems through its existing machinery and tool requirements. The Forge uses AllTheOres smelting recipes for ten raw metals.
- The Farm grows crops from Croptopia and Productive Farming. The Lumberyard handles trees from Regions Unexplored, Productive Trees, Twilight Forest, Aether II and Ars Magica Legacy, plus Croptopia fruit trees.
- Cages and the Animal Pen support selected passive animals from Living Things and Twilight Forest.

The complete Mine, Farm, Lumberyard, Forge and Animal Pen lists are under `data/clockwork_colonies/clockwork/workplaces/`. They include the built-in Clockwork entries alongside the ATM11 resources. The cage tag under `data/clockwork_core/tags/entity_type/cage_animals.json` includes the original capturable animals and the ATM11 additions.

All four Mine output lists are under `data/clockwork_colonies/clockwork/workplaces/mine/outputs/`. Each list includes its vanilla and ATM11 outputs together. Edit the lists directly to add, move or remove materials.

The Mine leaves Nether carnelian and citrine and meteorite moonstone to their original sources. Allthemodium, Vibranium and Unobtainium still follow ATM11's own progression. The Forge processes raw uranium, iridium and platinum that you bring to it.

Package the contents of this directory with `pack.mcmeta` at the ZIP root and add it to a world's `datapacks` directory. Enable the ZIP after the Clockwork mod data so its workplace lists take priority. For profile-wide installation in ATM11, copy the contents of `data/` into `kubegroovy/data/` instead. Use one installation method per profile.
