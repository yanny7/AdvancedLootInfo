#!/usr/bin/env python3
"""Builds a CurseForge-format modpack zip (importable by Prism Launcher) out of the
ALICompat target mods listed in scripts/supported_mods.json and enabled in gradle.properties."""

import argparse
import html
import json
import os
import re
import sys
import zipfile
from datetime import datetime
from pathlib import Path

import requests

import shimscan

API_URL = "https://api.curseforge.com/v1"
PRISM_META_URL = "https://meta.prismlauncher.org/v1"
LOADER_META_UIDS = {"forge": "net.minecraftforge", "fabric": "net.fabricmc.fabric-loader", "neoforge": "net.neoforged"}
MOD_LOADER_TYPE = {"forge": 1, "fabric": 4, "neoforge": 6, "quilt": 5}
RELEASE_TYPES = {1: "release", 2: "beta"}
REQUIRED_RELATION_TYPE = 3
VIEWER_SLUGS = {"rei": "roughly-enough-items", "jei": "jei", "emi": "emi"}
OWN_MODS = ["aci", "ali", "alicompat"]
SUPPORTED_MODS_FILE = "supported_mods.json"

SCRIPT_DIR = Path(__file__).resolve().parent
PROJECT_DIR = SCRIPT_DIR.parent


def read_env_secret(env_name: str):
    value = os.environ.get(env_name)

    if not value:
        print(f"Error: neither the matching argument nor the environment variable '{env_name}' is set.")
        return None

    return value


def read_gradle_properties():
    text = (PROJECT_DIR / "gradle.properties").read_text(encoding="utf-8")
    text = re.sub(r"\\\r?\n\s*", "", text)
    properties = {}

    for line in text.splitlines():
        line = line.strip()

        if not line or line.startswith("#") or "=" not in line:
            continue

        key, value = line.split("=", 1)
        properties[key.strip()] = value.strip()

    return properties


def progress(index: int, total: int, label: str):
    counter = f"[{index:>{len(str(total))}}/{total}] {label}"

    if sys.stdout.isatty():
        print(f"\r{counter}".ljust(72)[:72], end="", flush=True)
    else:
        print(counter, flush=True)


def progress_done():
    if sys.stdout.isatty():
        print("\r".ljust(73), end="\r")


def read_supported_mods():
    return json.loads((SCRIPT_DIR / SUPPORTED_MODS_FILE).read_text(encoding="utf-8"))


def read_enabled_mods(properties: dict):
    return [mod.strip() for mod in properties.get("compat_mods", "").split(",") if mod.strip()]


def read_enabled_loaders(properties: dict):
    platforms = [platform.strip() for platform in properties.get("enabled_platforms", "").split(",") if platform.strip()]
    return [platform for platform in platforms if properties.get(f"{platform}_enabled") == "true"]


def read_pinned_deps(properties: dict, loader: str):
    pinned = {}

    for key, value in properties.items():
        match = re.fullmatch(rf"(\w+)_{loader}_dep", key)

        if not match:
            continue

        coordinates = re.fullmatch(r"curse\.maven:(.+)-(\d+):(\d+)", value)
        artifacts = [artifact.strip() for artifact in value.split(",")]

        if coordinates:
            pinned[match.group(1)] = {
                "slug": coordinates.group(1),
                "project_id": int(coordinates.group(2)),
                "file_id": int(coordinates.group(3)),
            }
        elif all(re.fullmatch(r"[\w.-]+:[\w.-]+:[^:\s]+", artifact) for artifact in artifacts):
            pinned[match.group(1)] = {"coordinates": artifacts}
        else:
            print(f"Warning: cannot parse '{key}={value}', skipping.")

    return pinned


def parse_project(coordinate: str):
    slug, _, project_id = coordinate.rpartition("-")
    return slug, int(project_id)


def pick_project(client, entry: dict):
    matches = [
        (slug, project_id, file)
        for slug, project_id in map(parse_project, entry.get("curseforge", []))
        for file in [client.pick_tagged_file(project_id)]
        if file
    ]
    matches.sort(key=lambda match: match[2]["fileDate"], reverse=True)
    return matches


