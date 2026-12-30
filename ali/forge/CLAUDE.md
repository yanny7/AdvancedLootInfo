# ali/forge/CLAUDE.md

Guidance for `ali/forge` (`com.yanny.ali.forge`) — ALI's Forge loader entry point. See `ali/CLAUDE.md` for the mod logic this glues into, and `aci/CLAUDE.md`'s "platform" section for the `ICorePlatformHelper`/`Services` abstraction being implemented here. See also `ali/fabric/CLAUDE.md` and `ali/neoforge/CLAUDE.md` — the loader modules implement the same contract independently; there's no shared loader-glue base class, so a change to one commonly needs a mirrored change to the others.

## ⚠️ Not built on this branch

`forge_enabled=false` in `gradle.properties`, so `settings.gradle` never includes `ali:forge` — Forge has been dropped on `1.21.11` in favour of NeoForge. The sources are still here but were **not ported to 1.21.11** and would not compile if the flag were flipped on: `ForgePlatformHelper` still `@Override`s a `getLookupProvider()` that no longer exists on `IPlatformHelper`, and `AliMod.onAddReloadListener` still calls the no-arg `SERVER.getFakeLootDataManager()` (now `getFakeLootDataManager(HolderLookup.Provider)`). Treat everything below as a description of the last working (1.21.1) state, and port from `ali/neoforge` if Forge is ever revived here.

## Entry point

Single `AliMod` (`@Mod`). Its static initializer builds the `SimpleChannel` (`net.minecraftforge.network.ChannelBuilder.named(...)`, int protocol version `3`, `.optional()`), constructs `SERVER`, and registers message handlers via `network.NetworkUtils`. The constructor wires `FMLJavaModLoadingContext` mod-bus listeners (`DataGeneration::generate`, common/client setup → `PluginManager`) and registers itself on `MinecraftForge.EVENT_BUS` for `@SubscribeEvent onAddReloadListener(AddReloadListenerEvent)`, which publishes `event.getRegistries()` into `ForgePlatformHelper.PROVIDER` (the backing store for `getLookupProvider()`) and registers `SERVER.getFakeLootDataManager()` as a reload listener (see `ali/CLAUDE.md`'s `configuration`/`datagen` section for `FakeLootDataManager`).

`ForgeCommonBusSubscriber` and `ForgeClientBusSubscriber` are the Forge-bus halves (server start/stop; client level unload and login/logout). The server-start scan runs on `ServerStartedEvent` at `EventPriority.LOWEST`, after other mods' listeners, since a mod may still fill `VillagerTrades`, its own trade data or loot data up to that event; the dedicated server's watchdog is already running then and counts the scan towards `max-tick-time`. `ForgeClientModBusSubscriber` (mod bus, client only) registers the identity factory for `ScrollableTooltip` that JEI on Forge needs (see `aci/CLAUDE.md`); it is a separate `Dist.CLIENT` class because the event references client-only types.

## Platform + networking implementation

- `platform.ForgePlatformHelper implements IPlatformHelper` — `getPlugins` (annotation scanning: `ModFileScanData`/`@AliEntrypoint` ASM type match, memoized with `Suppliers.memoize`), `getConfiguration` (`FMLPaths.CONFIGDIR`), `getLookupProvider` (returns the mutable static `PROVIDER` set from `AddReloadListenerEvent` — `null` until that event first fires), `getSpawnEggItem` (`ForgeSpawnEggItem.fromEntityType`, the one place a Forge-specific class is genuinely required; `ali/neoforge` uses vanilla `SpawnEggItem.byId`), `getModName` (the display name from `ModList`).
- `network.{Client,Server,NetworkUtils}` — the same 4 messages as `ali/fabric`, registered for their one direction through `SimpleChannel.messageBuilder(type, id, NetworkDirection.PLAY_TO_CLIENT/PLAY_TO_SERVER).codec(...).consumerNetworkThread(...).add()` and sent via `PacketDistributor.PLAYER.with(player)`/`PacketDistributor.SERVER.noArg()`, using Forge's `CustomPayloadEvent.Context` handler signature (with the `setPacketHandled(true)` boilerplate Fabric doesn't need). The messages are `CustomPacketPayload`s owned by `ali/common` with `StreamCodec<RegistryFriendlyByteBuf, ...> CODEC`, which a `PLAY_*` direction's builder takes as it is. Never `consumerMainThread`: it wraps `enqueueWork`, and `CoreClientRegistry.registerData` blocks the main thread waiting for that very data.

## Mixins

`ali.forge.mixins.json` (all in `mixin/`):

