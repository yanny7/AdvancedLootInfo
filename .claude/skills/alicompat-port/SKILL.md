---
name: alicompat-port
description: Merge one Minecraft version branch into the next — merge the branch below, keep the target-mod block as ours, get ACI/ALI/AWI compiling and the goldens regenerated, ending at a commit the user makes. Use when the user asks to merge a branch upward or carry changes to a newer Minecraft version branch. Activating the ALICompat shims that arrive dormant is the separate `alicompat-activate` skill.
---

# Porting ALICompat between version branches

This skill is the contract for moving changes between version branches: one step up at a time, a merge
moves code, not decisions, and it ends at a commit the user makes. Activating the shims that arrive dormant
is phase 2, the `alicompat-activate` skill, a separate pass that starts only after that commit.

Never do both in one step. A build failure then has two possible causes — the merge, or a target
mod's API change between versions — and no commit to fall back to.

## Which branch merges from which

Branches follow Minecraft version order and the set changes over time, so **derive it, never assume
a list**:

```bash
grep -m1 '^minecraft_version=' gradle.properties            # this checkout
git branch -r                                               # what exists
```

Merge one step (`git merge origin/<the branch directly below>`). Reaching the newest branch from the
oldest is several runs of this skill, one per step, each with its own commit.

Every branch is its own checkout, a sibling directory one level above the repo root (`ls ..`); read
`minecraft_version` in each to find the lower one, never guess from the directory name. Work in the target
branch's checkout and read the lower branch from its sibling directory rather than from `git show`.

## Phase 1 — the merge

```bash
git fetch origin
git merge -X no-renames origin/<lower>
```

Always without rename detection. Shims are near-identical files repeated across loaders and mods, so git pairs
unrelated ones — a neoforge shim of one mod conflicting with a forge shim of another — and the result is
conflicts that are not real and edits applied to the wrong file. A modify/delete conflict on a file this branch
removed is resolved by keeping it removed (`git rm`).

**The generated target-mod block in `gradle.properties` is resolved as `ours`, silently.** That is
`compat_mods` and every `<mod>_<loader>_dep` line: each `_dep` pins a CurseForge file id or maven artifact
versions for one specific Minecraft version, so anything merged up from below names a file for the wrong version, and
`compat_mods` states what this branch has actually ported. Do not try to reconcile them and do not
ask about them. Part of the block usually merges without a conflict (a slug appended to `compat_mods`), so resolving
the markers is not enough: afterwards the block must equal `HEAD`'s byte for byte
(`diff <(git show HEAD:gradle.properties | sed -n '/^compat_mods=/,/end of generated block/p') <(sed -n '/^compat_mods=/,/end of generated block/p' gradle.properties)`
prints nothing). `scripts/supported_mods.json` is the opposite case — it holds no Minecraft-version-specific
data, so it merges like any other file and a new entry arriving from below is kept. The rest of the file — loader versions, viewer versions, enabled platforms —
conflicts like any other code and is resolved on its merits.

New shim source sets arrive as new files. That is expected and they stay: a slug whose files are
present but whose name is absent from `compat_mods` is **dormant**, compiled by nothing. See
`alicompat/CLAUDE.md`.

### Dormant shims are not phase 1's business

Phase 1 never reads, fixes or sweeps a dormant source set. Nothing compiles it, and phase 2 re-derives it
against this version's jar and the current ALI/ALICompat API anyway, so any work on it now is spent twice.

- A conflict inside a dormant source set takes the lower branch's side unread: `git checkout --theirs -- <path>`,
  or `git rm` when the lower branch deleted it. Check every such path against `$S/active_dirs.txt` (built below,
  before resolving any conflict), never against a list in memory: `--theirs` on an active source set silently throws
  away this branch's port, and the build will not catch it.
