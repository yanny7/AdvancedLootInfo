---
name: dev-runs
description: How to run datagen for ACI/ALI/AWI/ALICompat (per mod and loader, including stopping the Forge/NeoForge datagen JVM, which never exits on its own) and `scripts/client_check.py` (every enabled ALI/AWI client combination of loader and recipe viewer). Load before running datagen or a client check.
---

# Datagen and client checks

## Client check

The client side has no GameTest. `scripts/client_check.py` (IDE run configuration `Client Check ALL`) runs every enabled ALI/AWI `runClient` combination of loader and recipe viewer serially, joins the `New World` save each `<mod>/<loader>/run/saves` must hold — on NeoForge with `showLoadWarnings` switched off in `run/config/neoforge-client.toml` for the run and restored afterwards, since the screen listing mod loading warnings waits for a click and older NeoForge versions show it without logging anything — and passes a run on `Data registration finished successfully.`; an error logged by `CoreClientRegistry.registerData`, a crash, an early exit, no registration within two minutes of the `Player login received` line or the timeout fails it. It echoes the `[ali]`/`[awi]`/`[aci]` log lines, writes each full log to `build/client_check/`, stops the game JVM found by its `/proc/<pid>/cwd`, and exits with the number of failed runs. Minecraft before 1.20 has no `--quickPlaySingleplayer` and ignores it, so on this branch every run waits on the title screen until the world is opened by hand:
```
python3 scripts/client_check.py
python3 scripts/client_check.py --mod ali --loader forge --viewer jei --timeout 300
```

## Datagen

Generate data (recipes/loot/lang, per loader) via the IDE run configurations in `.idea/runConfigurations/Minecraft_Data_*.xml`, or the equivalent `run<Platform><Loader>Datagen`-style Gradle tasks wired by the `architectury-loom` plugin. All four mods have datagen; ACI's generates only its own `aci.*` language keys, ALICompat's only the tooltip keys of the compat shims that are built into it. Fabric datagen initialises the `fabric-datagen` entrypoint of every loaded mod, so a broken ACI datagen class breaks ALI's and AWI's datagen runs too.

Fabric datagen exits on its own. Forge/NeoForge datagen writes every file and then never shuts its JVM down: `Caching: total files: …, written: N`, logged by `HashCache.purgeStaleAndWrite()` as the last step of `DataGenerator.run()`, means everything is on disk, so kill the game JVM (by its `/proc/<pid>/cwd`, `<mod>/<loader>/run`) the moment that line appears rather than after a fixed wait. The Gradle task then fails with exit 143, which is expected; judge the run by that line and the diff under `<mod>/<loader>/src/main/generated/`. Datagen of different mods cannot share one Gradle invocation (included-build path clash), so each is its own `./gradlew` call:
```
LOG=$(mktemp); DIR=$PWD/ali/forge/run
./gradlew runAliForgeDatagen >"$LOG" 2>&1 & G=$!
timeout 900 grep -m1 -qE 'Caching: |BUILD (FAILED|SUCCESSFUL)' <(tail -F "$LOG")
for p in $(pgrep java); do [ "$(readlink /proc/$p/cwd)" = "$DIR" ] && kill $p; done
wait $G
```
The `timeout` only guards against a crash that prints neither line.