def read_compat_mods(properties: dict, loader: str):
    return {key: dep["project_id"] for key, dep in read_pinned_deps(properties, loader).items() if "project_id" in dep}


def version_key(version: str):
    release, _, prerelease = version.split("+", 1)[0].partition("-")
    return _version_tokens(release), not prerelease, _version_tokens(prerelease)


def _version_tokens(text: str):
    return [(0, int(token)) if token.isdigit() else (1, token) for token in re.findall(r"\d+|[A-Za-z]+", text)]


def compatible_versions(minecraft_version: str):
    """This Minecraft version, then the earlier patches of the same drop: 26.4.2 takes files for 26.4.1 and 26.4 too."""
    match = re.fullmatch(r"([2-9]\d\.\d+)\.(\d+)", minecraft_version)

    if not match:
        return [minecraft_version]

    drop, patch = match.group(1), int(match.group(2))
    return [f"{drop}.{number}" for number in range(patch, 0, -1)] + [drop]


def maven_file(repo, coordinates: list):
    return {"repo": repo, "coordinates": coordinates, "version": coordinates[0].rsplit(":", 1)[1],
            "displayName": ", ".join(coordinates)}


class Maven:
    def __init__(self, minecraft_version: str, loader: str):
        self.session = requests.Session()
        self.minecraft_versions = compatible_versions(minecraft_version)
        self.loader = loader
        self.version_cache = {}

    def fetch(self, repo: str, artifact: str, path: str):
        group, name = artifact.split(":")
        response = self.session.get(f"{repo.rstrip('/')}/{group.replace('.', '/')}/{name}/{path}", timeout=60)
        return response.text if response.ok else ""

    def versions(self, repo: str, artifact: str):
        if (repo, artifact) not in self.version_cache:
            metadata = self.fetch(repo, artifact, "maven-metadata.xml")
            self.version_cache[(repo, artifact)] = set(re.findall(r"<version>([^<]+)</version>", metadata))

        return self.version_cache[(repo, artifact)]

    def sources(self, entry: dict):
        return [source for source in entry.get("maven", []) if self.loader in source["loaders"]]

    def pick(self, entry: dict):
        """The newest version naming this Minecraft version, or of artifacts named after it, that every artifact of the first such source has.
        An earlier patch of the same drop is looked for only when no source has one."""
        for minecraft_version in self.minecraft_versions:
            pattern = re.compile(rf"(?<![\d.]){re.escape(minecraft_version)}(?![\d.])")

            for source in self.sources(entry):
                shared = set.intersection(*(self.versions(source["repo"], artifact) for artifact in source["artifacts"]))
                named = all(pattern.search(artifact) for artifact in source["artifacts"])
                matching = [version for version in shared if named or pattern.search(version)]

                if matching:
                    version = max(matching, key=version_key)
                    return maven_file(source["repo"], [f"{artifact}:{version}" for artifact in source["artifacts"]])

        return None

    def locate(self, entry: dict, coordinates: list):
        """Pinned coordinates described the way `pick` describes them, with a repository that still serves them."""
        for source in self.sources(entry):
            artifacts = [coordinate.rsplit(":", 1) for coordinate in coordinates]

            if all(artifact in source["artifacts"] and version in self.versions(source["repo"], artifact)
                   for artifact, version in artifacts):
                return maven_file(source["repo"], coordinates)

        return None

    def dependencies(self, repo: str, coordinate: str):
        """The compile-scope dependencies the artifact's POM declares."""
        artifact, version = coordinate.rsplit(":", 1)
        pom = self.fetch(repo, artifact, f"{version}/{artifact.split(':')[1]}-{version}.pom")
        found = []

        for block in re.findall(r"<dependency>(.*?)</dependency>", pom, re.S):
            fields = dict(re.findall(r"<(groupId|artifactId|version|scope)>([^<]*)</", block))

            if fields.get("scope", "compile") == "compile" and {"groupId", "artifactId", "version"} <= fields.keys():
                found.append(f"{fields['groupId']}:{fields['artifactId']}:{fields['version']}")

        return found

    def requirements(self, repo: str, coordinates: list):
        """What the artifacts' POMs require from the same repository, recursively, the artifacts themselves excluded."""
        pending = list(coordinates)
        seen = set(coordinates)
        found = []

        while pending:
            for dependency in self.dependencies(repo, pending.pop(0)):
                artifact, version = dependency.rsplit(":", 1)

                if dependency not in seen and version in self.versions(repo, artifact):
                    seen.add(dependency)
                    found.append(dependency)
                    pending.append(dependency)

        return found


