# Clockwork

Clockwork targets Minecraft 26.1.2 and NeoForge 26.1.2.129. The build produces two mods.

- **Clockwork Core** (`clockwork_core`) provides the Town Hall, the Shrinking Machine, and the miniature golem lifecycle. A water bottle advances unwaxed copper blocks and copper golems one stage, with a splash on success. Survival gets an empty bottle back and Creative keeps the water bottle.
- **Clockwork Colonies** (`clockwork_colonies`) is the settlement gameplay extension. It requires the matching version of Core and includes the Mine and Warehouse appearance templates.

## Build and test

Use JDK 25 and the Gradle wrapper. Minecraft 26.1.2 uses Mojang's unobfuscated names.

```powershell
.\gradlew.bat build
.\gradlew.bat :core:runGameTestServer
.\gradlew.bat :core:runCompactTerritoryTest
```

On Linux or macOS, use `sh ./gradlew` in place of `.\gradlew.bat`. The JARs are in `core/build/libs/` and `colonies/build/libs/`. The GameTest server loads both JARs in a disposable world in `core/build/game-test/`. It uses larger plots for the logistics fixtures. The separate compact territory run checks the default sizes in `core/build/compact-territory-test/`.

Two optional server checks load FTB Teams and FTB Library in a separate test directory. Run `:core:runPartyAwardAcceptance` to check advancement credit for the player, an online party member and an outsider. Run `:core:runColonyAcceptance` to exercise three working colonies, Warehouse extraction with vanilla hoppers, and server tick timing.

The Level 1 Town Hall source template is `clockwork_core:town_hall/level_1`. It contains the centered bell, polished tuff, and leaf litter within the original 15×15 plot. The surrounding terrain shows through the landscaping. Captured copper uses waxed states to keep its finish in full-size test placements.

## First colony playtest

1. Place a Town Hall on a clear, level 2×2 area. The usable territory grows from 9×9 to 12×12 to 15×15. Level 1 starts with four worker slots and reserves the full 15×15 territory. Its Level 3 upgrade needs a clear 3×2 plot.
2. Use a fully oxidized vanilla copper golem statue on the Shrinking Machine to get a portable miniature statue.
3. Set the miniature down and scrape it with an axe. Reviving it in your territory registers it. A recovered statue can be inspected outside your territory. Workers waiting for colony capacity spin in place. Right-click it to read its profile.
4. A registered golem keeps its slot when it freezes. Mining the frozen miniature frees the slot and returns its portable statue.

## Mine and Warehouse playtest

1. Place a Mine and Warehouse inside your Town Hall territory with room to walk in front of their entrances. Both buildings use the captured copper designs.
2. Supply a pickaxe and assign an available golem in the Mine interface. The pickaxe and optional TNT have their own slots. TNT speeds up mining.
3. The miner collects several production cycles into a load. A hauler can take it to the Warehouse, or the miner can deliver it. The pickaxe checks for one point of wear every five completed cycles, and Mining skill can increase the yield. If delivery is blocked or storage is full, the miner returns to the Mine with the load and retries.
4. Right-click the Warehouse to open its 27 slots. Hoppers and pipes can insert and extract items. Lock a slot to reserve its item for players and golems. If the slot is empty when you lock it, the first item it receives sets the filter. Automation can refill the slot, and the filter stays when the last item is taken. Mining the Warehouse packs it for relocation with its inventory.

## Mining equipment and upgrades

The Mine starts with one equipment slot and can always access coal and raw copper. Any of the three machines fits that first slot. Level 2 adds a second slot, and Level 3 adds a third. Installed machines add their outputs to the same pool. The supplied pickaxe must still be suitable for the material.

- **Rotary Borer** adds raw iron and raw gold.
- **Percussion Drill** adds redstone dust, lapis lazuli, and amethyst shards.
- **Precision Core Drill** adds diamonds and emeralds.

Left-click a material under **Outputs** to focus on it. Right-click that material to clear its selection. With no focus selected, the Mine produces a weighted mix. Each Mine level adds one available focus position. In JEI, press R on a material and select **Clockwork Mining** to see its source.

When the Mine's XP bar fills, hold the Building Upgrade Kit for the next level and right-click the Mine. Hover over the bar to check progress.

### Crafting costs

These recipes use a standard crafting table. Each craft produces one item. JEI shows the shaped patterns.

- **Gear Assembly** takes 4 copper ingots and 1 iron nugget.
- **Reinforced Housing** takes 4 copper ingots, 4 iron nuggets, and 1 polished tuff.
- **Drive Shaft** takes 2 iron ingots and 1 copper ingot.
- **Mechanical Piston** takes 1 Gear Assembly, 1 iron ingot, 1 piston, and 1 redstone dust.
- **Rotary Borer** takes 1 Gear Assembly, 1 Reinforced Housing, 1 Drive Shaft, and 2 iron ingots.
- **Percussion Drill** takes 1 Gear Assembly, 1 Reinforced Housing, 1 Mechanical Piston, 1 anvil, and 1 blaze rod.
- **Precision Core Drill** takes 1 Gear Assembly, 1 Reinforced Housing, 1 Drive Shaft, and 2 diamonds.

## Data packs

Core uses Minecraft's standard folders under `data/clockwork_core/` for the cage animal tag, Town Hall upgrade tags and structures, and recipes such as the Cage and Shrinking Machine. The shared building, component and upgrade recipes from Core also appear under `data/clockwork_colonies/recipe/`, alongside the Colonies recipes.

Colonies' custom settings live under `data/<namespace>/clockwork/workplaces/`. Its bundled defaults use the `clockwork_colonies` namespace. Minecraft recipes, tags, advancements, structures and world generation use their standard folders.