- A grep, sed or script that brings shims in line with a changed API — ALI's, ALICompat's or vanilla's (a
  constructor turned factory method) — runs over active source sets only, never over `alicompat` or
  `alicompat/*/src/compat/*` as a whole. Activity is per slug *and* loader: a source set is active when its
  `<slug>_<loader>_dep` line exists **in this branch's committed `gradle.properties`**. Read it from `HEAD`, never
  from the working tree: during the merge that file holds the lower branch's `_dep` lines inside conflict markers or
  already auto-merged, so every slug active below would count as active here. Build the list first (`$S` is your
  scratchpad) and feed every sweep from it:

  ```bash
  git show HEAD:gradle.properties > "$S/head.properties"
  for d in alicompat/*/src/compat/*/; do
    l=$(echo $d | cut -d/ -f2); s=$(basename $d)
    grep -q "^${s}_${l}_dep=" "$S/head.properties" && echo $d
  done > "$S/active_dirs.txt"
  ```

  A repo-wide sweep (`grep -rl … aci ali awi alicompat`) excludes `alicompat/*/src/compat/` and runs a second
  time over that list.
- Unresolved symbols, stale key schemes or old lambda shapes in a dormant shim are not reported as merge findings.

### Other recurring conflicts

- **`alicompat/<loader>/src/main/generated/**`** is datagen output, so it is never merged by hand. Take either
  side, build, then regenerate with `./gradlew runAlicompat<Loader>Datagen` for every enabled loader. It merges
  silently too, typically with keys of a slug that is dormant here. Datagen rewrites a file only when its output hash
  differs from the one in `generated/.cache/`, not from the file on disk, so it leaves a merged file in place
  (`written: 0`). Compare the cache entry with the `HEAD` file (`git show HEAD:<path> | sha1sum`). If they match,
  restore the file with `git checkout HEAD -- <path>`. Otherwise delete the file and run datagen again.
- **Branch self-references in the `CLAUDE.md` tree**: sentences such as "on this `<version>` branch", "unported to
  `<version>`", "this one, `ali_<x>/`", or which modules and run tasks are built here. They usually auto-merge without
  a conflict and arrive naming the lower branch. After the merge, grep the docs the merge touched for the lower
  branch's version, and for any other version used as "this branch". Rewrite each such line to this branch's version
  and to the flags in this `gradle.properties` (`<loader>_enabled`, `<viewer>_enabled`, `lootjs_enabled`). Leave
  references that mean a real other version alone ("1.21.5 split `GatherDataEvent`").
- **`alicompat/CHANGELOG.md`**: keep this branch's `## []` entries, add the lower branch's entries that apply here
  (cross-cutting changes), and drop "Added X support" for a slug that is dormant here, because this branch does not ship it.
- **`Lang` enums and the lang JSONs** (generated `en_us` and the hand-kept translations): a key deleted below sits next
  to keys that exist only here, and a key this branch already deleted as unused still exists below. Never resolve by
  taking the union of both sides, because that silently brings back the keys this branch deleted. Start from `ours`
  and drop the keys the lower branch deleted, unless code here still uses them (`grep -rn "Lang\.<Enum>\.<KEY>\b"` over
  the built modules). Then diff the `Lang` constants against `HEAD`: the result should be `HEAD` minus those keys, plus
  whatever the lower branch added and this branch uses. Regenerate `en_us` and check that it gained nothing.
  Datagen repairs only `en_us`, so remove the same keys from every translation by hand.

Stage resolved files by exact path, never `git add -A` or a directory: that marks every file under it resolved,
conflict markers included, and they vanish from `git diff --name-only --diff-filter=U`. Before the build, check
nothing slipped through: `grep -rln '^<<<<<<< \|^>>>>>>> ' --exclude-dir=build --exclude-dir=.gradle .`

`git checkout --ours -- <paths>` is all or nothing: one path this branch deleted (`does not have our version`) makes it
write none of them, and a following `git add` then stages every file with its conflict markers. Before taking `ours`
for a list, such as the golden files, split it by whether the conflict has our version (stage 2):