class CurseForge:
    def __init__(self, api_key: str, minecraft_version: str, loader: str):
        self.session = requests.Session()
        self.session.headers.update({"x-api-key": api_key, "Accept": "application/json"})
        self.minecraft_versions = compatible_versions(minecraft_version)
        self.loader = loader
        self.file_cache = {}
        self.mod_cache = {}

    def get(self, path: str, params=None):
        response = self.session.get(f"{API_URL}{path}", params=params, timeout=60)
        response.raise_for_status()
        return response.json()["data"]

    def post(self, path: str, body: dict):
        response = self.session.post(f"{API_URL}{path}", json=body, timeout=60)
        response.raise_for_status()
        return response.json()["data"]

    def find_project_id(self, slug: str):
        results = self.get("/mods/search", {"gameId": 432, "slug": slug, "pageSize": 50})

        for result in results:
            if result["slug"] == slug:
                self.mod_cache[result["id"]] = result
                return result["id"]

        return None

    def get_mods(self, project_ids):
        missing = [project_id for project_id in project_ids if project_id not in self.mod_cache]

        for index in range(0, len(missing), 100):
            for mod in self.post("/mods", {"modIds": missing[index:index + 100]}):
                self.mod_cache[mod["id"]] = mod

        return [self.mod_cache[project_id] for project_id in project_ids if project_id in self.mod_cache]

    def pick_file(self, project_id: int):
        return self.pick_tagged_file(project_id) or self.pick_untagged_file(project_id) or self.pick_snapshot_file(project_id)

    def pick_snapshot_file(self, project_id: int):
        return self.newest_of_drop("snapshot", project_id, {"modLoaderType": MOD_LOADER_TYPE[self.loader]}, suffix="-snapshot")

    def pick_tagged_file(self, project_id: int):
        return self.newest_of_drop("tagged", project_id, {"modLoaderType": MOD_LOADER_TYPE[self.loader]})

    def pick_untagged_file(self, project_id: int):
        return self.newest_of_drop("untagged", project_id, {}, reject=self.tagged_with_other_loader)

    def newest_of_drop(self, kind: str, project_id: int, params: dict, suffix="", reject=None):
        for minecraft_version in self.minecraft_versions:
            query = {"gameVersion": f"{minecraft_version}{suffix}", "pageSize": 50, **params}
            file = self.newest((kind, project_id, minecraft_version), f"/mods/{project_id}/files", query, reject)

            if file:
                return file

        return None

    def newest(self, cache_key, path: str, params: dict, reject=None):
        if cache_key in self.file_cache:
            return self.file_cache[cache_key]

        candidates = [
            candidate for candidate in self.get(path, params)
            if candidate["releaseType"] in RELEASE_TYPES and not (reject and reject(candidate))
        ]
        candidates.sort(key=lambda candidate: candidate["fileDate"], reverse=True)
        chosen = candidates[0] if candidates else None
        self.file_cache[cache_key] = chosen
        return chosen

    def tagged_with_other_loader(self, file: dict):
        tagged = {version.lower() for version in file["gameVersions"]} & set(MOD_LOADER_TYPE)
        return bool(tagged) and self.loader not in tagged


