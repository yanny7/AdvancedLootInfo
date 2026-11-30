# ali/fabric/CLAUDE.md

Guidance for `ali/fabric` (`com.yanny.ali.fabric`) — ALI's Fabric loader entry point. See `ali/CLAUDE.md` for the mod logic this glues into, and `aci/CLAUDE.md`'s "platform" section for the `ICorePlatformHelper`/`Services` abstraction being implemented here.

## Entry points

- `CommonAliMod implements ModInitializer` — holds `static final Server SERVER`.
- `ClientAliMod implements ClientModInitializer` — holds `static final Client CLIENT`.
- `FabricCommonBusSubscriber`/`FabricClientBusSubscriber` — wire Fabric lifecycle events (`SERVER_STARTED`, `SERVER_STOPPING`, `END_DATA_PACK_RELOAD`) — the scan in its own `ali:after_mods` phase of `SERVER_STARTED`, after the default one, since mods fill `VillagerTrades` or their own trade data in the lifecycle events up to and including that one (Bumblezone on every world load, Wandering Traders on `SERVER_STARTED`) and listener order otherwise follows mod init order; it runs after `nextTickTime` is set, so a dedicated server's watchdog counts it like Forge's — and register a fake-loot-table `IdentifiableResourceReloadListener` delegating to `SERVER.getFakeLootDataManager()` (see `ali/CLAUDE.md`'s `configuration`/`datagen` section for `FakeLootDataManager`).

## Platform + networking implementation

- `platform.FabricPlatformHelper implements IPlatformHelper` — loot pools via the `MixinLootTableFabric` accessor mixin, plugin discovery via Fabric `EntrypointContainer`s for key `"ali"` (memoized with `Suppliers.memoize`, like Forge's — `getPlugins` is called both by `PluginManager` at startup and by ALICompat's Porting Lib GLM driver per server registry build, and an unmemoized scan re-instantiates every plugin and re-logs the discovery each time), config dir and mod display names via `FabricLoader`, plus `SpawnEggItem.byId`/`Gson.fromJson` helpers for loot-table parsing.
- `network.{Client,Server,NetworkUtils}` — implement `ali.network.AbstractClient`/`AbstractServer` (see `ali/CLAUDE.md`'s networking section) using `ServerPlayNetworking`/`ClientPlayNetworking` over 4 `ResourceLocation` channel IDs.

## Mixins

`MixinLootTableFabric` (accessor), `MixinMinecraft` (clears the client's `EntityStorage` on `setLevel` and on `clearLevel`, the disconnect path, which Forge covers with `LevelEvent.Unload`), plus accessors for Fabric API's builtin custom ingredients (`MixinCombinedIngredient`, `MixinDifferenceIngredient`, `MixinNbtIngredient`).

## Fabric-only compat plugins

`plugin/` holds third-party compatibility that's genuinely Fabric-only because it targets Fabric-specific APIs — don't try to port these to `ali/forge` without checking whether the target API even has a Forge equivalent:
- `FabricPlugin` + `FabricIngredientTooltipUtils` — registers Fabric API's `Ingredient.getCustomIngredient()` (the injected `FabricIngredient` interface) as the ingredient unwrapper, and value tooltips for the Any/All/Difference/Nbt builtins. Every custom ingredient loaded from JSON or a packet arrives in the same wrapper, `CustomIngredientImpl` (`CustomIngredient.toVanilla`), so exact-class ingredient dispatch cannot tell them apart; unwrapped, a mod's `CustomIngredient` is rendered by the value tooltip registered for its own class. One that is also an `Ingredient` matches the `Ingredient` value tooltip and goes back through `getIngredientTooltip`; one with no value tooltip gets the auto-detected JSON tooltip of its wrapper (`getMissingIngredientTooltip`). LootJS compat itself lives in `ali/common-lootjs` (see `ali/common-lootjs/CLAUDE.md`).

Per-target-mod compatibility is **not** here — it ships in the separate ALICompat jar, see `alicompat/CLAUDE.md`. Neither is the Global Loot Modifier path: Fabric has no GLM machinery of its own, so ALI reads Porting Lib's, and that whole driver lives in ALICompat's `portinglib` source set. Without that optional jar a Fabric client shows loot unmodified by any GLM.

## Boilerplate vs genuine glue

`CommonAliMod`/`ClientAliMod`, `NetworkUtils` registration, and the `PlatformHelper` scaffolding (config dir, plugin loading) are structurally identical rewrites of the same contract implemented independently in `ali/forge` — treat changes here as needing a mirrored change there, not a shared refactor (there's no shared loader-glue base class). Genuinely loader-specific and non-portable: the mixins (loader-specific class shapes — e.g. `LootTable`'s pool field differs Fabric vs Forge), the `FakeLootDataManager` reload-listener wiring, and the third-party compat plugins above.

## Gametest

The `gametest` source set (see `ali/CLAUDE.md`'s gametest section) is its own small mod, `ali_gametest`, whose `fabric.mod.json` registers the test class under the `fabric-gametest` entrypoint. The `gametest` loom run is a `server()` run with `-Dfabric-api.gametest`, which makes Fabric API start the GameTest server instead of the dedicated one and write a JUnit report to `build/gametest/report.xml`; the test uses Fabric API's empty structure (`FabricGameTest.EMPTY_STRUCTURE`).
