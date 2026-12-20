import argparse
import json
import re
from pathlib import Path

import requests

from upload import print_response_body, read_env_secret, read_properties

PROPERTIES_PATH = Path(__file__).resolve().parent.parent / "gradle.properties"
MOD_IDS = ["aci", "ali", "awi", "alicompat"]
USER_AGENT = "Mod-Promote-Script/1.0"
TIMEOUT = 60

MODRINTH_API_URL = "https://api.modrinth.com/v2"
CURSEFORGE_API_URL = "https://api.curseforge.com/v1"
CURSEFORGE_UPLOAD_URL = "https://minecraft.curseforge.com/api"
CURSEFORGE_PAGE_SIZE = 50
CURSEFORGE_RELEASE_TYPES = {1: "release", 2: "beta", 3: "alpha"}

def find_modrinth_files(project_id: str, version: str):
    response = requests.get(f"{MODRINTH_API_URL}/project/{project_id}/version", headers={"User-Agent": USER_AGENT}, timeout=TIMEOUT)
    response.raise_for_status()
    files = []

    for item in response.json():
        for minecraft_version in item["game_versions"]:
            if item["version_number"] == f"{minecraft_version}-{version}":
                files.append({
                    "id": item["id"],
                    "name": f"{item['version_number']} ({', '.join(item['loaders'])})",
                    "minecraft_version": minecraft_version,
                    "type": item["version_type"],
                })
                break

    return files

def find_curseforge_files(api_key: str, project_id: str, mod_name: str, version: str):
    pattern = re.compile(rf"{re.escape(mod_name)}-[a-z]+-(.+)-{re.escape(version)}\.jar")
    files = []
    index = 0

    while True:
        response = requests.get(
            f"{CURSEFORGE_API_URL}/mods/{project_id}/files",
            params={"index": index, "pageSize": CURSEFORGE_PAGE_SIZE},
            headers={"x-api-key": api_key, "User-Agent": USER_AGENT},
            timeout=TIMEOUT,
        )
        response.raise_for_status()
        body = response.json()

        for item in body["data"]:
            match = pattern.fullmatch(item["fileName"])

            if match:
                files.append({
                    "id": item["id"],
                    "name": item["fileName"],
                    "minecraft_version": match.group(1),
                    "type": CURSEFORGE_RELEASE_TYPES[item["releaseType"]],
                })

        index += CURSEFORGE_PAGE_SIZE

        if not body["data"] or index >= body["pagination"]["totalCount"]:
            return files

def promote_modrinth_file(api_token: str, file_id: str):
    response = requests.patch(
        f"{MODRINTH_API_URL}/version/{file_id}",
        headers={"Authorization": api_token, "User-Agent": USER_AGENT},
        json={"version_type": "release"},
        timeout=TIMEOUT,
    )
    response.raise_for_status()

def promote_curseforge_file(api_token: str, project_id: str, file_id: int):
    response = requests.post(
        f"{CURSEFORGE_UPLOAD_URL}/projects/{project_id}/update-file",
        headers={"X-Api-Token": api_token, "User-Agent": USER_AGENT},
        files={"metadata": (None, json.dumps({"fileID": file_id, "releaseType": "release"}), "application/json")},
        timeout=TIMEOUT,
    )
    response.raise_for_status()

def parse_args():
    parser = argparse.ArgumentParser(description="Switch published beta files of a mod version to release on Modrinth and CurseForge, for every Minecraft version.")
    parser.add_argument("--mod-id", default="all", help=f"Mod ID ({'|'.join(MOD_IDS)}), a comma separated list of them, or 'all' (default: all)")
    parser.add_argument("--version", help="Mod version to promote, for a single mod (default: <mod>_version from gradle.properties)")
    parser.add_argument("--minecraft-version", help="Promote only files of this Minecraft version")
    parser.add_argument("--target", default="all", choices=["all", "modrinth", "curseforge"], help="Which platform to update (default: all)")
    parser.add_argument("--dry-run", action="store_true", help="Only list the files, change nothing")
    args = parser.parse_args()

    if args.mod_id == "all":
        args.mod_ids = list(MOD_IDS)
    else:
        args.mod_ids = [mod_id.strip() for mod_id in args.mod_id.split(",") if mod_id.strip()]

    unknown = [mod_id for mod_id in args.mod_ids if mod_id not in MOD_IDS]

    if not args.mod_ids or unknown:
        parser.error(f"unknown mod id(s): {', '.join(unknown) or args.mod_id}")

    if args.version and len(args.mod_ids) > 1:
        parser.error("--version can only be given with a single --mod-id")

    args.mod_ids.sort(key=MOD_IDS.index)
    return args

def main():
    args = parse_args()
    use_modrinth = args.target in ("all", "modrinth")
    use_curseforge = args.target in ("all", "curseforge")
    secret_names = []

    if use_curseforge:
        secret_names.append("CURSEFORGE_API_KEY")
        if not args.dry_run:
            secret_names.append("CURSEFORGE_API_TOKEN")

    if use_modrinth and not args.dry_run:
        secret_names.append("MODRINTH_API_TOKEN")

    secrets = {name: read_env_secret(name) for name in secret_names}

    if not all(secrets.values()):
        return 1

    props = read_properties(PROPERTIES_PATH)
    pending = []
    missing = False

    for mod_id in args.mod_ids:
        version = args.version or props[f"{mod_id}_version"]
        listings = []

        if use_modrinth:
            project_id = props[f"{mod_id}_modrinth_project_id"]
            listings.append(("Modrinth", project_id, find_modrinth_files(project_id, version)))

        if use_curseforge:
            project_id = props[f"{mod_id}_curseforge_project_id"]
            listings.append(("CurseForge", project_id, find_curseforge_files(secrets["CURSEFORGE_API_KEY"], project_id, props[f"{mod_id}_mod_name"], version)))

        for platform, project_id, files in listings:
            if args.minecraft_version:
                files = [file for file in files if file["minecraft_version"] == args.minecraft_version]

            betas = [file for file in files if file["type"] == "beta"]
            print(f"\n{mod_id} {version} on {platform}: {len(files)} files, {len(betas)} beta")

            for file in betas:
                print(f"  {file['name']}")
                pending.append((platform, project_id, file))

            if not files:
                missing = True

    if missing:
        print("\nError: a listing above has no files, nothing was changed.")
        return 1

    if not pending:
        print("\nNothing to promote.")
        return 0

    if args.dry_run:
        print(f"\nDry run: {len(pending)} files would be switched to release.")
        return 0

    if input(f"\nSwitch {len(pending)} files to release? Type 'yes' to continue: ").strip() != "yes":
        print("Cancelled, nothing was changed.")
        return 1

    for done, (platform, project_id, file) in enumerate(pending):
        try:
            if platform == "Modrinth":
                promote_modrinth_file(secrets["MODRINTH_API_TOKEN"], file["id"])
            else:
                promote_curseforge_file(secrets["CURSEFORGE_API_TOKEN"], project_id, file["id"])
        except requests.exceptions.RequestException as e:
            print(f"{platform} error on {file['name']}: {e}")
            print_response_body(e.response)
            print(f"Stopped after {done} of {len(pending)} files, run the script again to continue.")
            return 1

        print(f"[{done + 1}/{len(pending)}] {platform}: {file['name']}")

    return 0

if __name__ == "__main__":
    raise SystemExit(main())
