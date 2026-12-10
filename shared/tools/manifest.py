"""Mayhem 배포 매니페스트 생성·검증 (Python 표준 라이브러리만 사용).

규격: shared/README.md, shared/manifest.schema.json. 해시·크기는 파일에서 계산하며 손으로 적지 않는다.

  python manifest.py generate --version 0.1.0 --minecraft 26.4 --fabric-loader 0.20.1 \
      --url-base https://github.com/<owner>/<repo>/releases/download/v0.1.0 \
      --mod build/libs/mayhem-0.1.0.jar [--dependency <jar> <https url> ...] [--changelog-file CHANGELOG.md] \
      --out manifest.json
  python manifest.py validate manifest.json [--files <폴더: 이름별 실제 파일과 해시·크기 대조>]
"""
from __future__ import annotations

import argparse
import datetime
import hashlib
import json
import re
import sys
from pathlib import Path

SCHEMA_VERSION = 1
MOD_ID = "mayhem"
VERSION_RE = re.compile(r"^(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)(-[0-9A-Za-z.-]+)?$")
LOADER_RE = re.compile(r"^[0-9]+\.[0-9]+\.[0-9]+$")
TIME_RE = re.compile(r"^[0-9]{4}-[0-9]{2}-[0-9]{2}T[0-9]{2}:[0-9]{2}:[0-9]{2}Z$")
NAME_RE = re.compile(r"^[A-Za-z0-9][A-Za-z0-9._+-]{0,127}\.jar$")
SHA_RE = re.compile(r"^[0-9a-f]{64}$")
MAX_SIZE = 512 * 1024 * 1024
TOP_KEYS = {"schemaVersion", "modId", "version", "minecraft", "fabricLoader", "releasedAt", "files", "changelog"}
REQUIRED_TOP = TOP_KEYS - {"changelog"}
FILE_KEYS = {"type", "name", "url", "sha256", "size", "required"}


def sha256_of(path: Path) -> str:
    digest = hashlib.sha256()
    with path.open("rb") as stream:
        for chunk in iter(lambda: stream.read(1 << 20), b""):
            digest.update(chunk)
    return digest.hexdigest()


def file_entry(kind: str, path: Path, url: str) -> dict:
    return {"type": kind, "name": path.name, "url": url, "sha256": sha256_of(path),
            "size": path.stat().st_size, "required": True}


def validate(manifest: object) -> list[str]:
    """규격 위반 목록(비어 있으면 통과)."""
    errors: list[str] = []
    if not isinstance(manifest, dict):
        return ["manifest must be a JSON object"]
    for key in sorted(set(manifest) - TOP_KEYS):
        errors.append(f"unknown field: {key}")
    for key in sorted(REQUIRED_TOP - set(manifest)):
        errors.append(f"missing field: {key}")
    if manifest.get("schemaVersion") != SCHEMA_VERSION or isinstance(manifest.get("schemaVersion"), bool):
        errors.append(f"schemaVersion must be {SCHEMA_VERSION}")
    if manifest.get("modId") != MOD_ID:
        errors.append(f"modId must be {MOD_ID!r}")
    checks = (("version", VERSION_RE), ("fabricLoader", LOADER_RE), ("releasedAt", TIME_RE))
    for key, pattern in checks:
        value = manifest.get(key)
        if key in manifest and not (isinstance(value, str) and pattern.match(value)):
            errors.append(f"{key} has an invalid format: {value!r}")
    minecraft = manifest.get("minecraft")
    if "minecraft" in manifest and not (isinstance(minecraft, str) and 0 < len(minecraft) <= 32):
        errors.append("minecraft must be a non-empty string")
    if "changelog" in manifest and not (isinstance(manifest["changelog"], str) and len(manifest["changelog"]) <= 20000):
        errors.append("changelog must be a string of at most 20000 characters")
    files = manifest.get("files")
    if "files" in manifest:
        if not isinstance(files, list) or not 1 <= len(files) <= 64:
            errors.append("files must be a list of 1-64 entries")
        else:
            errors.extend(_validate_files(files))
    return errors