- `MixinMinecraftServer` — `reloadResources` TAIL → `PluginManager.reloadServer()` + `SERVER.readLootTables(server.reloadableRegistries())`.
- `MixinLootModifier` — `@Accessor` for `LootModifier.conditions`.
- `MixinForgeInternalHandler` — `@Invoker` (with `remap = false`) for the package-private static `ForgeInternalHandler.getLootModifierManager()`, the only way to enumerate loaded GLMs.
- `MixinCompoundIngredient`/`MixinDifferenceIngredient`/`MixinIntersectionIngredient`/`MixinPartialNBTIngredient`/`MixinStrictNBTIngredient` — `@Accessor` interfaces over Forge's `common.crafting.ingredients` classes, read by `plugin/ForgeIngredientTooltipUtils`. Note the package is `...crafting.ingredients` on this branch (it was `...crafting` on `1.20.1`), and `PartialNBTIngredient.items` is a `List`, not a `Set`.

This is a *smaller* set than `ali/neoforge`'s, which also needs accessors for `LootTableIdCondition`/`CanItemPerformAbility`/`AddTableLootModifier`: on Forge those conditions are records whose components are public (`cond.id()`, `cond.action()`), so `ForgePlugin` reads them directly.

## Forge-only compat plugins

`plugin.ForgePlugin` — Forge-specific GLM glue mirroring `ali/neoforge`'s `plugin/` package but targeting Forge's native GLM API (`ali/CLAUDE.md`'s `plugin/glm` package is the loader-agnostic half). `ForgePlugin` (`@AliEntrypoint`, mod id `forge`) registers the `CanToolPerformAction`/`LootTableIdCondition` condition tooltips, the five ingredient tooltips below, the loot-context preparer that writes the page's table id through `LootContext.setQueriedLootTableId` (which is what lets the probe decide `LootTableIdCondition` — the carrier is loader-specific, so `ali/common` cannot register it), and the GLM bridge over `MixinForgeInternalHandler.getLootModifierManager()`. The bridge collects adapters from every loaded plugin that is an `IGlobalLootModifierPlugin`.

Per-target-mod compatibility is **not** here — it ships in the separate ALICompat jar (`alicompat/CLAUDE.md`), which is also where the reflective accessor toolkit those shims are written against lives. Nothing targets Forge on this branch: neither Farmer's Delight nor Porting Lib has a Forge build for 1.21.1.

Forge's custom ingredients extend `AbstractIngredient extends Ingredient`, so they dispatch through plain `registerIngredientTooltip(Class, ...)` — no unwrapper hook, unlike NeoForge (see `ali/neoforge/CLAUDE.md`). Forge 1.21.1 has **no** `BasicItemListing`, so unlike `1.20.1` and unlike NeoForge there is no item-listing registration here; don't port that part back.

`compatibility/` holds only a `package-info`: REI was disabled for Forge (`forge_rei_enabled=false`; no `run*Forge*` task is generated at all now), and `@REIPluginClient` is loader-specific so it cannot live in `ali/common-rei` — a `compatibility.ReiCompatibilityWrapper` must be (re)added if that flag is ever flipped on, mirroring `ali/neoforge`'s. `awi/forge` is in the same state for the same reason.

## Boilerplate vs genuine glue

The `AliMod` entrypoint shape, `NetworkUtils` registration, and `ForgePlatformHelper` scaffolding are the Forge-side rewrite of the same contract `ali/fabric` implements. Genuinely loader-specific: the mixins (Forge's internal-handler/GLM class shapes differ from NeoForge's), the reload-listener wiring, and the Forge-only compat plugins above.

## Gametest

The `gametest` source set (see `ali/CLAUDE.md`'s gametest section) is wired into the `gametest` loom run differently from Fabric:

- The run sets `environment "gametestserver"` together with `forgeTemplate "gameTestServer"`. Loom takes the launch target from `launch.cfg` by environment, so `server()` would start the dedicated server (`forgeserveruserdev`), which stops at the EULA and never exits.
- A per-run `mods { main { … } }` puts the gametest source set into the `ali` mod, so Forge scans its annotations; outside this run the classes do not exist. The plugin in it, `GameTestPlugin`, therefore reports `ali` as its mod id — plugins of a mod that is not loaded are skipped.
- `forge.enabledGameTestNamespaces=ali` enables the test. On Forge 1.21.1 that property filters test **batches** by prefix, so the test keeps the `ali.` prefix `@GameTestHolder("ali")` gives it (`@GameTestDontPrefix` would put it into `defaultBatch`, which the filter drops), and names its template by full id, `ali:empty`, since a template without `:` gets no namespace. The structure is `data/ali/structure/empty.nbt`; Forge ships no empty structure.
- Forge's `GameTestServer` never posts `ServerStartingEvent`, only `ServerStartedEvent`; the production scan in `ForgeCommonBusSubscriber` listens on the latter, so it runs there as well.
- The loader's own fixtures are the global loot modifiers (`ali/neoforge` carries the same set over NeoForge's GLM API): `GameTestLootModifiers` registers three codecs (`ali:gametest_add_item`, `ali:gametest_remove_item`, `ali:gametest_unadapted`), `GameTestPlugin` adapts the first two and leaves the third to auto-detection, and the datapack under `src/gametest/resources/data/` binds them to test tables, a block page, an entity page, the player's page and no page at all. The wrapper adds the `show_unbounded_global_loot_modifiers` variant, which has nothing to show on Fabric.
