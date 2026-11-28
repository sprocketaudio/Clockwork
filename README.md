# Clockwork

Clockwork is a series of Minecraft mods built around miniature copper golems and automated colonies.

It currently consists of two mods.

- **[Clockwork: Core](https://www.curseforge.com/minecraft/mc-mods/clockwork-core)** provides miniature copper golems, the Shrinking Machine, Town Halls and shared systems.
- **[Clockwork: Colonies](https://www.curseforge.com/minecraft/mc-mods/clockwork-colonies)** adds automated resource production, workplaces, hauling, warehouses, trading and colony progression.

Colonies requires the matching version of Core.

**Minecraft 26.1.2 | NeoForge 26.1.2.129 or later**

## In-game guide

Clockwork includes a built-in guide covering its gameplay mechanics.

Press **Ctrl+G** at any time in-game to open it. Hover over a Clockwork item and press the same shortcut to jump to its relevant section.

The shortcut can be changed in Minecraft's Controls settings.

Recipes are available through JEI, and Jade provides information about golems and workplaces.

---

# Datapack Customisation

Clockwork: Colonies supports datapacks for customising resource production, workplace upgrades and trading.

You can add support for other mods, change resource weights, adjust production bonuses or replace the default outputs entirely.

These changes do not require modifying the Clockwork JAR.

## Creating a datapack

Create a folder inside your world's `datapacks` directory.

For example:

```text
world/
└── datapacks/
    └── clockwork-tweaks/
        ├── pack.mcmeta
        └── data/
            └── example/
                └── clockwork/
                    └── workplaces/
```

For Minecraft 26.1.2, use this `pack.mcmeta`:

```json
{
  "pack": {
    "description": "Clockwork Customisation",
    "min_format": [101, 1],
    "max_format": [101, 1]
  }
}
```

Replace `example` with your own namespace, usually your modpack's name.

Run `/reload` after adding or changing datapack files. You can use `/datapack list` to check that Minecraft has loaded the pack.

### Adding and replacing definitions

Clockwork reads definitions from every active datapack namespace.

- **Add a new file** under your own namespace to extend the available content.
- **Replace an existing file** using the same namespace and path as the bundled definition. A higher-priority datapack replaces the original file.
- **Remove an output** by replacing the relevant file with a version that no longer includes it.

You can find the default definitions in the Colonies JAR under:

```text
data/clockwork_colonies/clockwork/
```

These are useful starting points for creating your own definitions.

When adding support for an optional mod, use NeoForge load conditions so the definitions only load when that mod is installed.

## Mining

Mining definitions are stored in:

```text
data/<namespace>/clockwork/workplaces/mine/outputs/
```

The default Mine uses four files:

| File | Machinery |
|---|---|
| `basic.json` | No machinery required |
| `rotary_borer.json` | Rotary Borer |
| `percussion_drill.json` | Percussion Drill |
| `precision_core_drill.json` | Precision Core Drill |

The starter mining pool must be defined as `clockwork_colonies:basic`. Other files use a `machine` field to specify the required equipment.

### Example mining definition

```json
{
  "machine": "clockwork_colonies:rotary_borer",
  "outputs": [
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

Save this as:

```text
data/example/clockwork/workplaces/mine/outputs/extra_metals.json
```

**Mining fields**

| Field | Purpose |
|---|---|
| `machine` | Item ID of the required mining equipment |
| `item` | Item produced by the Mine |
| `weight` | Relative chance of producing the item, from 1 to 64 |
| `requires_tool_for` | Block used to determine the required pickaxe |

Higher weights make an item more likely to be selected.

For example, weights of 4 and 2 mean the first material is twice as likely to be selected as the second when both are eligible.

The probabilities depend on the complete active output pool, installed machinery, tool requirements and Production Focus.

If an item appears in multiple active mining definitions, Clockwork uses its highest active weight.

**Balancing modded ores**

Use the mod's actual world generation and progression when choosing weights. An item tag alone does not indicate how rare a resource should be.

Consider its normal availability, required mining tier, dimension restrictions and how useful it is.

Clockwork does not automatically assign rarity to unfamiliar materials.

## Quarry

Quarry outputs are defined in:

```text
data/<namespace>/clockwork/workplaces/quarry/outputs/
```

Example:

```json
{
  "outputs": [
    {
      "item": "examplemod:limestone",
      "requires_tool_for": "examplemod:limestone"
    },
    {
      "item": "examplemod:slate"
    }
  ]
}
```

Each output specifies the item to produce and can optionally specify a block to check for tool requirements.

Unlike Mining, the Quarry cycles through eligible outputs rather than using weighted random selection.

To replace the default Quarry output list, override:

```text
data/clockwork_colonies/clockwork/workplaces/quarry/outputs/default.json
```

The Quarry interface and JEI use the loaded definitions.

## Farming

Crop definitions are stored in:

```text
data/<namespace>/clockwork/workplaces/farm/crops/
```

Example:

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

`input` is the seed or crop item supplied to the Farm.

`outputs` defines the items produced, with relative weights determining how often each appears.

The Farm normally detects the planting block from its input item. If the item uses a separate block or custom planting behaviour, specify it explicitly:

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

Each planting definition must have a unique input item.

Crop output weights can range from 1 to 10,000. If omitted, the weight defaults to 1.

## Lumberyard

Tree definitions are stored in:

```text
data/<namespace>/clockwork/workplaces/lumberyard/trees/
```

Example:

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

The Lumberyard uses the supplied sapling, log and leaves to represent the growing tree.

Outputs can include logs, saplings, sticks, fruit and other suitable drops.

As with crops, use `plant` if the sapling's planting block cannot be determined automatically.

Players must still obtain and supply the relevant sapling before the Lumberyard can grow it.

## Forge

Forge processing definitions are stored in:

```text
data/<namespace>/clockwork/workplaces/forge/processing/
```

Example:

```json
{
  "input": "minecraft:raw_iron",
  "recipe": "minecraft:iron_ingot_from_smelting_raw_iron"
}
```

`input` identifies the material accepted by the Forge.

`recipe` references an existing Minecraft smelting or blasting recipe. Clockwork reads the recipe's actual output and cooking time.

This means a Forge definition does not need to copy the recipe's ingredients, output quantities or cooking duration.

The referenced recipe must exist and accept the configured input.

Inputs recognised as ores or raw materials through the relevant item tags receive the Forge's level-based yield bonus.

Avoid defining the same Forge input in multiple files. Conflicting definitions for an input are skipped.

## Animal Pen

Animal production definitions are stored in:

```text
data/<namespace>/clockwork/workplaces/animal_pen/animals/
```

Example:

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

`entity` is the animal's registered entity ID.

`outputs` lists the items the Animal Pen can produce and their relative weights.

Weights range from 1 to 1,000 and default to 1.

An animal also needs to be permitted for capture through Core's entity tag:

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

The Cage supports compatible passive animals using Minecraft's `Animal` entity system.

Some modded animals have additional appearance data or unusual mechanics that may need dedicated compatibility support.

## Production Bonuses

Workplace boosts are configured in:

```text
data/clockwork_colonies/clockwork/workplaces/settings/production.json
```

Current defaults:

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

`active_ticks` controls how long a timed boost lasts during active production.

`speed_percent` controls the strength of the boost.

Blaze Powder applies to individual Forge batches rather than using an active-duration timer.

Replace this file at the same path to change the defaults.

## Workplace Upgrades

Workplace XP requirements are configured in:

```text
data/clockwork_colonies/clockwork/workplaces/upgrades/
```

Each workplace has its own file.

For example, the Mine uses:

```json
{
  "level_2": 250,
  "level_3": 750
}
```

Both values represent the XP required for the corresponding workplace upgrade.

The files cover the Mine, Quarry, Farm, Lumberyard, Forge, Animal Pen, Warehouse and Repair Station.

Replace individual files to adjust their progression independently.

## Trading

Trade values are defined per item:

```text
data/<item_namespace>/clockwork/trade/values/<item_path>.json
```

For example, the price of a vanilla diamond is controlled by:

```text
data/minecraft/clockwork/trade/values/diamond.json
```

With the contents:

```json
{
  "credits": 8
}
```

Trade values are measured in credits per item.

Values can range from 0 to 10,000.

- `0` prevents the item from being traded.
- Unpriced ordinary products default to 1 credit.
- Unpriced Forge outputs receive a calculated value based on their configured inputs.

Only items recognised as Clockwork workplace products are eligible for trading. Giving an unrelated item a price does not automatically make it exportable.

Trade prices can be overridden without changing the production definitions.

### Colony expansion limits

The Colonies server configuration file is:

```text
clockwork-trade-server.toml
```

It controls the maximum territory size and worker capacity available through purchased colony expansions.

The current defaults are:

- Maximum territory side length of 27 blocks.
- Maximum worker capacity of 24 golems.

The limits apply to future purchases.

## Settlement Salvage

Loot from dismantling generated Clockwork buildings uses the standard loot tables in:

```text
data/clockwork_colonies/loot_table/salvage/
```

Each supported building has its own salvage table.

These can be replaced using ordinary Minecraft datapack overrides.

## Checking Your Datapack

After installing or changing a datapack, run `/reload`.

Check the relevant workplace in-game to confirm the new resources are available.

JEI, Production Focus, the in-game guide and Colony Trade should reflect the loaded production definitions.

If a definition does not load, check the game log for errors involving missing items, recipes, invalid JSON or conflicting definitions.

For modded content, make sure the required mod is installed and that its item, block and entity IDs match the version you're using.

---

# Admin Commands

Clockwork includes commands for inspecting colonies, diagnosing workers and testing building upgrades.

All commands require operator permissions.

| Command | Description |
|---|---|
| `/clockwork colony info` | Inspect your colony's Town Hall, territory, population, golems and workplaces |
| `/clockwork colony info <player>` | Inspect another player's colony |
| `/clockwork golems` | List your recorded golems and their statuses |
| `/clockwork golems <player>` | List another player's golems |
| `/clockwork golem inspect` | Inspect the golem or statue you're looking at |
| `/clockwork debug` | Toggle a 30-second diagnostic trace for the golem you're looking at |
| `/clockwork debug off` | Stop the current diagnostic trace |
| `/clockwork upgrade` | Upgrade the Clockwork building you're looking at by one level |
| `/clockwork downgrade` | Downgrade the Clockwork building you're looking at by one level |

The upgrade and downgrade commands are intended for testing and administration. They bypass normal upgrade costs and progression requirements.

Building levels remain limited to Levels 1 through 3.

The inspection and debug commands are useful for investigating stuck workers, blocked routes, interrupted deliveries and other colony problems.

Commands that target a player can also be used from the server console by supplying an online player's name.

---

# Compatibility

Clockwork supports additional modded materials through datapacks.

Compatibility definitions can add modded ores, crops, trees, Forge recipes and passive animals while preserving their normal item and recipe IDs.

Pack makers can provide their own definitions or override existing ones to suit their progression and balance.

Optional compatibility datapacks, such as the ATM11 support pack, must be installed separately unless they are included with the modpack.

# Downloads and Support

- [Clockwork: Core on CurseForge](https://www.curseforge.com/minecraft/mc-mods/clockwork-core)
- [Clockwork: Colonies on CurseForge](https://www.curseforge.com/minecraft/mc-mods/clockwork-colonies)
- [GitHub repository](https://github.com/sprocketaudio/Clockwork)
- [Report a bug](https://github.com/sprocketaudio/Clockwork/issues)

When reporting an issue, include the Minecraft version, NeoForge version, installed Clockwork versions and steps to reproduce it. Logs are particularly useful for crashes and broken automation.