def _validate_files(files: list) -> list[str]:
    errors: list[str] = []
    names: set[str] = set()
    mods = 0
    for index, entry in enumerate(files):
        where = f"files[{index}]"
        if not isinstance(entry, dict):
            errors.append(f"{where} must be an object")
            continue
        for key in sorted(set(entry) - FILE_KEYS):
            errors.append(f"{where}: unknown field {key}")
        for key in sorted(FILE_KEYS - set(entry)):
            errors.append(f"{where}: missing field {key}")
        kind = entry.get("type")
        if kind not in ("mod", "dependency"):
            errors.append(f"{where}: type must be 'mod' or 'dependency'")
        mods += kind == "mod"
        name = entry.get("name")
        if not (isinstance(name, str) and NAME_RE.match(name) and ".." not in name):
            errors.append(f"{where}: name must be a plain .jar file name without path characters: {name!r}")
        elif name.lower() in names:
            errors.append(f"{where}: duplicate name {name}")
        else:
            names.add(name.lower())
        url = entry.get("url")
        if not (isinstance(url, str) and url.startswith("https://") and len(url) <= 2048 and not re.search(r"\s", url)):
            errors.append(f"{where}: url must be https:// without spaces")
        if not (isinstance(entry.get("sha256"), str) and SHA_RE.match(entry["sha256"])):
            errors.append(f"{where}: sha256 must be 64 lowercase hex characters")
        size = entry.get("size")
        if not (isinstance(size, int) and not isinstance(size, bool) and 0 < size <= MAX_SIZE):
            errors.append(f"{where}: size must be an integer between 1 and {MAX_SIZE}")
        if not isinstance(entry.get("required"), bool):
            errors.append(f"{where}: required must be a boolean")
    if mods != 1:
        errors.append(f"exactly one file must have type 'mod' (found {mods})")
    return errors


def verify_files(manifest: dict, folder: Path) -> list[str]:
    """폴더의 실제 파일과 이름·크기·해시 대조."""
    errors = []
    for entry in manifest.get("files", []):
        path = folder / entry["name"]
        if not path.is_file():
            errors.append(f"{entry['name']}: not found in {folder}")
        elif path.stat().st_size != entry["size"]:
            errors.append(f"{entry['name']}: size {path.stat().st_size} != {entry['size']}")
        elif sha256_of(path) != entry["sha256"]:
            errors.append(f"{entry['name']}: sha256 mismatch")
    return errors


def generate(args: argparse.Namespace) -> dict:
    mod = Path(args.mod)
    files = [file_entry("mod", mod, args.url_base.rstrip("/") + "/" + mod.name)]
    for jar, url in args.dependency or []:
        files.append(file_entry("dependency", Path(jar), url))
    manifest = {
        "schemaVersion": SCHEMA_VERSION,
        "modId": MOD_ID,
        "version": args.version,
        "minecraft": args.minecraft,
        "fabricLoader": args.fabric_loader,
        "releasedAt": datetime.datetime.now(datetime.timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ"),
        "files": files,
    }
    if args.changelog_file:
        manifest["changelog"] = Path(args.changelog_file).read_text(encoding="utf-8")
    return manifest


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    commands = parser.add_subparsers(dest="command", required=True)
    gen = commands.add_parser("generate")
    gen.add_argument("--version", required=True)
    gen.add_argument("--minecraft", required=True)
    gen.add_argument("--fabric-loader", required=True)
    gen.add_argument("--url-base", required=True, help="mod JAR 다운로드 폴더 URL (https)")
    gen.add_argument("--mod", required=True, help="mod JAR 경로")
    gen.add_argument("--dependency", action="append", nargs=2, metavar=("JAR", "URL"),
                     help="함께 설치할 모드 JAR 경로와 https 다운로드 URL (예: Fabric API)")
    gen.add_argument("--changelog-file")
    gen.add_argument("--out", required=True)
    val = commands.add_parser("validate")
    val.add_argument("manifest")
    val.add_argument("--files", help="실제 파일 폴더(이름별 해시·크기 대조)")
    args = parser.parse_args(argv)

    if args.command == "generate":
        manifest = generate(args)
        errors = validate(manifest)
        if not errors:
            Path(args.out).write_text(json.dumps(manifest, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")
    else:
        manifest = json.loads(Path(args.manifest).read_text(encoding="utf-8"))
        errors = validate(manifest)
        if not errors and args.files:
            errors = verify_files(manifest, Path(args.files))
    for error in errors:
        print(f"error: {error}", file=sys.stderr)
    if not errors:
        print("ok")
    return 1 if errors else 0


if __name__ == "__main__":
    sys.exit(main())