def resolve(client: CurseForge, pinned: dict):
    resolved = {}
    missing = []
    pending = [(slug, project_id) for slug, project_id in sorted(pinned.items())]
    seen = set()

    while pending:
        slug, project_id = pending.pop(0)

        if project_id in seen:
            continue

        seen.add(project_id)
        progress(len(seen), len(seen) + len({queued for _, queued in pending} - seen), slug)
        file = client.pick_file(project_id)

        if file is None:
            missing.append((slug, project_id))
            continue

        resolved[project_id] = file

        for dependency in file.get("dependencies", []):
            if dependency["relationType"] == REQUIRED_RELATION_TYPE and dependency["modId"] not in seen:
                pending.append((f"{slug} -> dependency", dependency["modId"]))

    progress_done()
    return resolved, missing


def resolve_maven(maven: Maven, entries: list):
    """The newest jars of every maven-pinned mod, plus what their POMs require from the same repository."""
    jars = []
    missing = []
    seen = set()

    for entry in entries:
        picked = maven.pick(entry)

        if picked is None:
            missing.append(entry["key"])
            continue

        coordinates = picked["coordinates"] + maven.requirements(picked["repo"], picked["coordinates"])

        for index, coordinate in enumerate(coordinates, start=1):
            if coordinate in seen:
                continue

            seen.add(coordinate)
            progress(index, len(coordinates), coordinate)
            jars.append(shimscan.maven_jar(maven.session, picked["repo"], coordinate))

    progress_done()
    return jars, missing


def collect_own_jars(properties: dict, loader: str):
    jars = []
    problems = []

    for mod_id in OWN_MODS:
        name = f"{properties[f'{mod_id}_mod_name']}-{loader}-{properties['minecraft_version']}-{properties[f'{mod_id}_version']}.jar"
        jar = PROJECT_DIR / mod_id / loader / "build" / "libs" / name

        if jar.is_file():
            jars.append(jar)
        else:
            problems.append(jar.relative_to(PROJECT_DIR))

    return jars, problems


def build_modlist(mods):
    rows = "\n".join(
        f'<li><a href="{html.escape(mod.get("links", {}).get("websiteUrl") or "")}">{html.escape(mod["name"])}</a></li>'
        for mod in mods
    )
    return f"<ul>\n{rows}\n</ul>\n"


def newest_loader_version(minecraft_version: str, loader: str):
    response = requests.get(f"{PRISM_META_URL}/{LOADER_META_UIDS[loader]}/index.json", timeout=60)
    response.raise_for_status()
    candidates = [
        version for version in response.json()["versions"]
        if all(require.get("equals") == minecraft_version for require in version.get("requires", []) if require["uid"] == "net.minecraft")
    ]

    if not candidates:
        return None

    return max(candidates, key=lambda version: datetime.fromisoformat(version["releaseTime"]))["version"]


def build_manifest(properties: dict, loader: str, loader_version: str, files):
    return {
        "minecraft": {
            "version": properties["minecraft_version"],
            "modLoaders": [{"id": f"{loader}-{loader_version}", "primary": True}],
        },
        "manifestType": "minecraftModpack",
        "manifestVersion": 1,
        "name": f"{properties['alicompat_mod_name']} {loader} {properties['minecraft_version']}",
        "version": properties["alicompat_version"],
        "author": properties["mod_author"],
        "files": [
            {"projectID": file["modId"], "fileID": file["id"], "required": True}
            for file in sorted(files, key=lambda file: file["modId"])
        ],
    }


def write_zip(output: Path, manifest: dict, modlist: str, jars):
    output.parent.mkdir(parents=True, exist_ok=True)

    with zipfile.ZipFile(output, "w", zipfile.ZIP_DEFLATED) as archive:
        archive.writestr("manifest.json", json.dumps(manifest, indent=2) + "\n")
        archive.writestr("modlist.html", modlist)

        for jar in jars:
            archive.write(jar, f"overrides/mods/{jar.name}")