```bash
git diff --name-only --diff-filter=U -- '*/golden/*' | sort > "$S/conflicts.txt"
git ls-files -u -- '*/golden/*' | sed -n 's/^[0-9]* [0-9a-f]* 2\t//p' | sort > "$S/ours.txt"
comm -23 "$S/conflicts.txt" "$S/ours.txt" > "$S/deleted.txt"
xargs -r -a "$S/ours.txt" git checkout --ours -- && xargs -r -a "$S/ours.txt" git add --
xargs -r -a "$S/deleted.txt" git rm -q --
```

`git update-index --unresolve -- <paths>` brings back the conflict of paths staged by mistake.

### Source sets that went missing

A source set is never deleted to express dormancy, so one that exists below and not here is either a
loader this branch does not have, a mod with no file for this version, or an accident. List them and
judge each:

```bash
for l in fabric forge neoforge; do
  [ -d "alicompat/$l/src/compat" ] || continue
  for s in $(ls ../<lower checkout>/alicompat/$l/src/compat 2>/dev/null); do
    [ -d "alicompat/$l/src/compat/$s" ] || echo "missing: $l/$s"
  done
done
```

Restore an accidental one from the lower branch together with its `services/` fragments, and leave
its slug out of `compat_mods`. Deleting is right only when the target mod genuinely has no file for
that loader on this version.

### Finish the merge

Build every loader this branch enables — read them from `settings.gradle` and the `<loader>_enabled`
properties, do not assume which exist:

```bash
./gradlew :aci:<loader>:build :ali:<loader>:build :awi:<loader>:build :alicompat:<loader>:build
```

When the merge moved `aci_version`, clear the old ACI first, then build `:aci:<loader>:build` for every enabled loader
on its own before anything else: the ALI/AWI/ALICompat loader modules resolve the ACI jar of the new version at
configuration time, and a dev or datagen run keeps loading the remapped copy of the old one.

```bash
rm -rf .gradle/loom-cache/remapped_mods/*/com/yanny/aci
rm -f aci/*/build/libs/*-<old aci_version>*
```

A failure in `alicompat/common` is a merge problem and belongs here. A failure in a shim means its
slug should not have been in `compat_mods` on this branch yet — take it out and leave it for phase 2. Check
first whether the merge touched the failing file (`git diff --cached HEAD --stat -- <path>`): if it did not, the
failure predates the merge — report it rather than disabling the slug.

Code merged up from below is written against the lower Minecraft version's API, so the usual failures are
vanilla renames and changed signatures (a moved package, a renamed class, a return type that became
`Optional<Holder<…>>`). Fix them the way the code already on this branch does — find a sibling that calls the same
API here and copy its shape, across ALI and AWI alike — rather than inventing a new adapter.

A conflict in a golden test file (`src/test/resources/*.json` guarded by a `-D<mod>.<name>.regenerate` switch) is not
merged by hand: take `ours`, run the owning `common` module's whole `test` task with the switch (a single `--tests`
class skips the suite's bootstrap and fails), and check the resulting diff contains only what the merged change
explains.

GameTest golden files (`ali/<loader>/src/gametest/golden/`, `awi/…`, `alicompat/<loader>/src/gametest/golden/`) describe one Minecraft version's output, so the lower branch's copy is never right here. A conflict takes `ours`. A `golden/<slug>/` arriving for a slug that is dormant here stays as it came, unread, like its source set — phase 2 replaces it. After the build, with the resolved merge staged, run the gametests of every mod whose goldens the merge touched once with regeneration on (`-Pali_golden_regenerate=true`, `-Pawi_golden_regenerate=true`; `-Palicompat_gametest=all -Palicompat_golden_regenerate=true` covers the ALICompat base and every active slug, base first) and read the result as `git diff HEAD` over the base and the active slugs' golden directories, never against the index: golden files that merged without a conflict already hold the lower branch's edits in the index, so a diff against it shows only part of what moved since this branch's last committed output. `git diff HEAD` leaves out pages the run created, because they are untracked: list them with `git status --short` over the same directories and stage the ones the merge explains. A compare run first shows nothing the diff does not, at the cost of another full run. Keep every change the merged change explains; leave anything else out of the merge commit and report it — a slug whose pages change on every run (per-instance random item data, no `unstable.txt` mask) is such churn, not a merge result. A run that dies during startup writes nothing and so leaves no diff: check which runs failed, not only what changed.

