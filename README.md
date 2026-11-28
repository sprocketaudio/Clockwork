# Clockwork

Clockwork brings miniature copper golems and automated colonies to Minecraft.

The project currently consists of two mods:

- **[Clockwork: Core](https://www.curseforge.com/minecraft/mc-mods/clockwork-core)** provides miniature copper golems, the Shrinking Machine, Town Halls and shared systems.
- **[Clockwork: Colonies](https://www.curseforge.com/minecraft/mc-mods/clockwork-colonies)** adds automated resource production, workplaces, hauling, warehouses, trading and colony progression.

Colonies requires the matching version of Core.

**Minecraft 26.1.2 | NeoForge**

## In-game guide

Clockwork includes a built-in guide covering its gameplay mechanics, workplaces and progression.

Press **Ctrl+G** at any time while playing to open the guide. You can also hover over a Clockwork item and use the shortcut to open its relevant section.

The keybinding can be changed in Minecraft's Controls settings.

---

# Datapack Customisation

Clockwork: Colonies uses datapacks to define resource production, mining weights, supported crops and trees, animal products, Forge processing, workplace upgrades and trade values.

This allows players and modpack creators to add support for other mods or rebalance existing content without modifying Clockwork's JAR files.

## Creating a datapack

Create a folder inside your world's `datapacks` directory:

```text
world/
└── datapacks/
    └── clockwork-custom/
        ├── pack.mcmeta
        └── data/
            └── mypack/
                └── clockwork/
                    └── workplaces/
```

Example `pack.mcmeta` for Minecraft 26.1.2:

```json
{
  "pack": {
    "description": "Custom Clockwork Production",
    "min_format": [101, 1],
    "max_format": [101, 1]
  }
}
```

You can use any suitable namespace, such as `mypack` or your modpack's name.

Enable the datapack in your world, then use `/reload` after making changes. Run `/datapack list` to check that it is loaded.

## How namespaces and overrides work

Every datapack definition has a resource location made up of its **namespace and file path**.

For example:

```text
data/clockwork_colonies/clockwork/workplaces/mine/outputs/rotary_borer.json
```

and:

```text
data/mypack/clockwork/workplaces/mine/outputs/rotary_borer.json
```

are two separate resources, even though their filenames are identical.

In categories that support multiple definitions, this allows you to extend Clockwork's existing content without replacing the original file.

To replace a bundled definition, use its **exact original namespace and path** in a higher-priority datapack.

There is one important distinction:

**Separate files do not always mean separate gameplay entries.** Some categories combine definitions, while others require each input item, animal species or settings ID to be unique.

The sections below explain how each category behaves.

You can inspect Clockwork's existing definitions inside the Colonies JAR under:

```text
data/clockwork_colonies/clockwork/
```

These are useful references when adding or changing content.

## Mining

Mining definitions are stored in:

```text
data/<namespace>/clockwork/workplaces/mine/outputs/
```

Clockwork includes four default definitions:

| File | Machinery |
|---|---|
| `basic.json` | No machinery required |
| `rotary_borer.json` | Rotary Borer |
| `percussion_drill.json` | Percussion Drill |
| `precision_core_drill.json` | Precision Core Drill |

### Adding modded ores

To add more materials to the Rotary Borer, create:

```text
data/mypack/clockwork/workplaces/mine/outputs/rotary_borer.json
```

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

Because this uses the `mypack` namespace, it does not replace Clockwork's original `rotary_borer.json`.

Both definitions are loaded and their materials are combined.

The same approach works for the Percussion Drill and Precision Core Drill. Set `machine` to the appropriate Clockwork equipment item ID.

The filename itself does not determine the machinery. The `machine` field does.

### Replacing existing outputs

To change or remove the default Rotary Borer materials, override:

```text
data/clockwork_colonies/clockwork/workplaces/mine/outputs/rotary_borer.json
```

Your datapack must have higher priority than the bundled definition.

This replaces the original file rather than extending it.

### Starter mining outputs

The starter mining pool is a special case.

Its resource ID must be:

```text
clockwork_colonies:basic
```

To change the materials available without machinery, override:

```text
data/clockwork_colonies/clockwork/workplaces/mine/outputs/basic.json
```

Do not create `mypack:basic` to extend the starter pool. Only the original `clockwork_colonies:basic` definition is used for that purpose.

### Mining fields

| Field | Description |
|---|---|
| `machine` | Required machinery item ID. Omitted for `basic.json` |
| `item` | Item produced by the Mine |
| `weight` | Relative selection weight, from 1 to 64 |
| `requires_tool_for` | Block used to check the required pickaxe |

### How mining weights work

Higher weights make a material more likely to be selected.

For example, if two eligible materials have weights of 4 and 2, the first is twice as likely to be produced.

Actual probabilities depend on the complete available pool, installed machinery, pickaxe requirements and Production Focus.

If the same item is provided by multiple active mining definitions, Clockwork uses the highest applicable weight.

When adding modded ores, consider their actual world generation, rarity, mining requirements and progression.

Clockwork does not automatically determine how rare an unfamiliar resource should be.

## Quarry

Quarry definitions are stored in:

```text
data/<namespace>/clockwork/workplaces/quarry/outputs/
```

To add modded materials, create:

```text
data/mypack/clockwork/workplaces/quarry/outputs/default.json
```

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

The different namespace means this file is separate from Clockwork's bundled `default.json`.

Quarry outputs are combined with the loaded default list.

Unlike Mining, the Quarry uses an ordered selection of eligible materials rather than weighted random selection.

### Quarry fields

| Field | Description |
|---|---|
| `item` | Item produced by the Quarry |
| `requires_tool_for` | Optional block used to check tool requirements |

For block items, Clockwork can normally use the item's associated block automatically.

To replace the original Quarry outputs, override:

```text
data/clockwork_colonies/clockwork/workplaces/quarry/outputs/default.json
```

## Farming

Crop definitions are stored in:

```text
data/<namespace>/clockwork/workplaces/farm/crops/
```

### Adding a crop

For example, create:

```text
data/mypack/clockwork/workplaces/farm/crops/tomato_seeds.json
```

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

The `input` specifies the seed or crop item supplied to the Farm.

The `outputs` list specifies what can be harvested.

Weights are relative selection probabilities, not guaranteed quantities. They range from 1 to 10,000 and default to 1.

Clockwork normally determines the crop block from the planting item.

For mods that use a separate block or custom planting behaviour, specify it explicitly:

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

### Extending or replacing crops

You can use any filename under your own namespace to add a new crop. Keeping filenames consistent with the planting item makes datapacks easier to maintain.

**Each planting input must be unique.**

Using a different namespace does not make it safe to define the same seed twice.

For example, adding another definition for `minecraft:wheat_seeds` under `mypack` is not the correct way to change wheat production.

Instead, replace Clockwork's original definition:

```text
data/clockwork_colonies/clockwork/workplaces/farm/crops/wheat_seeds.json
```

This avoids conflicting definitions for the same input item.

## Lumberyard

Tree definitions are stored in:

```text
data/<namespace>/clockwork/workplaces/lumberyard/trees/
```

### Adding a tree

For example:

```text
data/mypack/clockwork/workplaces/lumberyard/trees/plum_sapling.json
```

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
| `plant` | Optional explicit planting block |
| `tree.log` | Log block used for the miniature tree |
| `tree.leaves` | Leaves block used for the miniature tree |
| `outputs` | Possible harvested items and their weights |

The Lumberyard can produce logs, saplings, fruit and other configured drops.

As with Farming, **each planting input must be unique**.

To change an existing supported tree, replace its original definition using the same namespace and path.

For example:

```text
data/clockwork_colonies/clockwork/workplaces/lumberyard/trees/oak_sapling.json
```

Adding a new tree under your own namespace is fine, provided it uses a different planting input.

Players must still obtain and supply the relevant sapling.

## Forge

Forge definitions are stored in:

```text
data/<namespace>/clockwork/workplaces/forge/processing/
```

### Adding a processing recipe

For example:

```text
data/mypack/clockwork/workplaces/forge/processing/raw_tin.json
```

```json
{
  "input": "examplemod:raw_tin",
  "recipe": "examplemod:tin_ingot_from_smelting_raw_tin"
}
```

The `input` specifies what the Forge accepts.

The `recipe` references an existing Minecraft smelting or blasting recipe.

Clockwork uses the referenced recipe's output and processing time. You do not need to duplicate those values in the datapack.

The recipe must exist and accept the configured input.

Forge inputs recognised through the common ore or raw-material tags receive the normal level-based yield bonus.

### Extending or replacing Forge processing

You can add new Forge inputs under your own namespace.

However, **each Forge input must have only one active definition**.

If two separate definitions specify the same input item, Clockwork skips the conflicting input.

To change an existing Forge recipe, replace its original file using the exact namespace and path.

For example:

```text
data/clockwork_colonies/clockwork/workplaces/forge/processing/raw_iron.json
```

Do not create a second `raw_iron.json` under another namespace if your intention is to override vanilla raw iron processing.

## Animal Pen

Animal production definitions are stored in:

```text
data/<namespace>/clockwork/workplaces/animal_pen/animals/
```

### Adding an animal

For example:

```text
data/mypack/clockwork/workplaces/animal_pen/animals/alpaca.json
```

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

The `entity` field identifies the animal species.

The `outputs` list defines the items the Animal Pen can produce and their relative weights.

Weights range from 1 to 1,000 and default to 1.

### Allowing animals in Cages

Adding Animal Pen production does not automatically make an animal capturable.

Compatible animals must also be permitted through Core's entity tag:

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

The Cage supports compatible animals using Minecraft's `Animal` entity system and their registered renderers.

Some modded animals may need additional compatibility support for unusual appearance or behaviour.

### Extending or replacing animal definitions

New species can be added under your own namespace.

**Each animal species must have only one active production definition.**

If two files define the same entity, they conflict even if the files have different namespaces.

To modify an existing animal's outputs, replace the original file at its exact resource path instead of adding another definition for the same species.

Animal output definitions also support `color_wool` for colour-aware sheep wool production.

## Production Bonuses

Production bonuses are controlled by a fixed settings file:

```text
data/clockwork_colonies/clockwork/workplaces/settings/production.json
```

The default values are:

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

`active_ticks` controls the duration of a timed production bonus.

`speed_percent` determines the strength of the bonus.

Blaze Powder applies to individual Forge batches rather than using a timed duration.

### Changing production bonuses

This is a **fixed settings resource**, not a collection of additional definitions.

To change it, override the original path:

```text
data/clockwork_colonies/clockwork/workplaces/settings/production.json
```

Creating `data/mypack/clockwork/workplaces/settings/production.json` does not override the built-in production settings.

## Workplace Upgrades

Workplace XP requirements are stored in:

```text
data/clockwork_colonies/clockwork/workplaces/upgrades/
```

Each workplace has its own settings file.

For example, the Mine uses:

```text
data/clockwork_colonies/clockwork/workplaces/upgrades/mine.json
```

```json
{
  "level_2": 250,
  "level_3": 750
}
```

These values control the XP requirements for reaching Levels 2 and 3.

Available settings cover the Mine, Quarry, Farm, Lumberyard, Forge, Animal Pen, Warehouse and Repair Station.

### Changing upgrade requirements

Override the relevant file using its original namespace and filename.

For example, to rebalance the Farm:

```text
data/clockwork_colonies/clockwork/workplaces/upgrades/farm.json
```

These are settings identified by their specific resource IDs. Adding another `farm.json` under a different namespace does not change the original Farm's upgrade requirements.

## Trading

Trade prices are stored in:

```text
data/<item_namespace>/clockwork/trade/values/<item_path>.json
```

**Unlike most production definitions, the trade price file's resource ID identifies the item being priced.**

This means the namespace must match the item's namespace.

### Changing a vanilla trade price

For example, to set diamonds to 8 credits:

```text
data/minecraft/clockwork/trade/values/diamond.json
```

```json
{
  "credits": 8
}
```

### Adding a modded trade price

To give `examplemod:tin_ingot` a value of 3 credits, create:

```text
data/examplemod/clockwork/trade/values/tin_ingot.json
```

```json
{
  "credits": 3
}
```

Even if your datapack is called `mypack`, the file must use the `examplemod` namespace because that is the namespace of the item.

For instance:

```text
data/mypack/clockwork/trade/values/tin_ingot.json
```

would define a price for `mypack:tin_ingot`, not `examplemod:tin_ingot`.

### Trade values

Trade prices range from 0 to 10,000 credits.

- `0` disables trading for that item.
- Products without an explicit price normally default to 1 credit.
- Unpriced Forge outputs receive a calculated value based on their configured inputs.

Only recognised workplace products can be traded.

Adding a price to an unrelated item does not automatically make it eligible for export.

To change an existing item's value, override the exact file corresponding to that item's ID.

### Colony expansion limits

Purchased colony expansion limits are controlled separately through the server configuration:

```text
clockwork-trade-server.toml
```

The default maximums are:

| Setting | Default |
|---|---:|
| Maximum territory side length | 27 blocks |
| Maximum worker capacity | 24 golems |

These limits apply to future expansion purchases.

The TOML file is a server configuration, not a datapack definition.

## Settlement Salvage

Generated Clockwork buildings use standard Minecraft loot tables for salvage.

These are stored under:

```text
data/clockwork_colonies/loot_table/salvage/
```

Each supported building has its own loot table.

To change the salvage materials, override the relevant table using the exact original namespace and path.

Standard Minecraft loot table rules apply.

## Optional Mod Compatibility

Clockwork can support modded ores, crops, trees, animals and processing recipes through datapacks.

When creating compatibility definitions, use IDs from the specific mod versions your pack includes.

Pay particular attention to mining weights and progression. Unlike crops and trees, Mining generates resources without requiring the player to obtain the original material first.

For optional mods, use NeoForge datapack load conditions so the definitions are only loaded when their dependencies are present.

Do not rely on the presence of generic item tags to determine resource rarity or mining tier.

Datapacks can be packaged with a modpack or installed into individual worlds. They do not require a separate Clockwork code build.

## Troubleshooting Datapacks

If a resource does not appear in-game:

1. Confirm the datapack is enabled with `/datapack list` and run `/reload`.
2. Check the namespace and directory structure.
3. Verify that the configured item, block, entity and recipe IDs exist.
4. Check the game log for invalid JSON or rejected definitions.
5. Check for duplicate Farm inputs, tree saplings, Forge inputs or Animal Pen species.
6. For Mining, make sure the relevant machinery is installed and the supplied pickaxe meets the material's requirements.
7. Check whether Production Focus is restricting the available outputs.

JEI and the relevant workplace menus use the loaded production data, so they are useful for confirming that a definition has been recognised.

---

# Admin Commands

Clockwork includes several commands for managing and diagnosing colonies.

These commands require administrator permissions.

| Command | Description |
|---|---|
| `/clockwork colony info` | Show your Town Hall, territory, population, golems and workplaces |
| `/clockwork colony info <player>` | Inspect another player's colony |
| `/clockwork golems` | List your recorded golems and their current statuses |
| `/clockwork golems <player>` | List another player's recorded golems |
| `/clockwork golem inspect` | Inspect the miniature golem or statue you're looking at |
| `/clockwork debug` | Start or stop a 30-second trace of the golem you're looking at |
| `/clockwork debug off` | Stop your active diagnostic trace |
| `/clockwork upgrade` | Upgrade the Clockwork building you're looking at by one level |
| `/clockwork downgrade` | Downgrade the Clockwork building you're looking at by one level |

### Colony information

`/clockwork colony info` displays the colony's Town Hall location, level, territory and population, along with its registered golems and workplaces.

Adding a player's name allows administrators to inspect another player's colony.

### Golem records

`/clockwork golems` lists recorded golems and their statuses.

Records remain available even when the associated Town Hall has been removed.

### Inspecting golems

Look directly at a miniature golem or statue and run:

```mcfunction
/clockwork golem inspect
```

For living workers, the diagnostic information includes their assignment, current activity, destination, path, cargo and reported warnings.

This is particularly useful for investigating idle workers, blocked deliveries or unexpected behaviour.

### Debug tracing

Look at a living golem and run:

```mcfunction
/clockwork debug
```

Clockwork reports changes in the worker's behaviour for up to 30 seconds.

Run the command again or use:

```mcfunction
/clockwork debug off
```

to stop tracing.

Only the administrator who started the trace receives its messages.

### Building upgrades and downgrades

Look directly at a Clockwork building and run:

```mcfunction
/clockwork upgrade
```

or:

```mcfunction
/clockwork downgrade
```

These commands change the building level without requiring the normal upgrade materials or XP.

They are intended for testing, administration and troubleshooting.

Buildings remain limited to Levels 1 through 3.

---

# Downloads and Support

- [Clockwork: Core](https://www.curseforge.com/minecraft/mc-mods/clockwork-core)
- [Clockwork: Colonies](https://www.curseforge.com/minecraft/mc-mods/clockwork-colonies)
- [Bug Reports and Feature Requests](https://github.com/sprocketaudio/Clockwork/issues)

When reporting a problem, please include your Minecraft, NeoForge and Clockwork versions, together with any relevant logs and steps to reproduce the issue.
