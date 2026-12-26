---
name: alicompat-activate
description: Activate the ALICompat shims that arrived dormant on this branch through a merge — repin the target mods, re-derive each shim's class list against this Minecraft version's jar, bring it up to the current ALI/ALICompat API and regenerate its gametest goldens. Use after an `alicompat-port` merge is committed, when the user asks to activate or port dormant shims, asks why a shim present on a lower branch does nothing here, or asks which shims on this branch are still dormant.
---

# Activating dormant ALICompat shims

This is phase 2 of moving ALICompat up a branch; phase 1, the merge, is the `alicompat-port` skill. Run this only on a
committed merge. A dormant shim has its source set present and its slug absent from `compat_mods`, so nothing compiles
it. Target-mod classes move, get renamed and disappear between versions, so only the shape of a shim ports, never its
contents. Load the `compat-tools` skill for what `check_versions.py` and its scan report.

## Repin first

The pinned file ids and artifact versions came up from a lower branch and name files for the wrong Minecraft version, so
every later step would be reading the wrong jar:

```bash
python3 scripts/check_versions.py --loader <loader>
python3 scripts/check_versions.py --update
```

`--update` regenerates the block for the shims this branch already has active, and skips every
dormant one. It does not check that anything still compiles — build after it. **Never `--init` here**:
that switches every dormant shim on at once, which is the opposite of what phase 2 is for.

The same run then diffs every active shim against its newly pinned jar and writes
`build/compat_scan.txt`. That report is the re-derivation this phase would otherwise do by hand: `-`
and `!` rows are the classes this Minecraft version moved, renamed or re-parented out from under the
shim, `+` rows are what it gained. Work that list before building — the `-` rows are exactly the
compile errors the build is about to print, with the reason attached.

## What is dormant

```bash
python3 scripts/check_versions.py --loader <loader>
```

Its "Dormant, present in the tree but not in `compat_mods`" section is the list, and each row says
which loaders that target mod has a file on for this Minecraft version — the rows marked *port it*
are phase 2's worklist, the rest cannot be written here at all. The script leaves those entries
strictly alone — it neither pins nor scaffolds them — so a `--update` run after the merge cannot
switch on a shim nobody has ported.

"0 portable" can be real: mods skip Minecraft versions. Before reporting that, check it on CurseForge in one pass
over every project in `scripts/supported_mods.json` (`/v1/mods/<id>` → `latestFilesIndexes[]` whose `gameVersion` is
this one). Print each project's hits together with its `modLoader` and `releaseType`, and print an active mod
whether it has hits or not, as the control.
The scripts take only release and beta files, so a version listed there may still be "no file": check
`releaseType` (`/v1/mods/<id>/files?gameVersion=<mc>`, 3 is alpha). A mod that ships only alphas on CurseForge
often publishes releases on its own maven. Find that maven and report it, since adding a `maven` source to
`scripts/supported_mods.json` is the user's decision.

## Take them in groups, not in bulk

Group by the hooks a shim registers, so one pass needs one part of `alicompat-shim`'s knowledge
rather than all of it. Derive the grouping from the code — it stays current as shims are added:

```bash
for f in $(find alicompat -path '*src/compat*' -name '*Compat.java' -not -path '*/build/*' | sort -u); do
  slug=$(echo $f | sed 's|.*/compat/\([a-z0-9]*\)/.*|\1|')
  echo "$slug: $(grep -oE 'register[A-Za-z]+' $f | sed 's/register//' | sort -u | tr '\n' ' ')"
done
```

Sensible batches, cheapest first:

1. **One accessor, tooltip only** — a single `FunctionTooltip`, `ConditionTooltip`, `EntryTooltip`,
   `IngredientTooltip` or `ValueTooltip`. Start here: it rebuilds the wiring and shows what this
   Minecraft version changed, on the shims where a mistake costs least.
2. **Global loot modifiers** — `GlobalLootModifier`, often with a `PageResolver` or a `LootContextPreparer`.
3. **Trade listings and traders** — `ItemListing`, `SelfItemListing`, `Trades`.
4. **Mixed** — an accessor plus a GLM in one mod.
5. **The large ones** — five or more hook kinds. Each alone.

Two orderings hold regardless of version: a library shim goes before a mod that builds on it (its
classes may be needed on the compile classpath), and a simple trader before a complex one.

## Per shim

This is a full port, not a merge. It runs `alicompat-shim` from its Step 0:

- fetch the jar for **this** Minecraft version and loader, and diff the classes the shim uses against
  what the jar contains — classes move, get renamed and disappear between versions
- adjust the shim; only its shape ports, never its contents
- bring it up to the current ALI/ALICompat API too: phase 1 left it untouched, so every API change merged
  while it was dormant (key scheme, helper signatures, removed interfaces) lands here as a compile error
- add the slug to `compat_mods`, then `python3 scripts/check_versions.py --update` to pin its `_dep` lines
  and rewrite the block (the slug's order in the list is the script's business, not yours)
- run its gametest with `-Palicompat_golden_regenerate=true` on every loader it is now pinned for (`alicompat-shim`
  Step 6b): the `golden/<slug>/` merged with it is the lower version's output, and a fixture under
  `alicompat/common/src/gametest/` is re-checked against this version's datapack or script format
- if the mod has no file for this version or loader, write no shim, delete no source set, and say why
- if the mod has a file but nothing left to register — its loot and trade classes are gone, or ALI already renders
  what replaced them — reduce the source set to the `--scaffold` skeleton (an `IModCompat` returning only the mod id,
  no `Lang`, no accessors) and enable it anyway. Never leave it dormant and never delete it: an enabled shim keeps
  being repinned and scanned, so a later mod version that adds a class reaching an ALI hook shows up as `+` on the
  next run. Anything it deliberately leaves unregistered goes into `scan_ignore.json` with the reason

## Done when

- activated slugs are in `compat_mods` with file ids or artifact versions resolved for **this** version
- `META-INF/services/com.yanny.alicompat.IModCompat` in the built jars lists the new shims
- every activated slug has a golden regenerated on this version, and `-Palicompat_gametest=all` passes
- no source set was deleted to express dormancy

## Tell the user

Which slugs were activated and which were left out and why; how many slugs are still dormant; which port is least
certain; and what the gametests showed. Nothing here is played in a client.