def main():
    parser = argparse.ArgumentParser(description="Builds a Prism-importable modpack of the ALICompat target mods.")
    parser.add_argument("--loader", required=True, choices=sorted(MOD_LOADER_TYPE), help="Mod loader to build the pack for")
    parser.add_argument("--viewer", default="rei", choices=sorted(VIEWER_SLUGS), help="Recipe viewer to include (default: rei)")
    parser.add_argument("--output", help="Output zip path (default: build/modpack/<name>-<loader>-<mc>.zip)")
    parser.add_argument("--curseforge-api-key", help="CurseForge API Key (default: $CURSEFORGE_API_KEY)")
    args = parser.parse_args()

    api_key = args.curseforge_api_key or read_env_secret("CURSEFORGE_API_KEY")

    if not api_key:
        return 1

    properties = read_gradle_properties()
    loader = args.loader

    if loader not in read_enabled_loaders(properties):
        print(f"Error: loader '{loader}' is not enabled ({', '.join(read_enabled_loaders(properties))}).")
        return 1

    jars, jar_problems = collect_own_jars(properties, loader)

    if jar_problems:
        print("Error: build the mods first (./gradlew build), these jars are missing:")

        for problem in jar_problems:
            print(f"  {problem}")

        return 1

    loader_version = newest_loader_version(properties["minecraft_version"], loader)

    if loader_version is None:
        print(f"Error: Prism meta lists no {loader} version for {properties['minecraft_version']}.")
        return 1

    client = CurseForge(api_key, properties["minecraft_version"], loader)
    pinned = read_compat_mods(properties, loader)
    maven_pinned = [key for key, dep in read_pinned_deps(properties, loader).items() if "coordinates" in dep]

    if not pinned and not maven_pinned:
        print(f"Error: no <mod>_{loader}_dep entries in gradle.properties, run check_versions.py --update first.")
        return 1

    viewer_id = client.find_project_id(VIEWER_SLUGS[args.viewer])

    if viewer_id is None:
        print(f"Error: cannot find '{VIEWER_SLUGS[args.viewer]}' on CurseForge.")
        return 1

    pinned[args.viewer] = viewer_id

    if loader == "fabric":
        fabric_api_id = client.find_project_id("fabric-api")

        if fabric_api_id is None:
            print("Error: cannot find 'fabric-api' on CurseForge.")
            return 1

        pinned["fabric-api"] = fabric_api_id

    print(f"Resolving {len(pinned)} mods for {loader} {properties['minecraft_version']}...")
    resolved, missing = resolve(client, pinned)
    mods = client.get_mods(sorted(resolved))
    blocked = [mod for mod in mods if resolved[mod["id"]].get("downloadUrl") is None]
    entries = {entry["key"]: entry for entry in read_supported_mods()}
    maven_jars, maven_missing = resolve_maven(Maven(properties["minecraft_version"], loader),
                                              [entries[key] for key in maven_pinned if key in entries])
    jars += maven_jars

    output = Path(args.output) if args.output else PROJECT_DIR / "build" / "modpack" / f"{properties['alicompat_mod_name']}-{loader}-{properties['minecraft_version']}.zip"
    write_zip(output, build_manifest(properties, loader, loader_version, resolved.values()), build_modlist(mods), jars)

    for mod in mods:
        file = resolved[mod["id"]]
        print(f"  {mod['name']}: {file['displayName']} ({RELEASE_TYPES[file['releaseType']]})")

    for jar in maven_jars:
        print(f"  {jar.name} (maven)")

    if missing or maven_missing:
        print(f"\nNo {properties['minecraft_version']}/{loader} release or beta file, left out of the pack:")

        for slug, project_id in missing:
            print(f"  {slug} (project {project_id})")

        for key in maven_missing:
            print(f"  {key} (maven)")

    if blocked:
        print("\nThird-party downloads disabled by the author, Prism will ask you to download these by hand:")

        for mod in blocked:
            print(f"  {mod['name']}: {mod.get('links', {}).get('websiteUrl')}")

    print(f"\nWrote {output} ({loader} {loader_version}, {len(resolved)} mods, {len(jars)} bundled jars)")
    return 0


if __name__ == "__main__":
    sys.exit(main())