A merged change that alters rendered output (a number format, a tooltip shape) also breaks tests that exist only on
this branch, because their expectations still hold the old output. Run the `common` modules' `test` tasks, each followed
by its own `--rerun` (`:aci:common:test --rerun :ali:common:test --rerun …`), since the option covers only the task before
it and the others stay `UP-TO-DATE` without running, and take the failing lines from `build/test-results/test/*.xml`. Update an expectation only when the new value is exactly what the
merged change produces in the lower branch's own tests. A regex over the failing files is fine for a pure format
change, but restrict it to the lines that failed: a line in the old format that still passes marks code the merged
change does not reach on the lower branch either. Leave it as it is and report it.

A test whose subject exists only on this branch (a Minecraft type the lower branch lacks) has no lower-branch test to
copy the new value from. Derive it, do not guess it: let the assertion record instead of fail (a temporary flag-file
check in `aci/common`'s `TestUtils.assertTooltip` that appends caller, expected and actual to a scratchpad file), run
the suite, read every expected→actual diff, and apply only the diffs the merged change explains, matching the expected
lines by content (an assertion may sit in a shared helper, so its line number points nowhere useful). Revert the hook
before the final run. A test that compared a removed type's `toString()` is rewritten to assert the rendered tooltip,
and each new value is checked by hand against vanilla's algorithm, not copied from the output.

Code that exists only on this branch and is written against an API the merge removed is ported in this phase, since
nothing compiles until it is: converters for this version's own vanilla types, tests of them, docs. Vanilla's behaviour
is checked against the decompiled jar (the loom `*-sources.jar` files can be empty; decompile the merged
`minecraft-merged-*.jar` from `.gradle/loom-cache` with vineflower into the scratchpad). A name, a signature or a
behaviour the lower branch does not settle for this version (two families where the lower branch has one, an erasure
clash with an inherited method) is the user's decision: ask before writing the code that depends on it.

A merged change that rewrites a pattern across every shim, such as a key scheme or a renamed helper, does not
reach code that exists only on this branch, and that code still compiles. After the merge, grep the active
slugs' source sets for the old pattern and bring the leftovers in line; the generated lang files show them as
keys without the new shape.

The same holds for a change to one shim. A loader the lower branch lacks keeps its own copy of that shim here
(forge below, neoforge here), and the merge never touches that copy. For every shim file the merge changed,
open the same slug under each other loader here and, if that slug is active, port the change to that copy.
List them from the lower branch's diff (a `'alicompat/*/src/compat/'` pathspec matches nothing, filter with `grep`):

```bash
git diff --name-only --diff-filter=M $(git merge-base HEAD origin/<lower>) origin/<lower> -- alicompat | grep /src/compat/
```

Do it as a 3-way merge rather than by hand: the lower branch's diff of the sibling loader's file is the patch, and
`git merge-file` applies it to this branch's copy, leaving conflict markers only where the copies genuinely differ:

```bash
b=$(git merge-base HEAD origin/<lower>)        # once the merge is committed: git merge-base HEAD^1 HEAD^2
git show $b:alicompat/forge/<rel> > "$S/base.java"
git show origin/<lower>:alicompat/forge/<rel> > "$S/theirs.java"
git merge-file -L ours -L base -L theirs alicompat/neoforge/<rel> "$S/base.java" "$S/theirs.java"
```

Exit code 0 is a clean apply, a positive one is the number of conflicts left to resolve by hand. Use `fabric` as the
base when the lower branch has no `forge` copy of that file.

`git merge-file` only reaches files the lower branch has. A shim file that exists only here (a slug or class the lower
branch never had, or a loader copy written for this version) gets an API change only through the compiler, and a change
that compiles either way never reaches it — most often a `Lang` text: a key turned into an array header (`"X: %s"` →
`"X:"`) below stays `"X: %s"` here and renders the placeholder literally. After the build, compare each active slug's
`Lang` keys across its loader copies and port every value that differs only because one copy missed a lower-branch
change:

```bash
for n in alicompat/<this loader>/src/compat/*/java/com/yanny/alicompat/compat/*/*Lang.java; do
  for o in <every other loader>; do
    f=${n/<this loader>/$o}; [ -f "$f" ] || continue
    diff <(grep -oE '^\s+[A-Z_0-9]+\("[^"]+", "[^"]*"\)' "$f" | sort) \
         <(grep -oE '^\s+[A-Z_0-9]+\("[^"]+", "[^"]*"\)' "$n" | sort) | grep '^[<>]'
  done
done
```

Only a key present on both sides with a different value is a finding; keys on one side only are version differences.
A value that differs on purpose (an empty `showEmpty` array has no colon) stays as it is.

Neither the merge nor `git merge-file` reaches code that implements the same thing differently here: a module
written against another major version of its target (LootJS 1 below, LootJS 3 here), a vanilla type that exists only
here (`TypeSpecificTrade`), or a shim class the lower branch never had. Such a file usually conflicts as a whole or not
at all, so take `ours` and port the merged change by its intent. Read each lower-branch commit's diff
(`git show <commit>`), name the pattern it replaced (a hardcoded string turned `Lang` key, a `ResourceLocation` id
turned `ResourceKey`, a `toString()` value, a call that gained an argument), and grep for the old pattern over
`aci`, `ali`, `awi`, `alicompat/common` and the active source sets (`$S/active_dirs.txt`), leaving out tests. Every hit
the merged change would have rewritten had the code existed below gets the same rewrite. A hit the lower branch left
alone in its own equivalent code stays as it is. A `Lang` enum the merge brings in for code that differs here is
reshaped to this branch's constants, not copied from below.

### Changelog entries the merge never touched

Before reporting, read the lower branch's `alicompat/CHANGELOG.md` `## []` section one entry at a time and
check whether the merge's own diff actually touched the file(s) behind it:

```bash
git diff --name-only $(git merge-base HEAD origin/<lower>) origin/<lower> -- alicompat
```

A fix or small feature on an **active** shim (never a dormant one — that is phase 2's concern, re-derived
from scratch) whose files are absent from that list never collided with anything here, so nothing in this
merge forced a look at it — it is neither ported nor reported by construction. This happens whenever the
two branches' copies of a shim were independently rewritten against different target-mod API shapes (one
Forge-only, this branch NeoForge-only; or the mod itself changed enough that git never sees the lines as
"the same code"), so `git merge-file`'s 3-way patching (above) finds no shared base to apply against either.

List every such entry in the report and recommend the `alicompat-backport` skill for each — one entry can
mean several active loader copies, a bytecode check against the mod version pinned *here*, or a discovery
that the fix's precondition no longer holds on this branch at all. That work is real engineering per mod,
not a merge-conflict resolution, and does not belong inside this skill's own pass.

**Stop here.** Report what merged, what was restored, how many slugs are dormant, and which changelog
entries look unported (see above). The user commits. Phase 2 (`alicompat-activate`) does not begin until
that commit exists.

## Done when

- the merge is a commit of the user's making, with ACI/ALI/AWI/ALICompat building
- no source set was deleted to express dormancy

## Tell the user

Which step of the chain this was and whether another follows; what was restored and what was
deliberately left out; how many slugs are still dormant; and what the gametests showed. Also name every
lower-branch changelog entry that the merge's diff never touched and recommend running `alicompat-backport` for it (see "Changelog entries the merge
never touched" above) — do not let those sit unmentioned just because nothing failed to compile. Nothing
here is played in a client.
