"""Mayhem 런처 자기 업데이트 매니페스트(launcher.json) 생성·검증 (Python 표준 라이브러리만 사용).

규격: shared/README.md §5, shared/launcher.schema.json. 해시·크기는 파일에서 계산하며 손으로 적지 않는다.

  python launcher_manifest.py generate --version 1.1.0 \
      --url-base https://github.com/<owner>/<repo>/releases/download/v0.5.0 \
      --client Mayhem-Launcher.exe --server Mayhem-Server-Launcher.exe --out launcher.json
  python launcher_manifest.py validate launcher.json [--files <폴더: 이름별 실제 파일과 해시·크기 대조>]
"""
from __future__ import annotations

import argparse
import datetime
import json
import re
import sys
from pathlib import Path

from manifest import SHA_RE, TIME_RE, sha256_of

SCHEMA_VERSION = 1
VERSION_RE = re.compile(r"^(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)$")
NAME_RE = re.compile(r"^[A-Za-z0-9][A-Za-z0-9._-]{0,127}\.exe$")
MAX_SIZE = 512 * 1024 * 1024
TOP_KEYS = {"schemaVersion", "version", "releasedAt", "files"}
FILE_KEYS = {"type", "name", "url", "sha256", "size"}
TYPES = {"client", "server"}


def validate(data: object) -> list[str]:
    """규격 위반 목록(비어 있으면 통과)."""
    if not isinstance(data, dict):
        return ["launcher manifest must be a JSON object"]
    errors = [f"unknown field: {k}" for k in sorted(set(data) - TOP_KEYS)]
    errors += [f"missing field: {k}" for k in sorted(TOP_KEYS - set(data))]
    if data.get("schemaVersion") != SCHEMA_VERSION or isinstance(data.get("schemaVersion"), bool):
        errors.append(f"schemaVersion must be {SCHEMA_VERSION}")
    if not (isinstance(data.get("version"), str) and VERSION_RE.match(data["version"])):
        errors.append("version must be MAJOR.MINOR.PATCH")
    if not (isinstance(data.get("releasedAt"), str) and TIME_RE.match(data["releasedAt"])):
        errors.append("releasedAt must be YYYY-MM-DDTHH:MM:SSZ")
    files = data.get("files")
    if not isinstance(files, list) or not 1 <= len(files) <= len(TYPES):
        errors.append("files must be a list of 1-2 entries")
        return errors
    seen: set[str] = set()
    for i, entry in enumerate(files):
        where = f"files[{i}]"
        if not isinstance(entry, dict):
            errors.append(f"{where} must be an object")
            continue
        errors += [f"{where}: unknown field {k}" for k in sorted(set(entry) - FILE_KEYS)]
        errors += [f"{where}: missing field {k}" for k in sorted(FILE_KEYS - set(entry))]
        kind = entry.get("type")
        if kind not in TYPES:
            errors.append(f"{where}: type must be 'client' or 'server'")
        elif kind in seen:
            errors.append(f"{where}: duplicate type {kind}")
        else:
            seen.add(kind)
        name = entry.get("name")
        if not (isinstance(name, str) and NAME_RE.match(name) and ".." not in name):
            errors.append(f"{where}: name must be a plain .exe file name: {name}")
        url = entry.get("url")
        if not (isinstance(url, str) and url.startswith("https://") and not re.search(r"\s", url) and len(url) <= 2048):
            errors.append(f"{where}: url must be https:// without spaces")
        if not (isinstance(entry.get("sha256"), str) and SHA_RE.match(entry["sha256"])):
            errors.append(f"{where}: sha256 must be 64 lowercase hex characters")
        size = entry.get("size")
        if not (isinstance(size, int) and not isinstance(size, bool) and 1 <= size <= MAX_SIZE):
            errors.append(f"{where}: size must be an integer between 1 and {MAX_SIZE}")
    return errors


def generate(args: argparse.Namespace) -> dict:
    base = args.url_base.rstrip("/")
    files = []
    for kind, path in (("client", args.client), ("server", args.server)):
        if path:
            p = Path(path)
            files.append({"type": kind, "name": p.name, "url": f"{base}/{p.name}",
                          "sha256": sha256_of(p), "size": p.stat().st_size})
    now = datetime.datetime.now(datetime.timezone.utc).replace(microsecond=0)
    return {"schemaVersion": SCHEMA_VERSION, "version": args.version,
            "releasedAt": now.strftime("%Y-%m-%dT%H:%M:%SZ"), "files": files}


def verify_files(data: dict, folder: Path) -> list[str]:
    errors = []
    for entry in data["files"]:
        path = folder / entry["name"]
        if not path.is_file():
            errors.append(f"missing file: {entry['name']}")
        elif path.stat().st_size != entry["size"] or sha256_of(path) != entry["sha256"]:
            errors.append(f"size or sha256 differs: {entry['name']}")
    return errors


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    commands = parser.add_subparsers(dest="command", required=True)
    gen = commands.add_parser("generate")
    gen.add_argument("--version", required=True, help="런처 버전(Directory.Build.props의 Version)")
    gen.add_argument("--url-base", required=True, help="EXE 다운로드 폴더 URL (https)")
    gen.add_argument("--client", help="유저 런처 EXE 경로")
    gen.add_argument("--server", help="서버 런처 EXE 경로")
    gen.add_argument("--out", required=True)
    val = commands.add_parser("validate")
    val.add_argument("manifest")
    val.add_argument("--files", help="실제 파일 폴더(이름별 해시·크기 대조)")
    args = parser.parse_args(argv)

    if args.command == "generate":
        data = generate(args)
        errors = validate(data)
        if not errors:
            Path(args.out).write_text(json.dumps(data, indent=2) + "\n", encoding="utf-8")
    else:
        data = json.loads(Path(args.manifest).read_text(encoding="utf-8"))
        errors = validate(data)
        if not errors and args.files:
            errors = verify_files(data, Path(args.files))
    for error in errors:
        print(f"error: {error}", file=sys.stderr)
    if not errors:
        print("ok")
    return 1 if errors else 0


if __name__ == "__main__":
    sys.exit(main())
