# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository. It's the top of a tree of `CLAUDE.md` files — read the child doc for whatever subsystem you're actually touching; this file only covers what's true repo-wide.

## Documentation tree

```
CLAUDE.md                      — this file: repo layout, module map, commands, versioning
aci/CLAUDE.md                  — shared core library mod: plugin-manager base, tooltip tree system, language wiring
aci/fabric/CLAUDE.md           — ACI's Fabric loader wrapper (no mod logic; datagen + metadata only)
aci/forge/CLAUDE.md            — ACI's Forge loader wrapper (no mod logic; datagen + metadata only)
aci/neoforge/CLAUDE.md         — ACI's NeoForge loader wrapper (no mod logic; datagen + metadata only)
ali/CLAUDE.md                  — ALI mod: loot/trade data-scan, plugin wiring, config schema, GLM, mod-compat shims, networking (canonical), gametests
ali/common-emi/CLAUDE.md       — canonical EMI/JEI/REI viewer-integration pattern (shared by all 6 common-<viewer> modules) + EMI specifics
ali/common-jei/CLAUDE.md       — JEI specifics (references ali/common-emi/CLAUDE.md for the shared pattern)
ali/common-rei/CLAUDE.md       — REI specifics: Category/Display split, filler/predicate registration
ali/common-lootjs/CLAUDE.md    — optional LootJS compatibility module (not built on this branch)
ali/fabric/CLAUDE.md           — ALI's Fabric loader glue
ali/forge/CLAUDE.md            — ALI's Forge loader glue (not built on this branch)
ali/neoforge/CLAUDE.md         — ALI's NeoForge loader glue (incl. the GLM bridge and the loom-generated accesswidener → accesstransformer conversion)
awi/CLAUDE.md                  — AWI mod: worldgen data-scan (incl. material-rule reverse engineering), plugin wiring, networking (mirrors ali/CLAUDE.md)
awi/common-emi/CLAUDE.md       — EMI specifics for AWI (references ali/common-emi/CLAUDE.md)
awi/common-jei/CLAUDE.md       — JEI specifics for AWI
awi/common-rei/CLAUDE.md       — REI specifics for AWI
awi/fabric/CLAUDE.md           — AWI's Fabric loader glue
awi/forge/CLAUDE.md            — AWI's Forge loader glue (not built on this branch)
awi/neoforge/CLAUDE.md         — AWI's NeoForge loader glue (references ali/neoforge/CLAUDE.md)
alicompat/CLAUDE.md            — ALICompat mod: ALI compatibility for mods that ship no ALI plugin of their own
```

On this `26.3` branch `forge_enabled`, `emi_enabled` and `lootjs_enabled` are all `false`, so `ali/forge`, `awi/forge`, `ali/common-emi`, `awi/common-emi` and `ali/common-lootjs` are **not part of the build** (see "Module layout" below). Their sources and docs are still in the tree; the Forge ones in particular have *not* been ported and would not compile as-is. `rei_enabled` is `true`: `ali/common-rei`/`awi/common-rei` build on Fabric and NeoForge (`forge_rei_enabled` stays `false`, so Forge still gets neither).