### Mine outputs

Place mining definitions in `data/<namespace>/clockwork/workplaces/mine/outputs/<name>.json`. Each file has a `machine` item ID and an `outputs` list. An output has an `item` ID, an optional integer `weight` from 1 to 64, and an optional `requires_tool_for` block ID that uses the block's normal tool requirement. The starter file is `data/clockwork_colonies/clockwork/workplaces/mine/outputs/basic.json` and omits the machine field. Add your own files to extend a machine or give another item a machinery role. Replace a built-in file at its original path to change or remove entries. If multiple active definitions supply an item, it appears once and uses the highest active weight.

Use NeoForge load conditions for definitions that depend on an optional mod.

### Adding Quarry outputs

Add a file in `data/<namespace>/clockwork/workplaces/quarry/outputs/<name>.json`.

```json
{
  "outputs": [{"item": "examplemod:limestone"}]
}
```

Mixed production works through the list in order and skips materials the current pickaxe cannot harvest. A block item uses its own tool requirement. Add `requires_tool_for` to use another block's requirement and digging particles, as the default list does for cobblestone. The built-in outputs come first. Replace `data/clockwork_colonies/clockwork/workplaces/quarry/outputs/default.json` to change or remove them. The Quarry menu and JEI use the loaded list.

### Adding crops, trees, Forge materials and animals

Put crops in `data/<namespace>/clockwork/workplaces/farm/crops/` and trees in `data/<namespace>/clockwork/workplaces/lumberyard/trees/`. The Farm needs a hoe and the Lumberyard needs an axe. The tool checks for one point of wear every five completed harvests. The counter stays with the tool. Efficient Mechanisms can skip scheduled wear, and vanilla enchantments such as Unbreaking still apply. Enter the seed or sapling as `input` and list the harvest items in `outputs`. Each output can have a relative `weight`, which defaults to 1. Clockwork finds the block associated with the planting item. For example, wheat seeds use the wheat crop automatically.

```json
{
  "input": "examplemod:tomato_seeds",
  "outputs": [{"item": "examplemod:tomato"}]
}
```

Add `tree` with `log` and `leaves` for a Lumberyard entry.

```json
{
  "input": "examplemod:plum_sapling",
  "tree": {"log": "examplemod:plum_log", "leaves": "examplemod:plum_leaves"},
  "outputs": [{"item": "examplemod:plum_log", "weight": 4}, {"item": "examplemod:plum"}]
}
```

For items that plant through custom code, set `plant` to the crop or sapling block ID. Crops with an integer `age` property show growth stages. The Lumberyard builds a miniature canopy from the supplied blocks. Use one definition per input. To change a built-in crop or tree, replace its definition at the original path in the `clockwork_colonies` namespace. The workplace and JEI read their growing outputs from the loaded definitions.

- **Forge:** Add `data/<namespace>/clockwork/workplaces/forge/processing/<name>.json` with an `input` item ID and a `recipe` ID for a matching smelting or blasting recipe. The Forge uses the recipe's output. Inputs in the common ores or raw materials tag receive the level-based yield bonus automatically.
- **Animals:** Add the entity ID to `data/clockwork_core/tags/entity_type/cage_animals.json`. For the Animal Pen, add a file in `data/<namespace>/clockwork/workplaces/animal_pen/animals/` containing the `entity` ID and its `outputs` list. For example, `{"entity": "examplemod:alpaca", "outputs": [{"item": "examplemod:fleece"}]}`. The cage supports Minecraft `Animal` entities and uses their registered renderer. Custom appearance fields specific to a mod may require dedicated support.

### Workplace boosts and upgrades

Tune TNT, bone meal, Animal Feed and Blaze Powder in `data/clockwork_colonies/clockwork/workplaces/settings/production.json`. Each has a `speed_percent` bonus. TNT, bone meal and Animal Feed also have `active_ticks` per item. Blaze Powder applies to one Forge batch. Bone meal adds growth progress and leaves harvest work at its normal speed.

Workplace XP thresholds live in `data/clockwork_colonies/clockwork/workplaces/upgrades/`, with one file per workplace. Town Hall territory, golem skills and maintenance, and Repair Station stock capacity use their respective server config files.

Trade prices live in `data/<item_namespace>/clockwork/trade/values/<item_path>.json`. For example, a file named `data/minecraft/clockwork/trade/values/diamond.json` with `{ "credits": 8 }` sets the value of each diamond. Items must be defined as workplace products to appear in Trade. Unpriced products are worth one credit. Unpriced Forge outputs are worth one credit more than the highest base price of their configured inputs. A price of zero disables trading that item.

The Colonies server config `clockwork-trade-server.toml` sets the maximum territory side length and admitted worker count for Trade expansions. The defaults are 27 blocks and 24 workers. These limits apply to future purchases.

### Settlement salvage

Generated buildings use the loot tables in `data/clockwork_colonies/loot_table/salvage/`. Each building has its own table for the materials it can yield when dismantled.

Run `/reload` after changing data packs.

## Admin commands

- `/clockwork colony info [player]` lists the Town Hall, territory, population, current golems and placed workplaces.
- `/clockwork golems [player]` lists golem statuses and locations, including recent deaths and statue pickups. It works after the Town Hall is removed.
- `/clockwork golem inspect` inspects the miniature golem or statue you are looking at. For a living golem it shows its assignment, current behavior, destination, path, cargo and any reported warning.
- `/clockwork debug` traces the living golem you are looking at for 30 seconds. Run it again or use `/clockwork debug off` to stop. Only the admin who started the trace sees changes.

The commands require admin permissions. Omit the player name to inspect your colony. Use an online player's name to inspect their colony or to use the colony and golem lists from the server console.
