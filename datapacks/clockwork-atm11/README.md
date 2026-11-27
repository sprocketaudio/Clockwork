# Clockwork: ATM11 compatibility

This optional datapack adds workplace definitions for All the Mods 11 0.15.0-beta on Minecraft 26.1.2. It requires Clockwork: Core and Clockwork: Colonies 1.0-RC2.

- The Mine unlocks modded metals, minerals and gems through its existing machinery and tool requirements. The Forge uses AllTheOres smelting recipes for ten raw metals.
- The Farm grows crops from Croptopia and Productive Farming. The Lumberyard handles trees from Regions Unexplored, Productive Trees, Twilight Forest, Aether II and Ars Magica Legacy, plus Croptopia fruit trees.
- Cages and the Animal Pen support selected passive animals from Living Things and Twilight Forest.

The complete Mine output lists are under `data/clockwork_colonies/clockwork/workplaces/mine/outputs/`. Edit those files to add, move or remove outputs. The lists include vanilla materials and use items from AllTheOres, Ars Magica Legacy and Silent's Gems.

Allthemodium, Vibranium and Unobtainium still follow ATM11's own progression.

Package the contents of this directory with `pack.mcmeta` at the ZIP root and add it to a world's `datapacks` directory. For profile-wide installation in ATM11, copy the contents of `data/` into `kubegroovy/data/` instead. Use one installation method per profile to avoid loading the same definitions twice.
