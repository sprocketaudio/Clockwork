# Clockwork

Clockwork brings miniature copper golems and automated colonies to Minecraft.

The project consists of two mods:

- **[Clockwork: Core](https://www.curseforge.com/minecraft/mc-mods/clockwork-core)** provides miniature copper golems, the Shrinking Machine, Town Halls and shared systems.
- **[Clockwork: Colonies](https://www.curseforge.com/minecraft/mc-mods/clockwork-colonies)** adds automated resource production, workplaces, hauling, warehouses, trading and colony progression.

Colonies requires the matching version of Core.

**Minecraft 26.1.2 | NeoForge 26.1.2.126 or newer**

## In-game guide

Clockwork includes an in-game guide covering its gameplay mechanics, workplaces and progression.

Open **Tips & Tricks**, just after **Getting Started**, for practical advice on golems, workplaces and trading.

Press **Ctrl+G** at any time while playing to open it. You can also hover over a Clockwork item and use the shortcut to open its relevant section.

The keybinding can be changed in Minecraft's Controls settings.

---

# Datapack Customisation

Clockwork supports datapacks for customising resource production, mining weights, crops, trees, animals, Forge recipes, workplace upgrades and trading.

Modpack creators can use these to integrate resources from other mods or rebalance Clockwork without modifying its JAR files.

## Getting started

All of Clockwork's default definitions are included inside the Colonies JAR.

**To customise them:**

1. Open the Clockwork Colonies JAR using an archive tool such as 7-Zip.
2. Navigate to `data/clockwork_colonies/clockwork/`.
3. Copy the definitions you want to customise into a datapack.
4. Edit the JSON files to change, remove or add content.
5. Install the datapack in your world and run `/reload`.

**Each category uses the complete collection from the highest-priority enabled datapack that supplies valid, active definitions for it.** Categories without a replacement use the bundled definitions.

For example, if you want to change the Mine's available resources, copy its mining definitions, edit the output lists and include the complete revised set in your datapack.

The same principle applies to crops, trees, animals and other supported production categories.

If you're adding modded content, keep the existing vanilla entries you still want available.

## Datapack structure

Create a folder inside your world's `datapacks` directory:

```text
world/
└── datapacks/
    └── clockwork-custom/
        ├── pack.mcmeta
        └── data/
            └── clockwork_colonies/
                └── clockwork/
                    └── workplaces/
                        ├── mine/
                        ├── quarry/
                        ├── farm/
                        ├── lumberyard/
                        ├── forge/
                        ├── animal_pen/
                        ├── settings/
                        └── upgrades/
```

You only need to include the categories you want to customise.

For Minecraft 26.1.2, create this `pack.mcmeta`:

```json
{
  "pack": {
    "description": "Clockwork Customisation",
    "min_format": [101, 1],
    "max_format": [101, 1]
  }
}
```

Use `/datapack list` to check that the pack is enabled.

## Mining

Mining definitions are located in:

```text
data/clockwork_colonies/clockwork/workplaces/mine/outputs/
```

The Mine uses four files, each corresponding to a machinery tier.

| File | Machinery |
|---|---|
| `basic.json` | No machinery required |
| `rotary_borer.json` | Rotary Borer |
| `percussion_drill.json` | Percussion Drill |
| `precision_core_drill.json` | Precision Core Drill |

Each file defines the complete material pool for that tier.

### Example

To add modded metals to the Rotary Borer, edit `rotary_borer.json`:

```json
{
  "outputs": [
    {
      "item": "minecraft:raw_iron",
      "weight": 4,
      "requires_tool_for": "minecraft:iron_ore"
    },
    {
      "item": "minecraft:raw_gold",
      "weight": 2,
      "requires_tool_for": "minecraft:gold_ore"
    },
    {
      "item": "examplemod:raw_tin",
      "weight": 4,
      "requires_tool_for": "examplemod:tin_ore"
    },
    {
      "item": "examplemod:raw_silver",
      "weight": 2,
      "requires_tool_for": "examplemod:silver_ore"
    }
  ]
}
```

This example keeps vanilla iron and gold while adding tin and silver.

### Mining fields

| Field | Description |
|---|---|
| `item` | Item produced by the Mine |
| `weight` | Relative selection weight, from 1 to 64 |
| `requires_tool_for` | Block used to determine the required pickaxe |

### Mining weights

Higher weights make a material more likely to be selected.

For example, two eligible materials with weights of 4 and 2 have a 2:1 selection ratio.

The actual probabilities depend on the complete available material pool, installed machinery, pickaxe requirements and Production Focus.

When adding modded ores, balance their weights against their normal availability, mining requirements and progression.

Clockwork does not automatically determine resource rarity.

## Quarry

Quarry outputs are located in:

```text
data/clockwork_colonies/clockwork/workplaces/quarry/outputs/default.json
```

Example:

```json
{
  "outputs": [
    {
      "item": "minecraft:cobblestone",
      "requires_tool_for": "minecraft:stone"
    },
    {
      "item": "minecraft:gravel"
    },
    {
      "item": "examplemod:limestone",
      "requires_tool_for": "examplemod:limestone"
    }
  ]
}
```

Each entry defines a material the Quarry can produce.

The optional `requires_tool_for` field identifies the block used to check pickaxe requirements. If omitted, Clockwork uses the output item's associated block.

Unlike Mining, Quarry outputs use an ordered selection rather than weighted random selection.

Edit the list to include the complete set of materials you want the Quarry to produce.

## Farming

Crop definitions are located in:

```text
data/clockwork_colonies/clockwork/workplaces/farm/crops/
```

Each JSON file describes a crop, its planting item and possible harvests.

### Example

`tomato_seeds.json`:

```json
{
  "input": "examplemod:tomato_seeds",
  "outputs": [
    {
      "item": "examplemod:tomato",
      "weight": 80
    },
    {
      "item": "examplemod:tomato_seeds",
      "weight": 20
    }
  ]
}
```

### Crop fields

| Field | Description |
|---|---|
| `input` | Seed or planting item |
| `plant` | Optional explicit crop block |
| `outputs` | Possible harvest items |
| `weight` | Relative selection weight, from 1 to 10,000 |

Clockwork normally detects the crop block from its planting item.

If a mod uses a separate crop block, specify it using `plant`:

```json
{
  "input": "examplemod:tomato_seeds",
  "plant": "examplemod:tomato_crop",
  "outputs": [
    {
      "item": "examplemod:tomato"
    }
  ]
}
```

Weights default to 1 when omitted.

To customise Farming, copy the existing crop definitions, add any new crops you want supported and include the complete revised collection.

Each crop should have its own definition and unique planting item.

## Lumberyard

Tree definitions are located in:

```text
data/clockwork_colonies/clockwork/workplaces/lumberyard/trees/
```

Each file defines a sapling, its appearance and possible harvested materials.

### Example

`plum_sapling.json`:

```json
{
  "input": "examplemod:plum_sapling",
  "tree": {
    "log": "examplemod:plum_log",
    "leaves": "examplemod:plum_leaves"
  },
  "outputs": [
    {
      "item": "examplemod:plum_log",
      "weight": 80
    },
    {
      "item": "examplemod:plum_sapling",
      "weight": 10
    },
    {
      "item": "examplemod:plum",
      "weight": 10
    }
  ]
}
```

### Tree fields

| Field | Description |
|---|---|
| `input` | Sapling or planting item |
| `plant` | Optional explicit sapling block |
| `tree.log` | Log block used for the miniature tree |
| `tree.leaves` | Leaves block used for the miniature tree |
| `outputs` | Harvested items and their weights |

The Lumberyard can produce logs, saplings, sticks, fruit and other configured materials.

Output weights work in the same way as Farming.

Players must still supply the relevant sapling before the Lumberyard can grow it.

Copy the original tree definitions and include any additional trees you want supported.

## Forge

Forge processing definitions are located in:

```text
data/clockwork_colonies/clockwork/workplaces/forge/processing/
```

Each file connects an input material to an existing Minecraft smelting or blasting recipe.

### Example

`raw_iron.json`:

```json
{
  "input": "minecraft:raw_iron",
  "recipe": "minecraft:iron_ingot_from_smelting_raw_iron"
}
```

To support a modded metal, create another definition:

`raw_tin.json`:

```json
{
  "input": "examplemod:raw_tin",
  "recipe": "examplemod:tin_ingot_from_smelting_raw_tin"
}
```

The recipe must exist in the installed mod or modpack.

Clockwork reads the recipe's actual output and cooking time, so there is no need to duplicate that information.

Inputs recognised through Minecraft's common ore or raw-material tags receive the Forge's normal level-based yield bonus.

When customising Forge processing, provide the complete collection of supported inputs.

Each input should have a single processing definition.

## Animal Pen

Animal production definitions are located in:

```text
data/clockwork_colonies/clockwork/workplaces/animal_pen/animals/
```

Each file defines an animal species and the resources it can produce.

### Example

`alpaca.json`:

```json
{
  "entity": "examplemod:alpaca",
  "outputs": [
    {
      "item": "examplemod:fleece",
      "weight": 4
    }
  ]
}
```

### Animal fields

| Field | Description |
|---|---|
| `entity` | Registered animal entity ID |
| `outputs` | Possible production items |
| `weight` | Relative selection weight, from 1 to 1,000 |
| `color_wool` | Optional colour-aware wool handling for sheep |

Weights default to 1 when omitted.

Each supported species should have one definition.

### Allowing animals to be captured

Animal Pen production and Cage compatibility are separate.

To allow a compatible modded animal to be captured, add its entity ID to Core's animal tag:

```text
data/clockwork_core/tags/entity_type/cage_animals.json
```

Example:

```json
{
  "replace": false,
  "values": [
    "examplemod:alpaca"
  ]
}
```

The Cage supports compatible animals using Minecraft's `Animal` entity system. Some unusual modded animals may require additional compatibility support.

## Production Bonuses

Production bonuses are configured in:

```text
data/clockwork_colonies/clockwork/workplaces/settings/production.json
```

Default values:

```json
{
  "tnt": {
    "active_ticks": 1200,
    "speed_percent": 100
  },
  "bone_meal": {
    "active_ticks": 600,
    "speed_percent": 100
  },
  "animal_feed": {
    "active_ticks": 600,
    "speed_percent": 50
  },
  "blaze_powder": {
    "speed_percent": 25
  }
}
```

`active_ticks` determines how long a timed bonus remains active during production.

`speed_percent` controls the strength of the bonus.

Blaze Powder applies to individual Forge batches rather than using an active-duration timer.

Copy this file into your datapack and adjust the values to suit your modpack.

## Workplace Upgrades

Workplace XP requirements are located in:

```text
data/clockwork_colonies/clockwork/workplaces/upgrades/
```

Each workplace has its own JSON file.

For example, `mine.json`:

```json
{
  "level_2": 250,
  "level_3": 750
}
```

These values determine the XP needed to reach Levels 2 and 3.

The available definitions cover the Mine, Quarry, Farm, Lumberyard, Forge, Animal Pen, Warehouse and Repair Station.

Copy the whole upgrades folder to customise workplace progression. A workplace whose threshold file is omitted uses the game's base XP thresholds.

## Trading

Trade prices are defined per item under:

```text
data/<item_namespace>/clockwork/trade/values/<item_path>.json
```

For example, the value of a diamond is stored in:

```text
data/minecraft/clockwork/trade/values/diamond.json
```

```json
{
  "credits": 8
}
```

For a modded item such as `examplemod:tin_ingot`, use:

```text
data/examplemod/clockwork/trade/values/tin_ingot.json
```

```json
{
  "credits": 3
}
```

### Trade values

- Prices range from 0 to 10,000 credits.
- A value of 0 prevents the item from being traded.
- Unpriced ordinary products default to 1 credit.
- Unpriced Forge products receive a calculated value based on their configured inputs.

Only recognised Clockwork workplace products can be traded.

Adding a price to an unrelated item does not automatically make it exportable.

### Colony expansion limits

The maximum territory size and worker capacity available through trading are controlled by the server configuration:

```text
clockwork-trade-server.toml
```

Default limits:

| Setting | Default |
|---|---:|
| Maximum territory side length | 27 blocks |
| Maximum worker capacity | 24 golems |

These are server configuration settings rather than datapack definitions.

## Settlement Salvage

Loot from dismantling generated Clockwork buildings is controlled through standard Minecraft loot tables:

```text
data/clockwork_colonies/loot_table/salvage/
```

Copy and modify the relevant tables to customise salvage rewards.

## Modpack Compatibility

Datapacks can be used to integrate Clockwork with other mods or modpacks, including additional ores, crops, trees, animals and processing recipes.

The recommended approach is to start with Clockwork's bundled definitions and adapt them to the modpack's available resources and progression.

Keep any vanilla content you still want supported, then add or modify entries as needed.

**The resulting datapack provides the complete production definitions for the categories it customises.**

Use the actual item, block, entity and recipe IDs from the installed mod versions.

For modded mining resources, balance output weights against the modpack's world generation and progression rather than assuming all ores of the same type are equally common.

Compatibility datapacks can be included directly in modpacks or installed into individual worlds.

## Troubleshooting Datapacks

After installing or modifying a datapack, run `/reload`.

If a resource doesn't appear:

1. Confirm the datapack is enabled with `/datapack list`.
2. Check that its files are in the correct directories.
3. Verify that all referenced item, block, entity and recipe IDs exist.
4. Check the game log for JSON errors or invalid definitions.
5. Make sure you've included all the outputs you want to retain in the customised category.
6. Check that the required machinery and tools are available.

JEI and the workplace interfaces use the loaded production definitions, making them useful for checking that your changes have taken effect.

---

# Admin Commands

Clockwork includes several commands for inspecting colonies, diagnosing golems and managing building levels.

All commands require administrator permissions.

| Command | Description |
|---|---|
| `/clockwork colony info` | Show your Town Hall, territory, population, golems and workplaces |
| `/clockwork colony info <player>` | Inspect another player's colony |
| `/clockwork golems` | List your recorded golems and their statuses |
| `/clockwork golems <player>` | List another player's recorded golems |
| `/clockwork golem inspect` | Inspect the miniature golem or statue you're looking at |
| `/clockwork debug` | Toggle a 30-second diagnostic trace for the golem you're looking at |
| `/clockwork debug off` | Stop your active diagnostic trace |
| `/clockwork upgrade` | Upgrade the Clockwork building you're looking at by one level |
| `/clockwork downgrade` | Downgrade the Clockwork building you're looking at by one level |

## Colony information

`/clockwork colony info` displays the colony's Town Hall location, level, territory, worker population and registered workplaces.

Adding a player's name allows administrators to inspect another player's colony.

## Golem records

`/clockwork golems` lists recorded golems and their current statuses.

Records remain available even if the associated Town Hall has been removed.

## Inspecting a golem

Look directly at a miniature golem or statue and run:

```mcfunction
/clockwork golem inspect
```

For living workers, the inspection includes their assignment, current activity, destination, path, cargo and reported warnings.

This is useful for diagnosing idle workers, blocked routes and interrupted deliveries.

## Debug tracing

Look at a living golem and run:

```mcfunction
/clockwork debug
```

Clockwork reports changes in its behaviour for up to 30 seconds.

Run the command again or use `/clockwork debug off` to stop.

Only the administrator who started the trace receives its messages.

## Building upgrades and downgrades

Look directly at a Clockwork building and run:

```mcfunction
/clockwork upgrade
```

or:

```mcfunction
/clockwork downgrade
```

These commands change its level without requiring normal upgrade materials or XP.

They are intended for testing and administration.

Buildings remain limited to Levels 1 through 3.

---

# Downloads and Support

- [Clockwork: Core](https://www.curseforge.com/minecraft/mc-mods/clockwork-core)
- [Clockwork: Colonies](https://www.curseforge.com/minecraft/mc-mods/clockwork-colonies)
- [Bug Reports and Feature Requests](https://github.com/sprocketaudio/Clockwork/issues)

When reporting an issue, please include your Minecraft, NeoForge and Clockwork versions, along with any relevant logs and steps to reproduce the problem.
