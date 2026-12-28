---
name: release
description: Release procedure for ACI/ALI/AWI/ALICompat — numbering the `## []` changelog sections across version branches, the issue-template Minecraft version check, publishing with `scripts/upload.py`, promoting betas with `scripts/promote.py`, and clearing `forRemoval` deprecations. Load only when the user asks to number, publish or promote a release.
---

# Releasing

## Numbering

A version number belongs to the mod, not to the branch: once it is published from any branch, it is taken on all of them. Numbering a `## []` section happens only at release, when the user asks for it, for all four mods on the lowest active branch — ALICompat included, although that branch does not publish it — and reaches the others by merging up, so that one release carries one version of a mod on every branch. Only then is the number checked against the highest version of that mod released on **any** active branch (the topmost `## [X.Y.Z]` in its `CHANGELOG.md` there) — a hotfix released from another branch alone moves it. If that version is equal to or above the one in the property, the section gets the next number above it and the property is raised to match. Outside a release, a version that another branch has overtaken is left as it is.

Numbering a release on `master` also checks that its `minecraft_version` is offered in the `Minecraft version` dropdowns of `.github/ISSUE_TEMPLATE/bug_report.yml` and `feature_request.yml` (newest first), and adds it on the lowest active branch if not, from where it merges up with the version numbers — `master` is the only branch whose Minecraft version can be released before it is listed.

## Publishing

`scripts/upload.py` pushes built jars to Modrinth and CurseForge; it reads mod metadata from `gradle.properties`. Treat running it as a release action, not something to invoke incidentally. ACI is published as its own project and must go out **before** ALI/AWI, which declare it as a required dependency. ALICompat is not published from this branch, so `upload.py` and its generated run configurations cover ACI, ALI and AWI only.

Files are uploaded as beta. `scripts/promote.py` switches the already published beta files of a mod version to release on both sites once the version has been out for at least 3 days without a serious bug — a major rework for at least one weekend. One run covers the files of every Minecraft version and all four mods, ACI first, with versions taken from `gradle.properties` unless `--version` names one for a single mod. Once a `## []` section is open, the property names the unreleased version, so run the script once per mod, ACI first, with `--version` set to the topmost `## [X.Y.Z]` of that mod's `CHANGELOG.md`. It lists the files and changes nothing until `yes` is typed; like `upload.py`, it is a release action. It reads the same environment variables as `upload.py`:
```
python3 scripts/promote.py --dry-run
python3 scripts/promote.py --mod-id aci --target curseforge --minecraft-version 26.4
python3 scripts/promote.py --mod-id ali --version 3.0.0
```

The CurseForge API keeps reporting promoted files as beta for at least several minutes, not all of them switching at once, and a rerun in that time sends the same files again. Check the result on the CurseForge website or wait for the API before running the script again.

## Deprecations queued for removal

Before a release, list what is queued for removal:

```
grep -rn "forRemoval = true" --include=*.java --exclude-dir=build .
```

On a MINOR or MAJOR bump of the mod that owns them, delete everything that prints whose `since` is an older minor than the one being released. On a PATCH release just read it, and check nothing in the repo calls those members: `./gradlew build 2>&1 | grep -i "deprecated and marked for removal"`, ignoring the hits from vanilla/loader classes.
