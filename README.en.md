# StackUpUp

**Raise item stack limits beyond 64 for Minecraft 1.12.2.**

[![CurseForge](https://img.shields.io/badge/CurseForge-StackUpUp-orange)](https://www.curseforge.com/minecraft/mc-mods/stackupup)

StackUpUp is a stack-limit mod for Minecraft 1.12.2 modpacks and servers. It lets pack authors describe stack-size
rules in text files, with first-class support for metadata items, Ore Dictionary names, vanilla inventory paths, and
compatibility patches for common hard-coded `64` limits.

Chinese README: [README.md](README.md) (Chinese)

Changelog: [CHANGELOG.md](CHANGELOG.md) (bilingual, Chinese and English)

## Status

- Target: Minecraft **1.12.2** + Forge **14.23.5.2847**
- Current version: **0.2.6**
- Rule system: DSL v2, using `.su` files or Markdown `.su.md` containers with `state` and `gate`
- Compatibility layer: [MixinBooter](https://github.com/CleanroomMC/MixinBooter) **11.17** ([CurseForge](https://www.curseforge.com/minecraft/mc-mods/mixin-booter)) + [CleanMix](https://github.com/CleanroomMC/CleanMix) **0.7.2**; `IMixinConnector` registers always-on early/baseline and mod-presence-selected ordinary late Mixin configs, then adds separate capacity configs when inventory expansion is enabled. `StackUpUpCore` conditionally registers the narrow `InventoryStackLimitTransformer` only when the startup switch is enabled and there is no conflict; it replaces the literal `64` in capacity getters declared by `IInventory` / `IItemHandler` / `Slot` implementations, including interface `default` methods and concrete method bodies on abstract classes, with a call-time policy lookup at class load. MixinBooter 10.7 and the old loaders are historical baselines only

## Download

Download StackUpUp from [CurseForge](https://www.curseforge.com/minecraft/mc-mods/stackupup).

## Installation

1. Install Minecraft **1.12.2** and Forge **14.23.5.2847**.
2. Install the required dependencies:
    - [MixinBooter](https://github.com/CleanroomMC/MixinBooter) **11.17** ([CurseForge](https://www.curseforge.com/minecraft/mc-mods/mixin-booter))
    - [Forgelin-Continuous](https://github.com/CleanroomMC/Forgelin-Continuous) **2.3.0.0** ([CurseForge](https://www.curseforge.com/minecraft/mc-mods/forgelin-continuous))
      Current project build validation uses these versions; other versions have not been verified by this repository.
3. Put the StackUpUp jar into the `mods/` folder.
4. Start the game or server once so the config and rule directories are generated.

## Related Projects

- Infrastructure: [Cleanroom Loader](https://github.com/CleanroomMC/Cleanroom), [MixinBooter](https://github.com/CleanroomMC/MixinBooter) ([CurseForge](https://www.curseforge.com/minecraft/mc-mods/mixin-booter)), [CleanMix](https://github.com/CleanroomMC/CleanMix), [Forgelin-Continuous](https://github.com/CleanroomMC/Forgelin-Continuous) ([CurseForge](https://www.curseforge.com/minecraft/mc-mods/forgelin-continuous)), and [RetroFuturaGradle](https://github.com/GTNewHorizons/RetroFuturaGradle).
- Storage and automation: [Applied Energistics 2](https://github.com/AppliedEnergistics/Applied-Energistics-2) ([CurseForge](https://www.curseforge.com/minecraft/mc-mods/applied-energistics-2)), [AE2 Supergiant](https://github.com/CleanroomMC/Applied-Energistics-2), [Refined Storage](https://github.com/refinedmods/refinedstorage) ([CurseForge](https://www.curseforge.com/minecraft/mc-mods/refined-storage)), [Simple Storage Network](https://github.com/Lothrazar/StorageNetwork) ([CurseForge](https://www.curseforge.com/minecraft/mc-mods/simple-storage-network)), and [Integrated Dynamics](https://github.com/CyclopsMC/IntegratedDynamics) ([CurseForge](https://www.curseforge.com/minecraft/mc-mods/integrated-dynamics)).
- Industry and technology: [NuclearCraft: Overhauled](https://github.com/tomdodd4598/NuclearCraft) ([CurseForge](https://www.curseforge.com/minecraft/mc-mods/nuclearcraft-overhauled)), [TechReborn](https://github.com/TechReborn/TechReborn) ([CurseForge](https://www.curseforge.com/minecraft/mc-mods/techreborn)), [RebornCore](https://github.com/TechReborn/RebornCore) ([CurseForge](https://www.curseforge.com/minecraft/mc-mods/reborncore)), [Ender IO](https://github.com/SleepyTrousers/EnderIO-1.5-1.12) ([CurseForge](https://www.curseforge.com/minecraft/mc-mods/ender-io)), [GregTech CEu](https://github.com/GregTechCEu/GregTech) ([CurseForge](https://www.curseforge.com/minecraft/mc-mods/gregtech-ce-unofficial)), [IndustrialCraft 2](https://www.curseforge.com/minecraft/mc-mods/industrial-craft), [Mystical Agriculture](https://github.com/BlakeBr0/MysticalAgriculture) ([CurseForge](https://www.curseforge.com/minecraft/mc-mods/mystical-agriculture)), and [ProjectE](https://github.com/sinkillerj/ProjectE) ([CurseForge](https://www.curseforge.com/minecraft/mc-mods/projecte)).
- Building and inventories: [Mantle](https://github.com/SlimeKnights/Mantle) ([CurseForge](https://www.curseforge.com/minecraft/mc-mods/mantle)), [Tinkers' Construct](https://github.com/SlimeKnights/TConstruct) ([CurseForge](https://www.curseforge.com/minecraft/mc-mods/tinkers-construct)), [LimeLib](https://www.curseforge.com/minecraft/mc-mods/limelib), [Immersive Engineering](https://github.com/BluSunrize/ImmersiveEngineering) ([CurseForge](https://www.curseforge.com/minecraft/mc-mods/immersive-engineering)), [Colossal Chests](https://github.com/CyclopsMC/ColossalChests) ([CurseForge](https://www.curseforge.com/minecraft/mc-mods/colossal-chests)), [Actually Additions](https://github.com/Ellpeck/ActuallyAdditions) ([CurseForge](https://www.curseforge.com/minecraft/mc-mods/actually-additions)), and [Brandon's Core](https://github.com/bradleyq/BrandonsCore) ([CurseForge](https://www.curseforge.com/minecraft/mc-mods/brandons-core)).

## Rule Files

Rules live under `config/stackupup/`. The recommended entry point is `config/stackupup/main.su`; use the Markdown
container `config/stackupup/main.su.md` when you want comments, state switches, or conditional gates in the same file.

Later matching rules continue from or override the result produced by earlier rules. The current effective evaluation
order is:

1. `<save>/data/stackupup/main.su.md`.
2. `config/stackupup/*.su.md`, sorted by file name, excluding example files.
3. Legacy `config/stackupup-rules.su`, only when `main.su` does not exist.
4. `<save>/data/stackupup/world.su`.
5. `config/stackupup/*.su`, sorted by file name, excluding `user.su` and example files; `main.su` is included in this step.
6. `config/stackupup/user.su`.

Without an explicit rule, an item's limit is whatever the wildcard rules compute; a smaller limit that a mod declares for
itself is not restored. To keep such a limit, the pack author has to add `item = <id>@<meta> -> <n>` after the wildcard
rule. Examples are in
[docs/DSL-v2-规则示例.md](docs/DSL-v2-%E8%A7%84%E5%88%99%E7%A4%BA%E4%BE%8B.md#通配规则会放大模组自己声明的小上限).

See [docs/DSL-v2-规则示例.md](docs/DSL-v2-%E8%A7%84%E5%88%99%E7%A4%BA%E4%BE%8B.md) (Chinese) for syntax examples.

## Commands

Commands: `/stackupup reload`, `/stackupup edit`, `/stackupup state get <name>`, `/stackupup state set <name> <value>`, `/stackupup inspect [slot N]`, `/stackupup inspect block <x> <y> <z> <none|down|up|north|south|west|east> [slot N]`, `/stackupup cache set <limit>`, `/stackupup cache set <item> <limit>`, `/stackupup cache set <item> <meta> <limit>`, `/stackupup cache clear [item] [meta]`, and `/stackupup cache list`.

- `inspect` read-only inspects the server player's currently open container; `inspect slot N` focuses on one container slot. Console/command-block senders can use `inspect block x y z none|down|up|north|south|west|east [slot N]` in a loaded chunk to query an ordinary inventory or an item-handler capability on the selected side.
- By default, at most 8 slots are listed. The report shows Container, Slot, inventory/handler class names and object IDs local to that report, plus Forge `ownedPackages`-based modId candidates where possible. Multiple candidates are marked ambiguous; unknown ownership is UNKNOWN. Class names are diagnostic evidence only and cannot currently be used as blacklist settings. `InvWrapper.getInv()` is a supported public delegate accessor; other inaccessible handler delegates are explicitly UNKNOWN rather than reflectively inspected.
- Output includes a copyable candidate snippet for `compat.inventoryStackLimitBlacklist.modIds` only when there is one supported modId candidate; the command does not edit configuration. An item's registered mod is not necessarily the inventory owner, so it is never used to infer inventory modId. Inspection does not insert/extract, simulate writes, or prove real capacity or conservation. A modId blacklist may affect other inventory classes recognized by that mod's `ownedPackages`; add only reviewed entries.

- `reload`: reload rule files.
- `edit`: open the main rule file on the client.
- `state get <name>`: read a state from the current save's `<save>/data/stackupup/main.su.md`; other `.su.md` files do not share these states.
- `state set <name> <value>`: update a state in the same file; `<value>` is case-insensitive and accepts `true` / `false`, `1` / `0`, `yes` / `no`, and `on` / `off`; a `reload` is triggered only when the write actually changes the evaluation result of some gate.

`cache` is a **temporary debug override**, permission level 4 (same as `inspect`). It writes only the in-memory resolved-limit cache; it does not touch rule files and is not a new rule source:

```text
/stackupup cache set <limit>
/stackupup cache set <item> <limit>
/stackupup cache set <item> <meta> <limit>
/stackupup cache clear
/stackupup cache clear <item> [meta]
/stackupup cache list
```

- The three `set` forms are disambiguated by **argument count**, never by counting colons in the item ID: `set <limit>` uses the sender's main-hand item (off hand when the main hand is empty) and takes the metadata from that held stack (the console and command blocks have no held item, so they must use an explicit form); `set <item> <limit>` is `meta = 0`; `set <item> <meta> <limit>` gives both explicitly.
- `<limit>` must be `>= 1`, `<meta>` must be `>= 0`, and `<item>` must be an existing registry name (e.g. `minecraft:egg`). Any violation fails the command with an error instead of silently falling back, and nothing is written. The stored value is still bounded by `general.maxStackSize`.
- `clear` without arguments drops the entry for the sender's held item (main hand first, then off hand); `clear <item> [meta]` drops an explicit key, with `0` as the default metadata. `list` prints the entries currently in the cache (registry name, metadata, value).
- The override only changes the **resolved limit** of that item+metadata, i.e. the cached value consumed by `ItemStack#getMaxStackSize()` / `Item#getItemStackLimit()`. It does not modify inventory capacity getters and adds no new write-path branch; writes still go through the existing resolvers. **Raising the item limit does not mean "any 64-limit container can hold more".** The **inventory-limit side** of a write limit comes from two resolvers depending on the site, and the final result is additionally clamped by the slot-side limit. Most sites use a `target`-aware `StackLimitHooks.resolveInventoryWriteLimit` overload (`InventoryWriteLimitMixin`, `ContainerInsertHooks.resolveLimit` and `SlotLimitMixin` → `resolvePlacementSlotLimit` all pass the receiver), and that overload widens a literal 64 only for the vanilla classes registered in `NATIVE64_WRITER_CAPABILITY_TARGETS` (`InventoryPlayer`, `TileEntityChest`, `TileEntityDispenser`, `TileEntityShulkerBox`, `TileEntityBrewingStand`), where it returns `min(general.maxStackSize, item limit)`. Every other receiver, including third-party containers that report 64, gets `min(inventory limit, item limit)` and therefore stays clamped at 64. Containers whose capacity getter has already been transformed by inventory expansion report their expanded limit instead of 64 and are limited by that reported value. The player inventory's merge and pickup paths (`canMergeStacks`, `addResource`) go through a different resolver, `StackLimitHooks.resolveInventoryClampLimit`, which never consults `NATIVE64_WRITER_CAPABILITY_TARGETS`: with inventory expansion enabled it returns `min(the limit that getter reports, item limit)` directly, so widening on that path comes from the already-transformed getter, not from the five-class registry. Concretely: after `cache set minecraft:egg 256`, inserting into an untransformed third-party container that reports 64 still yields a limit of 64 and no extra capacity, while a chest or shulker box widens along that native-64 path and a player inventory widens through its transformed getter. This is the **same pre-existing behaviour** you get by raising the limit in a rule file, not a capability the cache command introduces, and this document does not re-judge any capacity site's safety from it (each site is still judged on its own evidence).
- **Lifecycle: the value can disappear at any time.** It is written into the existing resolved-limit content cache (`resolvedItemLimitCache`). `/stackupup reload` replaces the rule service instance when it successfully publishes a snapshot, and the cache clears itself as a whole on the service epoch check; any rule-snapshot or ore-dictionary index replacement goes through the same entry point, including the automatic reload triggered by `state set` and the lifecycle reload at server start (`FMLServerStartedEvent`). The value lives only in memory, there is no persistence, and it is gone once the server process ends (restart included). Put it in a rule file if it must survive. (The converse does not hold: when a reload fails on rule parse errors it publishes no snapshot, so the runtime and the cache are left untouched and the override is still there, but that is not a retention guarantee you can rely on.)
- **This is a server-side cache with no sync channel.** The command is registered only on the server command dispatcher and only affects that server instance; no network packet carries the override to clients. On a dedicated server the client is a separate process, so the stack limit a client displays still comes from **the rules that client loaded itself** and will not change because of this command, so making the display agree requires writing the same rules on the client side. In single-player / the integrated server the client and server share one JVM and therefore the same static cache, so the display may follow, but that is shared memory, not synchronization. The two sides clear their caches at different times: in single-player, re-entering a world starts a new integrated server and the cache is cleared with it; on a dedicated server the server cache is cleared only on restart or an explicit `/stackupup reload`, and the client process loads rules once at startup and does not reload on world re-entry. Both sides therefore end up back at the values their own rules compute, which is the override disappearing (or never having been synchronized), not the override being synchronized. Do not describe this command as "synced".

If `config/stackupup/main.su` is absent while the legacy `config/stackupup-rules.su` exists, the first DSL-enabled
`reload` includes the legacy file through the fallback and creates the main file; later `reload`s may then skip
the legacy file, so its rules may stop taking effect (migration behavior is not finalized).

## DSL Examples

```su
item = minecraft:egg -> 256
item = * -> 128
mod = thermal -> 1024
ore = ingotSteel -> 2048
material = steel -> 2048
item in [minecraft:egg, minecraft:snowball] -> 128
item = gregtech:gt.metaitem.01 && meta = 11305 -> 512
item = gregtech:gt.metaitem.01@11305 -> 512
item = minecraft:wool:14 -> 512
2 < size < 64 -> 256
tab = buildingBlocks -> 256
```

Actions can be chained to keep transforming the current result, e.g. `item = gregtech:gt.metaitem.01@11305 && ore = ingotSteel -> 1024`,
`material = steel && mod = gregtech -> 1024`, `ore = ingotSteel -> 512 -> *2`.

`material` is an optional match field: it only has a value when GregTech is loaded and the item can be resolved to a GT
material; when GT is not loaded, resolution fails, or the item is not a GT material item, every `material` condition
(including `!=` and list matches) is treated as not matched. Use the material registry name: native GT materials can use
names such as `steel`; use the `modid:name` format when you need to distinguish materials across mods, without treating
unverified concrete material IDs as examples. This does not promise support for every GT item.

The old `category` field is not needed on 1.12.2 and should not be used, e.g. `category = potion -> 32`,
`category = enchanted_book -> 16`.

## Client Display

Large stack counts are automatically scaled or abbreviated in inventory slots; version 0.2.4 adds `alwaysCompactNumbers`,
which forces capped compact text before fitting and any font scaling, e.g. `1-999`, `1K-99K`, `0.1M-99M`, `0.1B-2.1B`.

If abbreviated slot text is not enough context, enable the tooltip stack display option to show the current count and
max stack limit as `count/limit`.

## Configuration

After the first game or server launch, the configuration file is `config/stackupup.cfg`; its groups match the in-game
configuration screen. `/stackupup reload` does not re-read the startup inventory-capacity switch or blacklist; restart
after changing either setting.

- `general.maxStackSize`: global compatibility stack limit, default `64`; rule results and compatibility entry points are clamped to this value.
- `compat.vanilla.craftingSlotLimit`: workbench grid and crafting-result slot limit, default `64`. `0` keeps vanilla/default behavior; values above `0` use the custom limit. With `0`, the whole `mixins.stackupup.crafting.early.json` config is not queued, so `VanillaCraftingInventoryLimitMixin` is never registered and its method body takes no part in class transformation. The value is read from `config/stackupup.cfg` during the coremod phase; restart after changing it. This is mainly a Performance setting: holding Shift to batch-craft very large stacks can cause severe lag, not a balance switch. The effective limit can still be reduced by `general.maxStackSize` and item/recipe limits.
- `compat.nuclearcraft` has no setting that changes item stack limits. NuclearCraft speed/energy upgrades (`nuclearcraft:upgrade@0` / `@1`) default to 64; a wildcard rule such as `item = * -> 256` raises them too, so keep the original limit by writing `item = nuclearcraft:upgrade@0 -> 64` and `item = nuclearcraft:upgrade@1 -> 64` after the wildcard rule. See [docs/DSL-v2-规则示例.md](docs/DSL-v2-%E8%A7%84%E5%88%99%E7%A4%BA%E4%BE%8B.md#通配规则会放大模组自己声明的小上限) for the examples and the reason. Removing the item-limit setting does not affect NuclearCraft slot capacity, which capacity expansion handles.
- `compat.inventoryExpansion.enabled`: startup inventory-capacity expansion switch, default `true` for new or missing configuration (broad-default); an existing explicit `false` remains off, and setting `false` is a restart-time emergency fallback. When enabled it registers the structural capacity getter transformer (capacity getters declared by `IInventory` / `IItemHandler` / `Slot` implementations, including interface `default` methods and concrete method bodies on abstract classes) and queues optional capacity Mixin configs. When off, those optional capacity hooks are skipped; ItemStack rules, always-loaded early/baseline configs, and ordinary late configs remain. The dedicated `InventoryWriteLimitMixin` in `mixins.stackupup.baseline.early.json` still calls `resolveInventoryWriteLimit`; neither this switch nor `modIds` disables that writer-safety path.
- `debug.mergeLimitTrace`: diagnostic switch, default `false`. It logs each container merge slot-limit resolution for a single reproduction and does not change the resolved value; leave it off in normal play.
- `compat.inventoryStackLimitBlacklist.modIds`: selectively bypass capacity expansion for listed mods and skip their capacity-late configs; an empty list is a no-op. `/stackupup inspect` can suggest a candidate, but is not a safety proof.

The blacklist uses Forge `ownedPackages` and exact package boundaries for the actual receiver or supported public owner. Merely extending a listed superclass or implementing its interface does not automatically exclude an unlisted addon. Shared objects without a public owner, private delegates, and receiverless constructor paths can remain UNKNOWN. Startup fails if a loaded mod has no attributable packages; an ID for a mod that is not loaded has no effect. This is not a whole-mod disable switch. MixinBooter's `general.blacklistedConfigs`, by contrast, suppresses an entire named config (which may contain safety Mixins) and is not a capacity-only blacklist.

**Granularity note for `getSlotLimit`:** `getSlotLimit(int)` only affects the advertised side; real writes read the inventory's own `getInventoryStackLimit()`. The two usually agree because the same compatibility limit is written into both lanes, but the blacklist matches by owned package and a wrapper can live in a different mod than the inventory it wraps, for example McJtyLib's `NullSidedInvWrapper` / `FacedSidedInvWrapper` and RFTools' `ItemFilterInvWrapper` return a hardcoded `return 64;` with no forwarding, while the inventories behind them also hardcode 64 in `mcjty.rftools.*`. **Blacklisting only the inventory's mod (`rftools`) without the wrapper's mod (`mcjtylib`) therefore produces advertised > real**: free-space readouts look larger and a few insert attempts run for nothing, but no items are lost. Blacklist both to avoid it. This comes from source, production jar bytecode and caller code, not from runtime validation.

## Compatibility

StackUpUp usually works out of the box for mods that follow vanilla stack-size semantics. Mods that hard-code `64`,
bypass `ItemStack#getMaxStackSize()`, or implement custom inventory logic may need targeted patches.

The core safety rule is: **advertised capacity must not be larger than real write capacity.** Unknown `IItemHandler`
implementations are not dynamically expanded. Even when an unknown `IItemHandler#getSlotLimit()` literally returns 64,
that is not proof that the real write capacity can be raised. Advertising a higher value in that case lets vanilla push
too many items into storage that cannot actually accept them, which can cause truncation, item loss, or conflicts with the
mod's own overflow handling.

The current architecture combines a narrow coremod getter transformer with separated Mixin profiles. `StackUpUpCore`
registers `InventoryStackLimitTransformer` only when `compat.inventoryExpansion.enabled=true` and there is no detected
conflict. At class load it matches implementations that declare an `IInventory` / `IItemHandler` / `Slot` capacity getter,
regardless of namespace (so vanilla concrete classes are matched too), and replaces the literal `64` inside those
getters (`getInventoryStackLimit()I` including the 1.12 SRG name, `getSlotLimit(I)I`, `getSlotStackLimit()I`,
`getItemStackLimit(ItemStack)`) with a call-time policy lookup; **interface `default` methods and concrete method bodies on
abstract classes are rewritten too**, so implementations and subclasses that never override the getter inherit the expanded
capacity. Methods are skipped individually when abstract/native/static, and this mod's own package plus the config-managed
`InventoryCrafting` / `InventoryCraftResult` are excluded. It is not the removed broad dynamic ASM replacement layer and it
does not rewrite write methods. Through `IMixinConnector`,
`StackUpUpMixinConnector` always queues ordinary early and baseline early configs, and queues ordinary late configs when
the target mod is present. It adds `mixins.stackupup.capacity.early.json` and `mixins.stackupup.capacity.late.*.json` only
when expansion is enabled; `modIds` skips only capacity-late configs for listed mods.

Some registered late modules in the connector are listed below (ordinary and capacity configs are registered in separate tables); configs are queued only when the target mod is present, and registration does not verify its real write path:

- [Applied Energistics 2](https://github.com/AppliedEnergistics/Applied-Energistics-2) ([CurseForge](https://www.curseforge.com/minecraft/mc-mods/applied-energistics-2))
- [Applied Energistics 2 Supergiant](https://github.com/CleanroomMC/Applied-Energistics-2)
- [Actually Additions](https://github.com/Ellpeck/ActuallyAdditions) ([CurseForge](https://www.curseforge.com/minecraft/mc-mods/actually-additions))
- [Brandon's Core](https://github.com/bradleyq/BrandonsCore) ([CurseForge](https://www.curseforge.com/minecraft/mc-mods/brandons-core))
- [Colossal Chests](https://github.com/CyclopsMC/ColossalChests) ([CurseForge](https://www.curseforge.com/minecraft/mc-mods/colossal-chests))
- CyclopsCore
- [Ender IO](https://github.com/SleepyTrousers/EnderIO-1.5-1.12) ([CurseForge](https://www.curseforge.com/minecraft/mc-mods/ender-io))
- [GregTech CEu](https://github.com/GregTechCEu/GregTech) ([CurseForge](https://www.curseforge.com/minecraft/mc-mods/gregtech-ce-unofficial))
- [IndustrialCraft 2](https://www.curseforge.com/minecraft/mc-mods/industrial-craft)
- [Mantle](https://github.com/SlimeKnights/Mantle) ([CurseForge](https://www.curseforge.com/minecraft/mc-mods/mantle))
- [NuclearCraft: Overhauled](https://github.com/tomdodd4598/NuclearCraft) ([CurseForge](https://www.curseforge.com/minecraft/mc-mods/nuclearcraft-overhauled))
- [TechReborn](https://github.com/TechReborn/TechReborn) ([CurseForge](https://www.curseforge.com/minecraft/mc-mods/techreborn)), via [RebornCore](https://github.com/TechReborn/RebornCore) ([CurseForge](https://www.curseforge.com/minecraft/mc-mods/reborncore))
- [Refined Storage](https://github.com/refinedmods/refinedstorage) ([CurseForge](https://www.curseforge.com/minecraft/mc-mods/refined-storage))
- [Simple Storage Network](https://github.com/Lothrazar/StorageNetwork) ([CurseForge](https://www.curseforge.com/minecraft/mc-mods/simple-storage-network))
- [Integrated Dynamics](https://github.com/CyclopsMC/IntegratedDynamics) ([CurseForge](https://www.curseforge.com/minecraft/mc-mods/integrated-dynamics))
- [LimeLib](https://www.curseforge.com/minecraft/mc-mods/limelib)
- [Immersive Engineering](https://github.com/BluSunrize/ImmersiveEngineering) ([CurseForge](https://www.curseforge.com/minecraft/mc-mods/immersive-engineering))
- [RFTools](https://github.com/McJtyMods/RFTools) ([CurseForge](https://www.curseforge.com/minecraft/mc-mods/rftools)): new in 0.2.5.1; only one capacity config, `mixins.stackupup.capacity.late.rftools.json`, holding a safety patch for the Storage Scanner input slots. Its other containers follow from the shared interface-`default` rewrite and are not registered class by class.
- IC2 Classic: `mixins.stackupup.late.ic2classic.json` is an ordinary config queued when the mod is present. Its `SlotBaseMixin` caps the reported slot limit at native 64 and is not affected by the capacity switch or an `ic2` entry in `modIds`. The only IC2-related entry in the capacity table is `mixins.stackupup.capacity.late.ic2.json` (registered under mod id `ic2`); there is no `mixins.stackupup.capacity.late.ic2classic.json` file.
- Mystical Agriculture: **no dedicated capacity config since 0.2.5.1**: `mixins.stackupup.capacity.late.mysticalagriculture.json` and `MysticalAgricultureInventoryLimitMixin` are absent, and the config tables hold neither a capacity nor an ordinary entry. The registered target was the abstract base class `TileEssenceReprocessor`: it `implements ISidedInventory`, its getter body is a pure literal `bipush 64`, and none of the six concrete reprocessor subclasses (Inferium/Intermedium/Prudentium/Superium/Supremium/Ultimate) overrides it, so the structural transformer covers this path and the mixin only duplicates it. Capacity comes from the transformer with **no behaviour change**; the write side (`setInventorySlotContents`) still clamps against that same getter, so it needs no change. The maintainer had already tested the six essence reprocessors in-game without reproducing the oversized-insert issue, and that in-game result still covers this path only.
- RFTools: capacity-only, `mixins.stackupup.capacity.late.rftools.json` (registered under mod id `rftools`), with no ordinary config. **Capacity largely comes from the shared rewrite**: Modular Storage, the Storage Scanner and the other machines inherit `getInventoryStackLimit()` from `mcjty.lib.container.DefaultSidedInventory`, an interface `default` method returning a literal `return 64;`, which the transformer rewrites, so no per-class registration for those containers. **The single explicit patch is a safety one**: `StorageScannerTileEntity#update` pushes the leftover of an injection back into its input slot via `InventoryHelper.setInventorySlotContents(int stackLimit, int index, ItemStack stack)`, whose first parameter is a limit value that the method applies to `stack` after writing the slot, so with no routable storage an input stack above 64 was cut back to 64 on the next tick and the excess disappeared. `RftoolsStorageScannerLimitMixin` replaces that argument with the receiver's own `getInventoryStackLimit()` via `@ModifyArg(index = 0)` and rewrites no write method. **The maintainer has confirmed this fix in-game**; that covers this path only.
- libnine: new in 0.2.6. `mixins.stackupup.capacity.late.libnine.json` targets `L9AspectSlot` only. Its single capacity source is the no-argument `getSlotLimit()I`: Forge's `getSlotLimit(int)` just forwards to it, and both the post-write clamp in `setStackInSlot` and the empty-slot/merge capacity in `insertItem` read the same getter, so patching that one point raises the advertised value and the real write limit together. `InventoryStackLimitTransformer` only recognises the `(I)I` descriptor of `getSlotLimit`, while the literal sits in the unsupported no-argument overload, so this path cannot be covered by the transformer alone. The result is `min(compatibility limit, 127)`: libnine's `ByteUtils` writes item counts as a signed single byte, `L9AspectSlot#serBytes` uses that channel, anything from 128 up becomes a negative byte or gets truncated on read, and 127 is the lossless ceiling of that format. Other libnine consumers that serialise stacks through `ByteUtils` directly are outside this bound and keep the limit from their own getter.
- bdlib: new in 0.2.6. `mixins.stackupup.capacity.late.bdlib.json` covers `SimpleInventory`, `DataSlotInventory`, `InventoryItemAdapter` and the abstract class `TileBaseProcessor`. The `getInventoryStackLimit()` forwarding body that scalac generates for these four classes is only `invokestatic BaseInventory$class.getInventoryStackLimit` and declares no `BIPUSH 64` of its own; the literal lives in the companion static helper, which neither implements `IInventory` nor falls inside the transformer's rewrite scope, so the transformer cannot reach this path. The mixin takes effect only when `original == 64`: `getInventoryCompatibilityStackSize` checks the receiver blacklist first and then calls `InventoryStackLimitHook.resolveInventoryStackLimit`, so a subclass that explicitly returns a smaller limit is unaffected. bdlib's own setter only assigns and performs no second clamp against the limit, so raising this getter does not make advertised capacity exceed real write capacity.
- Retro Sophisticated Backpacks: new in 0.2.6. `mixins.stackupup.capacity.late.retrosophisticatedbackpacks.json` targets `BackpackItemStackHandler#getStackLimit(int, ItemStack)`. Its original return value is the limit of the stack already in the slot x the backpack upgrade multiplier; an empty slot holds `ItemStack.EMPTY`, which resolves to `Items.AIR`'s 64, so empty-slot capacity was always 64x the multiplier while the GUI advertises the item resolved limit x the multiplier. Both sides multiply by the same factor, so the two cancel out and the "advertised must not exceed real writes" invariant breaks as soon as any item has an effective limit above 64. The mixin replaces the left operand of that multiplication with the offered item's dynamic limit in the empty-slot case only, yielding offered item dynamic limit x backpack upgrade multiplier; a non-empty slot keeps RSB's original return value untouched, so the upgrade-multiplier semantics stay the same. The multiplier is derived as a quotient from the original value, with no `BackpackWrapper` field access and no hardcoded 64. The advertised-side gap on the parent class `getSlotLimit` is not this mixin's responsibility.
- Farmer's Delight Legacy: there is no dedicated Mixin config. Its Basket, Cabinet, Cooking Pot, and Skillet are concrete `IInventory` implementations whose capacity getter only returns the literal `64`, so the structural transformer described above rewrites them at class load. This does not cover every inventory in that mod or prove real write capacity.

These are source registration/target details, not third-party runtime validation or blanket compatibility promises.

### MixinBooter config-level blacklist

`compat.inventoryStackLimitBlacklist.modIds` selectively bypasses capacity expansion. MixinBooter's blacklist instead
suppresses a whole Mixin config and may disable safety behavior in that config. Use it only when the entire config should
be disabled; edit `config/mixinbooter.cfg` and add its file name to `blacklistedConfigs` in the `general` section:

```
general {
    # Mixin configurations that should never be loaded.
    S:blacklistedConfigs <
        mixins.stackupup.late.enderio.json
     >
}
```

- The entry is the **config file name** (including `.json`), not a toggle name. MixinBooter matches the whole string
  exactly, so `enderio` or `EnderIO` will not match.
- Restart the game or server afterwards: MixinBooter reads this config and applies the blacklist during the coremod
  phase, so a runtime reload such as `/stackupup reload` will neither apply nor undo it.
- Only the named config is suppressed; ordinary and capacity configs for the same mod are separate, so blacklisting
  one does not automatically suppress the other. Restart after changing it. Do not blacklist
  `mixins.stackupup.early.json` or `mixins.stackupup.baseline.early.json`, as that disables base or dedicated writer-safety paths.

The source currently registers 5 ordinary late configs (4 `modules` entries + 1 `classicModules` entry); they are not
affected by the capacity switch or `modIds`:

```
mixins.stackupup.late.ae2.json
mixins.stackupup.late.enderio.json
mixins.stackupup.late.gregtech.json
mixins.stackupup.late.ic2classic.json
mixins.stackupup.late.nuclearcraft.json
```

A separate table registers 19 capacity late configs (`capacityModules`). The two tables are independent and do not map
one-to-one; capacity configs are queued only when inventory expansion is enabled:

```
mixins.stackupup.capacity.late.actuallyadditions.json
mixins.stackupup.capacity.late.ae2.json
mixins.stackupup.capacity.late.ae2supergiant.json
mixins.stackupup.capacity.late.bdlib.json
mixins.stackupup.capacity.late.brandonscore.json
mixins.stackupup.capacity.late.colossalchests.json
mixins.stackupup.capacity.late.cyclopscore.json
mixins.stackupup.capacity.late.enderio.json
mixins.stackupup.capacity.late.ic2.json
mixins.stackupup.capacity.late.immersiveengineering.json
mixins.stackupup.capacity.late.integrateddynamics.json
mixins.stackupup.capacity.late.libnine.json
mixins.stackupup.capacity.late.limelib.json
mixins.stackupup.capacity.late.mantle.json
mixins.stackupup.capacity.late.nuclearcraft.json
mixins.stackupup.capacity.late.refinedstorage.json
mixins.stackupup.capacity.late.retrosophisticatedbackpacks.json
mixins.stackupup.capacity.late.rftools.json
mixins.stackupup.capacity.late.techreborn.json
```

For implementation notes, see [docs/StackUpUp-实现与兼容性说明.md](docs/StackUpUp-%E5%AE%9E%E7%8E%B0%E4%B8%8E%E5%85%BC%E5%AE%B9%E6%80%A7%E8%AF%B4%E6%98%8E.md) (Chinese).

## Differences From StackUp

Compared with StackUp, StackUpUp targets Minecraft **1.12.2**, uses **DSL v2** rules designed for item IDs, metadata,
Ore Dictionary names, and creative-tab matching, centers compatibility on **MixinBooter + Mixin**, and adds client display
scaling, abbreviation, and tooltip support for very large stack counts.

## Development And Verification

**The build requires JDK 25 and Gradle 9.2+.** Minecraft is wired in through RetroFuturaGradle (RFG) **2.0.2**, whose
plugin classes are compiled to class file 69 (Java 25) and which itself requires Gradle >= 9.2. Running Gradle on JDK 21
or lower fails during configuration (`UnsupportedClassVersionError: com/gtnewhorizons/retrofuturagradle/UserDevPlugin
... class file version 69.0`); the build never starts. The bundled wrapper is Gradle 9.4.0, which satisfies the
minimum, so no wrapper change is needed.

This constrains the **Gradle JVM used for builds** only: the project Java toolchain stays pinned to 8
(`build-logic/convention/src/main/kotlin/jvm.gradle.kts:9`), and the dev client is launched by that Java 8 toolchain.
The mod's runtime requirements are unchanged.

Common verification commands (with `JAVA_HOME` pointing at JDK 25):

```powershell
.\gradlew.bat test
.\gradlew.bat compileTestKotlin
.\gradlew.bat spotlessCheck
```

The repository also includes local development auto-test tasks for server and client rule checks.
See [docs/runServer-自动化回归.md](docs/runServer-%E8%87%AA%E5%8A%A8%E5%8C%96%E5%9B%9E%E5%BD%92.md) (Chinese).

## Origin

StackUpUp descends from [StackUp](https://github.com/asiekierka/StackUp)
([CurseForge](https://www.curseforge.com/minecraft/mc-mods/stackup), LGPLv3).