Cross-cutting mechanisms are documented **once**, in whichever doc owns them, and referenced (not restated) everywhere else: the tooltip tree system lives in `aci/CLAUDE.md`; the recipe-viewer integration pattern lives in `ali/common-emi/CLAUDE.md`; the networking pattern lives in `ali/CLAUDE.md` (AWI's is a byte-for-byte structural mirror, documented as a diff in `awi/CLAUDE.md`). When editing one of these, check whether the change belongs in the canonical doc or a per-instance one before writing anything.

## Repo/branch layout

This is a single mod (source: `https://github.com/yanny7/AdvancedLootInfo`) developed across multiple Minecraft versions in parallel, one version per git branch (`1.19.2`, `1.20.1`, `1.21.1`, `1.21.11`, `26.1.2`, `26.2`, `26.3`, `master` for the latest/in-development version, plus archived `archive/<version>` branches). Branches are typically worked on as separate checkouts, one per Minecraft version — read `minecraft_version` in the repo-root `gradle.properties` to know which version the current checkout is (this one, `ali_26_3/`, is the `26.3` branch).

The mod's architecture, package layout, and plugin model described across this doc tree are identical across all these branches — they should stay accurate regardless of which version branch they're read from. What legitimately differs per branch:
- Which loaders are available/enabled (see Module layout below): Fabric on every branch, Forge from `1.19.2` on, NeoForge from `1.21.1` on (Forge support has been getting phased out on newer branches in favor of NeoForge). On this `26.3` branch, ALI, AWI, ACI and ALICompat ship `fabric`+`neoforge` only.
- Which ALICompat target mods have a build for the branch's Minecraft version, hence `compat_mods` and the `<slug>_<loader>_dep` coordinates in `gradle.properties`.
- Loader/dependency versions in `gradle.properties` (`minecraft_version`, `forge_version`, `fabric_version`, `neoforge_version`, EMI/JEI/REI/architectury versions, etc.).
- Minor Minecraft-API glue inside `fabric`/`forge`/`neoforge` modules and datagen.

### Porting between branches

Changes travel **one step up the chain at a time** — each branch merges from the one below it (`git merge origin/<lower>`), never by skipping. Which branch sits below which follows the Minecraft version order; read `minecraft_version` in each checkout rather than assuming a fixed list, since branches are added and archived over time.

A merge moves code, not decisions. It is finished when ACI, ALI and AWI compile on the target branch and the user has committed it — **shim work is not part of it**:

- In `gradle.properties`, the generated target-mod block — `compat_mods` and the `<mod>_<loader>_dep` lines — is resolved silently in favour of the target branch (`ours`), with no attempt to reconcile it. `scripts/supported_mods.json`, which lists the mods themselves, is Minecraft-version-agnostic and merges like any other file. Every `_dep` pins a CurseForge file id or maven artifact versions for one specific Minecraft version, so a value merged down from a lower branch is wrong here by construction, and `compat_mods` states what this branch has actually ported. The rest of the file (loader versions, viewer versions, enabled platforms) conflicts like any other code and is resolved on its merits.
- An ALICompat shim whose source arrives this way is **dormant**: its files are present, its slug is absent from `compat_mods`, and nothing compiles it. That is the correct end state of a merge (see `alicompat/CLAUDE.md`).
- Activating those shims is a separate pass, run after the merge commit exists. It starts by repinning the target mods (`check_versions.py --update`) and then re-deriving each shim's class list against the jar for *this* Minecraft version — target-mod classes move, get renamed and disappear between versions, so only the shape of a shim ports, never its contents. A shim is activated together with its ALICompat gametest golden files, regenerated on this version (see `alicompat/CLAUDE.md`).

Doing both in one step hides which failure came from the merge and which from a target mod's API change, and leaves no commit to fall back to.

## Project overview

This is a Minecraft mod monorepo built on the **Architectury MultiLoader template**. It produces two related but independently-versioned recipe-viewer mods:

- **ALI** (`AdvancedLootInfo`, group `com.yanny.ali`) — a recipe-viewer (EMI/JEI/REI) plugin that displays detailed information about loot tables and villager trades. See `ali/CLAUDE.md`.
- **AWI** (`AdvancedWorldgenInfo`, group `com.yanny.awi`) — a recipe-viewer plugin that displays worldgen information. See `awi/CLAUDE.md`.

Both mods depend on a third, **ACI** (`AdvancedCoreInfo`, group `com.yanny.aci`, under `aci/`) — a library mod providing the generic, mod-agnostic building blocks (plugin manager, tooltip tree builder, registries, widgets) that ALI and AWI each specialize. It ships as its own jar and is a **mandatory** dependency of both, so users install three jars. See `aci/CLAUDE.md`.

A fourth jar, **ALICompat** (`ALICompat`, group `com.yanny.alicompat`, under `alicompat/`), is **optional**: it carries ALI compatibility for third-party mods that ship no ALI plugin of their own. It is a single ALI plugin whose per-target-mod shims are gated on the target mod being loaded. See `alicompat/CLAUDE.md`.

## Module layout

Each mod (`ali/`, `awi/`, `aci/`) follows the same subproject pattern:

- `common` — platform-agnostic mod logic (loader-independent). Depends on `aci:common`.
- `common-emi`, `common-jei`, `common-rei` — optional integrations for each supported recipe viewer, enabled independently via `gradle.properties` flags (`<viewer>_enabled` + `<platform>_<viewer>_enabled`).
- `common-lootjs` (ALI only) — optional LootJS compatibility module.
- `fabric`, `forge`, `neoforge` — per-loader entry points/glue code. Both ALI and AWI ship whichever of these are enabled on the current branch; on this branch that is `fabric` and `neoforge` only.

`alicompat` has `common` + the loader modules too, plus one extra source set per target mod (`<loader>/src/compat/<slug>/`) — see `alicompat/CLAUDE.md`.

`aci` has only `common` + the loader modules — no viewer or compat subprojects, since it registers nothing with a recipe viewer. Its loader modules carry no mod logic (no platform-service implementation, and no mixins except `aci/forge`'s one workaround for a Forge bug, see `aci/forge/CLAUDE.md`); they exist to shadow `aci:common` into a loadable jar and to ship `aci.accesswidener` (see `aci/CLAUDE.md`). `ali:common`/`awi:common` compile against `aci:common` directly (`implementation project(":aci:common")`). The ALI/AWI/ALICompat loader modules take it through architectury's `common` configuration (compile and dev classpath, never `shadowCommon`) plus `runtimeOnly project(":aci:<loader>")` for the runtime — `aci:common` is deliberately **not** in their `commonProjects` list, so `com.yanny.aci.*` is not duplicated inside their jars.

Every ACI/ALI/AWI module that compiles mixins sets `loom { mixin { useLegacyMixinAp = true; defaultRefmapName = "<mod>[.<module>].refmap.json" } }`. Loom's default (annotation processor off, mixin targets remapped straight into the bytecode) ships no refmaps, and a Forge or NeoForge mod dev environment depending on ALI/AWI cannot apply their mixins without them.

Which optional subprojects get included is controlled entirely by `settings.gradle` reading flags from `gradle.properties` (e.g. `emi_enabled`, `jei_enabled`, `rei_enabled`, `lootjs_enabled`, `fabric_enabled`, `forge_enabled`, `neoforge_enabled`). A loader is enabled only when it is listed in `enabled_platforms` **and** its `<loader>_enabled` is `true` — `enabled_platforms` may keep naming a loader a branch no longer builds, and the python scripts and generated run configurations below follow the same rule. The root `build.gradle` further gates per-project availability with `<platform>_<viewer>_enabled` properties and wires in the correct `commonProjects` dependency list for each loader module.

## Platform abstraction pattern

Loader-specific behavior is isolated via a `ServiceLoader`-based expect/actual pattern:

- `common` modules declare a `services` interface (e.g. `com.yanny.ali.platform.services.IPlatformHelper`) and a static accessor (`com.yanny.ali.platform.Services.getPlatform()`).
- Each `fabric`/`forge`/`neoforge` module provides the concrete implementation and registers it via `META-INF/services`.
- Never call Fabric-, Forge-, or NeoForge-specific APIs directly from a `common` module — go through the platform service interface instead. The one sanctioned exception is depending on `fabric-loader` in `common` build scripts purely to get `@Environment` annotations/mixin support — do not use other Fabric loader classes from `common`.

See `aci/CLAUDE.md`'s `platform` section for the shared `ICorePlatformHelper` contract, and `ali/fabric/CLAUDE.md`/`ali/neoforge/CLAUDE.md`/`awi/fabric/CLAUDE.md`/`awi/neoforge/CLAUDE.md` for the concrete per-loader implementations (plus the unbuilt `ali/forge/CLAUDE.md`/`awi/forge/CLAUDE.md`).

## Plugin/extension architecture

Both ALI and AWI expose a plugin API (`com.yanny.<mod>.api.IPlugin`, discovered via `Services.getPlatform().getPlugins()`) so other mods can register their own loot/worldgen compatibility without needing a recipe-viewer-specific integration. Classes annotated `@AliEntrypoint` / equivalent are the registered extension points.

Core flow, per mod (see `ali/CLAUDE.md` / `awi/CLAUDE.md` for the concrete instantiation):
- `manager.PluginManager` (extends `aci`'s `CorePluginManager`) drives three registries built from all discovered `IPlugin`s: `CommonRegistry` (shared/common-side registration), `ClientRegistry` (client-only rendering/widget registration), `ServerRegistry` (server-side data collection built per `ServerLevel`).
- `plugin/server` — turns domain entries (loot-table entries/functions/conditions/ingredients for ALI; worldgen types for AWI) into `TooltipBuilder`/`TooltipNode` trees (the generic tooltip tree model lives in `aci.tooltip`, documented in full in `aci/CLAUDE.md`).
- `plugin/client` — client-side widget/rendering utilities.
- ALI additionally has `plugin/glm` (Global Loot Modifier compatibility) — see `ali/CLAUDE.md`. The reflective accessor toolkit third-party compat shims are written against lives in `alicompat/common`'s `accessor` package — see `alicompat/CLAUDE.md`.

Server-collected data is sent to the client over custom networking (`network` package). **Only the transfer is on demand**: the whole data tree is built eagerly on the server thread at server start by `AbstractServer.readLootTables`/`readWorldgenInfo`, and ALI rebuilds it on datapack/tag reload, and the recipe viewer's `RequestLootDataMessage`/`RequestWorldgenDataMessage` merely starts streaming the already-built, gzipped chunks to that client. Scan cost is therefore server-startup cost — it is never deferred until a viewer asks. See `ali/CLAUDE.md`'s networking section (canonical) and `awi/CLAUDE.md`'s (the same pattern, diffed).

Client and server are assumed to run the same versions of ACI, ALI, AWI and every plugin. The payload is decoded against the client's own registrations — translation keys by their index in a sorted dictionary, node types by id, tooltips by palette id — so a mismatch garbles or breaks the data, and making a mismatched pair partially work is not a goal: no code compensates for one.

Mod compatibility for ALI's built-in loot categories is data-driven: `ali_config.schema.json` documents the datapack-based configuration format (loot categories, ingredients, tags) that ALI's `configuration`/`datagen` packages read and generate — see `ali/CLAUDE.md`. AWI's config surface is much smaller: `AwiConfig` (`configVersion`, `tooltipColors`, `logMoreStatistics`, `showInGameNames`, `showConfigConditionalBlocks`, `showCharts`, `disableTooltipScrolling`, `spawnInfo`, `dimensions`, `dimensionIcons`) in `awi/common`'s `configuration` package, documented by `awi_config.schema.json` — no datapack-driven categories; `dimensions` is its only filter applied on server and client like ALI's hidden categories (see `awi/CLAUDE.md`).

## Common commands

Build (from repo root, all subprojects):
```
./gradlew build
```

Build/work on a single mod or module:
```
./gradlew :ali:common:build
./gradlew :aci:common:build
./gradlew :aci:fabric:build
./gradlew :aci:forge:build
./gradlew :aci:neoforge:build
```

Run the game (client) with a given loader/viewer combination — generated per-platform tasks follow the pattern `run<Ali|Awi><Fabric|Forge|NeoForge><Emi|Jei|Rei>Client`:
```
./gradlew runAliFabricJeiClient
./gradlew runAliFabricReiClient
./gradlew runAliNeoforgeJeiClient
./gradlew runAliNeoforgeReiClient
./gradlew runAwiFabricJeiClient
./gradlew runAwiFabricReiClient
./gradlew runAwiNeoforgeJeiClient
./gradlew runAwiNeoforgeReiClient
```
(Only combinations enabled via `gradle.properties` flags on the current branch are registered as tasks. On this branch that is exactly the eight above: JEI and REI are enabled (`emi_enabled=false`), on Fabric and NeoForge; no `run*Forge*` or `run*Emi*` task exists.)

A client started for a check runs in the background through the task the generated one wraps, which opens the `New World` save in `<mod>/<loader>/run/saves` by itself on Minecraft 1.20 and later: `./gradlew :ali:fabric:runClient -Precipe_viewer=jei --args="--quickPlaySingleplayer 'New World'"`. The game never exits on its own, so stop it as soon as the log line the check needs appears: kill the JVM whose `/proc/<pid>/cwd` is `<mod>/<loader>/run`, never `pkill -f` (it matches the shell) or "the newest java" (it may be the IDE or the Gradle daemon).

Run all tests (JUnit 5 via `junit-platform-suite`, in `common` modules only — recipe-viewer modules have empty/placeholder test dirs):
```
./gradlew :aci:common:test
./gradlew :ali:common:test
./gradlew :awi:common:test
./gradlew :alicompat:common:test
```

`ali:common` and `awi:common` declare `includeEngines 'junit-platform-suite'`, so **only `@Suite` classes are runnable there** — a `--tests` filter naming an individual test class matches nothing and fails the task with `No tests found for given includes`. Narrow to the suite instead, and use the IDE (which runs the JUnit engine directly) to execute a single class:
```
./gradlew :ali:common:test --tests "com.yanny.ali.test.TooltipTestSuite"
./gradlew :aci:common:test --tests "com.yanny.aci.test.CoreTestSuite"
```
`aci:common` uses a plain `useJUnitPlatform()`, so a single class does work there.

AWI's base-layout scan and feature bytecode scan are guarded by golden files instead of unit assertions, with three opt-in switches (see `awi/CLAUDE.md`'s test-harness section). All three go through the suite, and every class they gate has to be listed in its `@SelectClasses` to be reachable at all:
```
./gradlew :awi:common:test --tests "com.yanny.awi.test.TooltipTestSuite" -Dawi.baselayout.regenerate=true
./gradlew :awi:common:test --tests "com.yanny.awi.test.TooltipTestSuite" -Dawi.featurescan.regenerate=true
./gradlew :awi:common:test --tests "com.yanny.awi.test.TooltipTestSuite" -Dawi.baselayout.sweep=true
```

`aci:common` has its own small suite (`CoreTestSuite`) covering the mod-agnostic machinery — anything shared by both mods is tested there once rather than twice in ALI and AWI. It deliberately needs no Minecraft bootstrap, so it runs in a couple of seconds.

Tests are organized behind JUnit Platform `@Suite`/`@SelectClasses` runners (`TooltipTestSuite` in each mod's `common` test tree) that bootstrap Minecraft's registries/resources (`Bootstrap.bootStrap()`, `SharedConstants.setVersion(...)`) once before delegating to individual `@Test` classes — run the suite class, not only an individual test class, if a test depends on that shared bootstrap state.

An expected multi-line text result — a tooltip passed to `assertTooltip`, or any other list of rendered lines — is written one line per source line, each string on its own line inside `List.of(...)`, so the expectation reads like the tooltip itself.

ALI's integration test is a GameTest run per loader: a headless server with the real loader, vanilla data and a test datapack, whose scan output is compared against golden files (see `ali/CLAUDE.md`'s gametest section). It exits on its own with the number of failed tests as exit code, and `-Pali_golden_regenerate=true` rewrites the golden files instead of comparing:
```
./gradlew :ali:fabric:runGametest -Precipe_viewer=none
./gradlew :ali:neoforge:runGametest -Precipe_viewer=none
./gradlew :ali:neoforge:runGametest -Precipe_viewer=none -Pali_golden_regenerate=true
```

ALICompat's GameTest runs once per target mod and stores what that mod changes against a base run without target mods (see `alicompat/CLAUDE.md`'s gametest section); the base has to be regenerated before the mods whenever ALI's output changes, which `all` does in one Gradle invocation, base first:
```
./gradlew :alicompat:neoforge:runGametest -Precipe_viewer=none
./gradlew :alicompat:neoforge:runGametest -Precipe_viewer=none -Palicompat_gametest=occultism
./gradlew :alicompat:neoforge:runGametest -Precipe_viewer=none -Palicompat_gametest=all -Palicompat_golden_regenerate=true
./gradlew :alicompat:fabric:runGametest -Precipe_viewer=none -Palicompat_gametest=farmersdelight -Palicompat_golden_regenerate=true
```

AWI has the same per-loader GameTest over a vanilla world with seed 0 (see `awi/CLAUDE.md`'s gametest section), regenerated with `-Pawi_golden_regenerate=true`:
```
./gradlew :awi:fabric:runGametest -Precipe_viewer=none
./gradlew :awi:neoforge:runGametest -Precipe_viewer=none -Pawi_golden_regenerate=true
```

The client side has no GameTest. `scripts/client_check.py` (IDE run configuration `Client Check ALL`) runs every enabled ALI/AWI `runClient` combination of loader and recipe viewer serially, joins the `New World` save each `<mod>/<loader>/run/saves` must hold — on NeoForge with `showLoadWarnings` switched off in `run/config/neoforge-client.toml` for the run and restored afterwards, since the screen listing mod loading warnings waits for a click and older NeoForge versions show it without logging anything — and passes a run on `Data registration finished successfully.`; an error logged by `CoreClientRegistry.registerData`, a crash, an early exit, no registration within two minutes of the `Player login received` line or the timeout fails it. It echoes the `[ali]`/`[awi]`/`[aci]` log lines, writes each full log to `build/client_check/`, stops the game JVM found by its `/proc/<pid>/cwd`, and exits with the number of failed runs:
```
python3 scripts/client_check.py
python3 scripts/client_check.py --mod ali --loader forge --viewer jei --timeout 300
```

Generate data (recipes/loot/lang, per loader) via the IDE run configurations in `.idea/runConfigurations/Minecraft_Data_*.xml`, or the equivalent `run<Platform><Loader>Datagen`-style Gradle tasks wired by the `architectury-loom` plugin. All four mods have datagen; ACI's generates only its own `aci.*` language keys, ALICompat's only the tooltip keys of the compat shims that are built into it. Fabric datagen initialises the `fabric-datagen` entrypoint of every loaded mod, so a broken ACI datagen class breaks ALI's and AWI's datagen runs too.

Fabric datagen exits on its own. Forge/NeoForge datagen writes every file and then never shuts its JVM down: `Caching: total files: …, written: N`, logged by `HashCache.purgeStaleAndWrite()` as the last step of `DataGenerator.run()`, means everything is on disk, so kill the game JVM (by its `/proc/<pid>/cwd`, `<mod>/<loader>/run`) the moment that line appears rather than after a fixed wait. The Gradle task then fails with exit 143, which is expected; judge the run by that line and the diff under `<mod>/<loader>/src/main/generated/`. Datagen of different mods cannot share one Gradle invocation (included-build path clash), so each is its own `./gradlew` call:
```
LOG=$(mktemp); DIR=$PWD/ali/neoforge/run
./gradlew runAliNeoforgeDatagen >"$LOG" 2>&1 & G=$!
timeout 900 grep -m1 -qE 'Caching: |BUILD (FAILED|SUCCESSFUL)' <(tail -F "$LOG")
for p in $(pgrep java); do [ "$(readlink /proc/$p/cwd)" = "$DIR" ] && kill $p; done
wait $G
```
The `timeout` only guards against a crash that prints neither line.

A dev, datagen or gametest run that refuses to start because it "requires version X" of `aci` or `ali` reads stale build output, not a real mismatch: a dependent reads the processed loader metadata (`fabric.mod.json`, `META-INF/mods.toml`, `META-INF/neoforge.mods.toml`) of the module it depends on, so rerun `./gradlew :<mod>:<loader>:processResources --rerun-tasks` for the mod the error names (where a loader module takes ACI as a plain `project(":aci:<loader>")`, rebuild `:aci:<loader>:build` instead), then start the run again.

Language files other than `en_us.json` belong to the translators: a change adds and edits English text only, and a key missing from another locale shows its English text.

The mods ALICompat supports are listed in `scripts/supported_mods.json` (schema: `scripts/supported_mods.schema.json`): one entry per mod with its repo-wide slug, display name, runtime mod ids and its CurseForge projects as `<slug>-<project id>` — usually one, a second only for mods published as a separate project per loader. Which project serves which loader is not written down: `scripts/check_versions.py` asks CurseForge per Minecraft version, so a branch that adds a loader needs no edit here. A mod that CurseForge does not carry for some Minecraft version, or carries only in older versions than its own repository, additionally lists `maven` sources — a repository, the loaders it builds for and `<group>:<artifact>` names. They are consulted in order, and the first source whose artifacts all share a version naming this Minecraft version — in the version or in the artifact name — gives its newest such version; it is pinned when no CurseForge project has a file for the loader, or when it is newer than the version in the CurseForge file name. Artifacts renamed between Minecraft versions get a source of their own. Each repository has to be declared in the root `build.gradle` `repositories` by hand as well. The file holds no Minecraft-version-specific data at all. It is the source of truth both python scripts below read; `gradle.properties` carries only what this branch resolves from it, in a block generated by `scripts/check_versions.py`. See `alicompat/CLAUDE.md` for how an entry turns into a shim.

Manual testing against the real target mods runs out of a generated modpack rather than a dev run. `scripts/modpack.py` takes the mods that `scripts/supported_mods.json` lists for the chosen loader and `compat_mods` enables on this branch, keeps only the CurseForge project id (the pinned file id is the compile target, not what the pack uses), resolves the newest release-or-beta file for `minecraft_version` plus that loader, pulls in required dependencies recursively, adds the recipe viewer and — on Fabric — Fabric API, pins the loader to the newest version Prism's meta (`meta.prismlauncher.org`) lists for `minecraft_version` rather than the compile-time one in `gradle.properties`, since the newest mod files routinely require a newer loader, and writes a CurseForge-format zip to `build/modpack/` with the locally built ACI/ALI/ALICompat jars in `overrides/mods/`. A mod pinned from maven cannot be a manifest entry: its newest artifacts, plus the compile-scope dependencies their POMs declare from the same repository, recursively, go into `overrides/mods/` too. Prism Launcher imports that zip directly. It needs the mods built (`./gradlew build`) and `CURSEFORGE_API_KEY` in the environment, the same key `scripts/upload.py` uses:
```
python3 scripts/modpack.py --loader forge
python3 scripts/modpack.py --loader fabric --viewer jei
```
Mods with no matching file, and mods whose author disabled third-party downloads (Prism asks for those by hand), are listed at the end of the run instead of failing it. IDE run configurations for it, for `scripts/check_versions.py`, `scripts/client_check.py` and `scripts/upload.py` are written on every Gradle refresh — IntelliJ only configures the build then, so the root `build.gradle` writes the files under `idea.sync.active` rather than from a task — and `./gradlew generatePythonRunConfigs` writes the same set on demand. The modpack ones are one `.idea/runConfigurations/Modpack_<Loader>.xml` per enabled loader, plus a compound `Modpack_ALL.xml` that starts them all at once.

`scripts/check_versions.py` resolves the registry against CurseForge, then the entry's maven sources, for `minecraft_version` and each enabled loader, and reports what is outdated, what has become newly available, what no longer has a file, which registry entries are dormant (source set present, slug absent from `compat_mods` — a shim merged down but not ported yet, left untouched, but resolved anyway so the report says which loaders it has a file on here, i.e. which ones are worth porting) and which pinned mods are no longer in the registry. `--update` regenerates the whole block in `gradle.properties` from that resolution — file ids or comma-separated `<group>:<artifact>:<version>` lists, `compat_mods`, the per-mod comments — drops what disappeared, and scaffolds a compiling `IModCompat` skeleton for a registry entry whose shim source set does not exist yet:
```
python3 scripts/check_versions.py --loader forge
python3 scripts/check_versions.py --update
python3 scripts/check_versions.py --init
python3 scripts/check_versions.py --scaffold twilightforest
python3 scripts/check_versions.py --runtime-deps
```
Each pinned mod also gets `<slug>_<loader>_runtime_deps`, the required dependencies its file declares (for a maven pin, what its POMs require from the same repository), resolved recursively for the ALICompat gametest; a dependency with no file tagged `minecraft_version` takes its newest file tagged `<minecraft_version>-snapshot` for that loader, which is how some authors tag a release built for that version, while target mods themselves are only ever pinned from files tagged `minecraft_version`; `modpack.py` resolves pack files the same way. `--runtime-deps` re-resolves only those, for the current pins. `--init` is the from-scratch variant: it ignores `compat_mods` entirely, pins and enables every registry mod that has a file here, and writes the block even when the file has none — for setting a branch up, never on a fresh merge, where it would switch on every dormant shim at once. `--scaffold <mod>` is the same thing narrowed to one registry entry: it creates that mod's missing source sets, pins it, enables it, and leaves every other line of the block untouched — the way a new shim is started. Repinning only swaps the file id or artifact version, so a build belongs after every `--update`. It is also the first step after merging into a branch, where the pinned ids arrived from a lower branch and name files for the wrong Minecraft version.

Every run then diffs each built shim against the jar it is measured against — the one it is pinned to, or, under `--update`, the one it has just been repinned to — and prints one line per shim and loader plus a report in `build/compat_scan.txt`. `--no-scan` skips it. Findings come in four kinds; `+` and `~` are judgement calls, `-` and `!` are always defects:

| | |
|---|---|
| `+` | the jar has a class that reaches an ALI hook and the shim does not register it |
| `-` | the shim registers a class the jar no longer has — it will not compile |
| `!` | the shim registers a class that no longer inherits the hook's base type — it compiles and silently renders nothing |
| `~` | the shim registers a class whose instance fields differ between the pinned file and the newest one — it compiles, and any field the tooltip should show is silently missing |

A `~` exists only while a newer file than the pin is out: it compares those two jars, so it is reported identically by a plain run and by the `--update` that repins, and disappears once the pin is the newest file — act on it in that run. A field that is internal state rather than loot data needs nothing, and there is no ignore list for it, since the finding clears itself. Every `+` is either work to do or noise to record in that shim's `scan_ignore.json` (see `alicompat/CLAUDE.md`); a scan whose `+` findings are all either registered or ignored prints `[OK]`. A custom ingredient counts as registered when the shim gives it (or a supertype) a value tooltip — that is how ALI renders an unwrapped NeoForge/Fabric ingredient — and a value registration is only ever diffed for `~`: it may name a loader's or another library's class, so a `-` or `!` for it would mean nothing. A maven pin is measured against all of its artifacts together. Jars come from the gradle cache when the pinned file is already there and are downloaded into `build/compat_jars/` otherwise, so a re-run of an unchanged branch touches no network. The hierarchy is walked against `scripts/base_types.json`, the Minecraft jar from `.gradle/loom-cache`, every other pinned target jar and the libraries those jars bundle under `META-INF/jars/` — a shim's supertype chain routinely leaves its own jar — with Fabric's intermediary class names translated through loom's `mappings.tiny`. A bundled library never counts as the bundling mod's own classes, so it yields no `+` of its own, but a registered class that lives in one is located, parents resolved and its fields diffed for `-`, `!` and `~` like any other, the jar's own copy of a class taking precedence. A hook whose base type is absent on this Minecraft version, or whose loader half is not on the classpath, is reported as unchecked rather than guessed at.

## Code style

Strings are formatted with `String.format(...)`, never `"…".formatted(...)`.

A modernization pass applies the IntelliJ inspections the branch's `java_version` enables in full rather than where they read best — on Java 21+ `getFirst()`/`getLast()` even beside positional `get(1)`, record patterns with explicit component types (a clashing name gets a `1` suffix, as IntelliJ's quick fix does), pattern `switch` instead of `instanceof` chains — and removes unused imports. Dormant ALICompat shims are left untouched, since nothing compiles them.

## Versioning

ALI, AWI, ACI and ALICompat version independently (`ali_version` / `awi_version` / `aci_version` / `alicompat_version` in `gradle.properties`), each with its own `CHANGELOG.md` (`ali/CHANGELOG.md`, `awi/CHANGELOG.md`, `aci/CHANGELOG.md`, `alicompat/CHANGELOG.md`). Every change to a mod gets a changelog entry there, measured against the last released version: an entry describes a difference from what that release does. A fix of a bug introduced after the last release, or a change to something not released yet, gets no entry of its own. Whether a bug shipped is checked against the code of the release commit — the one that numbered the topmost `## [X.Y.Z]`. Because the same fix/feature is typically ported across the active version branches, the same entry and version property commonly land on several branches — check whether a change belongs on other branches too, not just the one you're on.

A changelog section header states the release status of what is under it:

- `## [X.Y.Z]` — that version is **released**. Never append to it.
- `## []` — **unreleased** changes, the section the next release will be numbered. Add new entries here.

So: if the top section carries a version number, open a new `## []` section above it; if it is already `## []`, append to it. The version number is filled in when the mod is actually published.

An entry is one short line saying what changed for the player or the plugin author, not how it was done: `Added …`, `Fixed …`, `Faster …`/`Lower …`, or the new behaviour stated plainly (`Biome shows spawn eggs of mobs that spawn in it`), with no trailing period. Things are named in plain words (`global loot modifier`, `custom ingredients`), never by class or method. A code name appears, in backticks, only where the reader has to type it: a configuration option (``Added `dimensions` configuration to hide dimensions``) or, in ACI's changelog, a published API member. A translation update credits its translator in parentheses.

`gradle.properties` follows from that. Bump the mod's version property only when the version currently in it has been published — i.e. when you are opening a new `## []` section. While an unreleased `## []` section already exists, the property already points at the coming release and stays untouched no matter how many further changes land. Size the bump to the change: a feature or other significant change raises the minor (`1.0.1` → `1.1.0`), a plain fix raises the patch.

A version number belongs to the mod, not to the branch: once it is published from any branch, it is taken on all of them. Numbering a `## []` section happens only at release, when the user asks for it, for all four mods on the lowest active branch — ALICompat included, although that branch does not publish it — and reaches the others by merging up, so that one release carries one version of a mod on every branch. Only then is the number checked against the highest version of that mod released on **any** active branch (the topmost `## [X.Y.Z]` in its `CHANGELOG.md` there) — a hotfix released from another branch alone moves it. If that version is equal to or above the one in the property, the section gets the next number above it and the property is raised to match. Outside a release, a version that another branch has overtaken is left as it is.

Numbering a release on `master` also checks that its `minecraft_version` is offered in the `Minecraft version` dropdowns of `.github/ISSUE_TEMPLATE/bug_report.yml` and `feature_request.yml` (newest first), and adds it on the lowest active branch if not, from where it merges up with the version numbers — `master` is the only branch whose Minecraft version can be released before it is listed.

### ACI is published API

ACI ships as its own jar and is a **mandatory** dependency of both ALI and AWI, so `com.yanny.aci.api`, `com.yanny.aci.tooltip` and `com.yanny.aci.manager` are published API — a breaking change there is not free.

1. `aci_version` is `MAJOR.MINOR.PATCH`.
2. **MAJOR** — reserved for a fundamental change to the mod as a whole (on the scale of splitting ACI out as a mandatory dependency), decided by the user. An API break alone never raises it.
3. **MINOR** — any change to those three packages' API surface: additive (new public types/methods, new default methods, new tooltip node kinds) or source-/binary-incompatible (a removed or renamed public type/method, a changed signature or return type, a new abstract method on an interface others implement).
4. **PATCH** — internal fixes with no API surface change.
5. An incompatible MINOR (or MAJOR) bump also raises the **lower** bound in both mods' metadata: `aci_version_range=[<new major>.<new minor>,)` and `aci_version_range_fabric=>=<new major>.<new minor>`. An additive MINOR bump raises them only once the mods actually use the new API; PATCH never touches them.
6. Never widen a range to paper over a breakage — the point of the mandatory dependency is that the loader refuses a mismatched pair instead of failing later with `NoSuchMethodError`.
7. The network protocol in `aci.network` follows the same number: a wire-format change is an incompatible MINOR bump even when the Java signatures are untouched.
8. Release order is always ACI first, then ALI/AWI, so their required-dependency reference never dangles.

Anything that stays only to keep older callers working — a superseded method or overload, a constant no longer read, a type left in place after its replacement landed — is marked `@Deprecated(forRemoval = true, since = "<the version the deprecation ships in>")` (with the replacement named in a `@deprecated` Javadoc line) instead of being changed or dropped, and no code in this repo calls it any more. Those annotations are the removal list — never keep a second one in a doc — and the members go away in a MINOR or MAJOR release later than the one named in `since`, never in a PATCH.

The `testArtifacts` configuration on `aci:common` (the shared `TestUtils`) is not published API — it never leaves the repo, so its shape can change without touching `aci_version`.

## Wiki

The user-facing documentation is the project's GitHub wiki — a separate repository, not part of this one. It is a single wiki covering **all** supported Minecraft versions, split into a `Users/` section (no implementation details — no Gson/codecs/registries/API names there) and a `Developers/` section (plugin API). Version-specific behaviour is marked inline per Minecraft version; mod versions are never mentioned, only current behaviour is documented. A change made on one branch is described as if it were already merged to every branch: a Minecraft version is called out only for behaviour that differs by version for good (a vanilla API difference, a loader not available there), never for a merge still pending.

**A change that adds, removes or alters user-visible behaviour, a config option, the config format, the datapack format (`fake_loot`), or the plugin API is not done until the matching wiki page(s) are updated.** A change to `compat_mods` counts: the `Users/ALI Compat` page lists the supported mods per Minecraft version and per loader, so activating, porting or dropping a shim leaves it wrong. The wiki is not part of this repo, so nothing here catches the drift. The two published schemas the wiki links to are kept current the same way: `ali_config.schema.json` must match `configuration/AliConfig` and the `LootCategory` subclasses, and `awi_config.schema.json` must match `configuration/AwiConfig`.

## Publishing

`scripts/upload.py` pushes built jars to Modrinth and CurseForge; it reads mod metadata from `gradle.properties`. Treat running it as a release action, not something to invoke incidentally. ACI is published as its own project and must go out **before** ALI/AWI, which declare it as a required dependency.

Files are uploaded as beta. `scripts/promote.py` switches the already published beta files of a mod version to release on both sites once the version has been out for at least 3 days without a serious bug — a major rework for at least one weekend. One run covers the files of every Minecraft version and all four mods, ACI first, with versions taken from `gradle.properties` unless `--version` names one for a single mod. It lists the files and changes nothing until `yes` is typed; like `upload.py`, it is a release action. It reads the same environment variables as `upload.py`:
```
python3 scripts/promote.py --dry-run
python3 scripts/promote.py --mod-id aci --target curseforge --minecraft-version 26.4
python3 scripts/promote.py --mod-id ali --version 3.0.0
```

Before a release, list what is queued for removal:

```
grep -rn "forRemoval = true" --include=*.java --exclude-dir=build .
```

On a MINOR or MAJOR bump of the mod that owns them, delete everything that prints whose `since` is an older minor than the one being released. On a PATCH release just read it, and check nothing in the repo calls those members: `./gradlew build 2>&1 | grep -i "deprecated and marked for removal"`, ignoring the hits from vanilla/loader classes.
