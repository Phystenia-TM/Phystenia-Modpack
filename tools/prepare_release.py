"""Build verified client and server distribution bundles from Phystenia-Modpack.

Enforces the exact path, size, hash, and license rules required by Phystenia API
and the desktop launcher's ContentService, and embeds pinned authlib-injector
plus phystenia-integrity when creating production bundles.
"""

from __future__ import annotations

import argparse
import hashlib
import json
import os
import re
import tarfile
import tempfile
import urllib.request
from pathlib import Path

MINECRAFT_VERSION = "1.21.1"
NEOFORGE_VERSION = "21.1.262"
AUTHLIB_INJECTOR_URL = "https://authlib-injector.yushi.moe/artifact/56/authlib-injector-1.2.8.jar"
AUTHLIB_INJECTOR_SHA256 = "9c7f4343e6c82034958ffb48c14a2cb0c85928be7283103ce17da00c6d5a7b10"
AUTHLIB_INJECTOR_PATH = "agents/authlib-injector.jar"
INTEGRITY_INSTALL_PATH = "mods/phystenia-integrity.jar"

ALLOWED_CLIENT_ROOTS = frozenset({
    "mods", "config", "defaultconfigs", "resourcepacks",
    "shaderpacks", "kubejs", "scripts", "agents",
})
FORBIDDEN_RELATIVE_PATHS = frozenset({
    "config/phystenia-server.json",
    "config/ntts.properties",
})
VERSION_RE = re.compile(r"^[A-Za-z0-9._-]{1,80}$")
HTTPS_URL_RE = re.compile(r"^https://[^\s]+$")


def sha256_bytes(path: Path) -> tuple[str, int]:
    """Return lowercase SHA-256 hex digest and byte length for a file."""
    digestor = hashlib.sha256()
    size = 0
    with path.open("rb") as handle:
        while chunk := handle.read(1024 * 1024):
            digestor.update(chunk)
            size += len(chunk)
    return digestor.hexdigest(), size


def validate_install_path(rel_path: str, client_side: bool) -> str:
    """Validate relative install path against API and launcher safety rules."""
    normalized = rel_path.replace("\\", "/")
    parts = normalized.split("/")
    if (
        not normalized
        or len(normalized) > 500
        or normalized.startswith("/")
        or any(part in {"", ".", ".."} for part in parts)
        or any(ord(ch) < 32 or ch in ':*?"<>|' for ch in normalized)
    ):
        raise SystemExit(f"Unsafe install path: {rel_path}")
    if normalized.casefold() in FORBIDDEN_RELATIVE_PATHS:
        raise SystemExit(f"Forbidden secret/server file in repository: {normalized}")
    if client_side and parts[0] not in ALLOWED_CLIENT_ROOTS:
        raise SystemExit(f"Path outside allowed client folders: {normalized}")
    return normalized


def normalize_license_url(raw_url: str | None) -> str | None:
    """Return raw_url only if it matches the API's HTTPS URL validation."""
    if not raw_url:
        return None
    trimmed = raw_url.strip()
    if len(trimmed) <= 500 and HTTPS_URL_RE.fullmatch(trimmed):
        return trimmed
    return None


def collect_layer_files(root: Path, side: str) -> dict[str, Path]:
    """Collect common/ + <side>/ files matching assemble.py conflict rules."""
    files: dict[str, Path] = {}
    client_side = side == "client"
    for layer in ("common", side):
        base = root / layer
        if not base.is_dir():
            continue
        for current_root, _, names in os.walk(base):
            for name in sorted(names):
                if name == ".gitkeep" or name.endswith(".example"):
                    continue
                full_path = Path(current_root) / name
                if full_path.is_symlink():
                    raise SystemExit(f"Symbolic links are not allowed: {full_path}")
                rel = validate_install_path(full_path.relative_to(base).as_posix(), client_side)
                if rel in files:
                    raise SystemExit(f"Conflict: {rel} exists in both common/ and {side}/")
                files[rel] = full_path
    return files


def ensure_authlib_injector(cache_path: Path) -> Path:
    """Return local path to verified authlib-injector-1.2.8.jar."""
    cache_path.parent.mkdir(parents=True, exist_ok=True)
    if cache_path.is_file():
        digest, _ = sha256_bytes(cache_path)
        if digest == AUTHLIB_INJECTOR_SHA256:
            return cache_path
        cache_path.unlink()
    tmp = cache_path.with_suffix(".tmp")
    urllib.request.urlretrieve(AUTHLIB_INJECTOR_URL, tmp)
    digest, _ = sha256_bytes(tmp)
    if digest != AUTHLIB_INJECTOR_SHA256:
        tmp.unlink(missing_ok=True)
        raise SystemExit(f"authlib-injector SHA-256 mismatch: got {digest}")
    tmp.replace(cache_path)
    return cache_path


def load_mod_registry(root: Path) -> dict[str, dict]:
    """Load licenses.json indexed by repository-relative mod path."""
    raw = json.loads((root / "licenses.json").read_text(encoding="utf-8"))
    return {item["path"]: item for item in raw["mods"]}


def check_mod_metadata(root: Path, files: dict[str, Path], registry: dict[str, dict]) -> dict[str, dict]:
    """Verify hashes and licensing metadata for every .jar in files."""
    resolved: dict[str, dict] = {}
    for rel, full_path in sorted(files.items()):
        digest, size = sha256_bytes(full_path)
        if rel.startswith("mods/"):
            if size > 512 * 1024 * 1024:
                raise SystemExit(f"Mod exceeds 512 MiB launcher file limit: {rel}")
            if rel in {INTEGRITY_INSTALL_PATH}:
                resolved[rel] = {
                    "sha256": digest,
                    "size": size,
                    "license_name": "All Rights Reserved",
                    "license_url": None,
                    "redistribution_confirmed": True,
                }
                continue
            repo_rel = full_path.relative_to(root).as_posix()
            entry = registry.get(repo_rel)
            if entry is None:
                raise SystemExit(f"{repo_rel} is missing from licenses.json")
            if digest != entry["sha256"]:
                raise SystemExit(f"{repo_rel}: SHA-256 differs from licenses.json (is Git LFS pulled?)")
            license_name = (entry.get("license") or "").strip()
            if not license_name or len(license_name) > 160 or not entry.get("redistributionConfirmed"):
                raise SystemExit(f"{repo_rel}: license and redistributionConfirmed=true are required")
            resolved[rel] = {
                "sha256": digest,
                "size": size,
                "license_name": license_name,
                "license_url": normalize_license_url(entry.get("source") or entry.get("homepage")),
                "redistribution_confirmed": True,
            }
        elif rel == AUTHLIB_INJECTOR_PATH:
            resolved[rel] = {
                "sha256": digest,
                "size": size,
                "license_name": "GPL-3.0",
                "license_url": "https://github.com/yushijinhun/authlib-injector",
                "redistribution_confirmed": True,
            }
        else:
            resolved[rel] = {
                "sha256": digest,
                "size": size,
                "license_name": "Phystenia Modpack Configuration",
                "license_url": None,
                "redistribution_confirmed": True,
            }
    return resolved


def write_client_bundle(
    out_path: Path,
    version: str,
    changelog: str,
    files: dict[str, Path],
    meta: dict[str, dict],
    force_folders: set[str],
    channel: str = "prod",
) -> None:
    """Create client-release.tar.gz with deduplicated blobs and manifest.json."""
    total_bytes = sum(item["size"] for item in meta.values())
    if total_bytes >= 4 * 1024 * 1024 * 1024:
        raise SystemExit("Total client pack size exceeds 4 GiB launcher limit")
    if len(files) > 10000:
        raise SystemExit("Client file count exceeds 10000 launcher limit")

    manifest = {
        "schema": 1,
        "version": version,
        "channel": channel,
        "minecraft": MINECRAFT_VERSION,
        "neoforge": NEOFORGE_VERSION,
        "changelog": changelog,
        "files": [
            {
                "path": rel,
                "sha256": meta[rel]["sha256"],
                "size": meta[rel]["size"],
                "optional": False,
                "force_overwrite": (
                    rel.split("/", 1)[0] in force_folders
                    or rel.casefold().startswith("mods/")
                    or rel.casefold() == AUTHLIB_INJECTOR_PATH
                ),
                "license_name": meta[rel]["license_name"],
                "license_url": meta[rel]["license_url"],
                "redistribution_confirmed": meta[rel]["redistribution_confirmed"],
            }
            for rel in sorted(files)
        ],
    }

    out_path.parent.mkdir(parents=True, exist_ok=True)
    with tempfile.NamedTemporaryFile("wb", delete=False, dir=out_path.parent, suffix=".json") as mf:
        mf.write((json.dumps(manifest, indent=2, ensure_ascii=False) + "\n").encode("utf-8"))
        manifest_tmp = Path(mf.name)

    try:
        written_blobs: set[str] = set()
        with tarfile.open(out_path, "w:gz", compresslevel=1) as tar:
            tar.add(manifest_tmp, arcname="manifest.json")
            for rel in sorted(files):
                digest = meta[rel]["sha256"]
                if digest in written_blobs:
                    continue
                written_blobs.add(digest)
                tar.add(files[rel], arcname=f"blobs/{digest}")
    finally:
        manifest_tmp.unlink(missing_ok=True)


def write_server_bundle(
    out_path: Path,
    version: str,
    files: dict[str, Path],
    meta: dict[str, dict],
    channel: str = "prod",
    de1_available_hashes: set[str] | None = None,
) -> tuple[int, int]:
    """Create server-sync.tar.gz containing managed server files and version metadata.

    When de1_available_hashes is provided (--slim-server-bundle), large files whose exact
    SHA-256 blob is already published to DE-1 are omitted from the tarball and fetched on
    PL-1 from local disk cache or DE-1 with strict SHA-256 verification.
    """
    embedded = 0
    omitted = 0
    files_meta: dict[str, dict] = {}
    to_embed: list[str] = []

    for rel in sorted(files):
        info = meta[rel]
        sha = info["sha256"]
        size = info["size"]
        can_omit = (
            de1_available_hashes is not None
            and sha in de1_available_hashes
            and size > 64 * 1024
        )
        files_meta[rel] = {"sha256": sha, "size": size, "from_de1": can_omit}
        if can_omit:
            omitted += 1
        else:
            embedded += 1
            to_embed.append(rel)

    release_meta = {
        "schema": 1,
        "version": version,
        "channel": channel,
        "minecraft": MINECRAFT_VERSION,
        "neoforge": NEOFORGE_VERSION,
        "files": files_meta,
    }
    out_path.parent.mkdir(parents=True, exist_ok=True)
    with tempfile.NamedTemporaryFile("wb", delete=False, dir=out_path.parent, suffix=".json") as mf:
        mf.write((json.dumps(release_meta, indent=2, ensure_ascii=False) + "\n").encode("utf-8"))
        meta_tmp = Path(mf.name)

    try:
        with tarfile.open(out_path, "w:gz", compresslevel=1) as tar:
            tar.add(meta_tmp, arcname="release-meta.json")
            for rel in to_embed:
                tar.add(files[rel], arcname=f"files/{rel}")
    finally:
        meta_tmp.unlink(missing_ok=True)
    return embedded, omitted


def inject_runtime_jars(
    files: dict[str, Path],
    integrity_jar: Path | None,
    authlib_jar: Path | None,
) -> None:
    """Overlay phystenia-integrity and authlib-injector onto collected pack files."""
    if integrity_jar is not None:
        if INTEGRITY_INSTALL_PATH in files:
            raise SystemExit(f"{INTEGRITY_INSTALL_PATH} already present in repo mods/")
        files[INTEGRITY_INSTALL_PATH] = integrity_jar
    if authlib_jar is not None:
        if AUTHLIB_INJECTOR_PATH in files:
            raise SystemExit(f"{AUTHLIB_INJECTOR_PATH} already present in repo")
        files[AUTHLIB_INJECTOR_PATH] = authlib_jar


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--version", required=True, help="Release version identifier, e.g. 1.0.0")
    parser.add_argument("--channel", choices=("prod", "dev"), default="prod", help="Target release channel")
    parser.add_argument("--changelog", default="", help="Human-readable release notes")
    parser.add_argument("--out", required=True, help="Output directory for release bundles")
    parser.add_argument("--integrity-jar", type=Path, default=None, help="Path to built phystenia-integrity JAR")
    parser.add_argument("--authlib-cache", type=Path, default=Path("dist/.cache/authlib-injector-1.2.8.jar"))
    parser.add_argument("--skip-runtime-jars", action="store_true", help="Dry-run mode without integrity/authlib JARs")
    parser.add_argument("--slim-server-bundle", action="store_true", help="Omit large server files already present in client bundle (fetched via PL-1 cache / DE-1)")
    parser.add_argument("--force-folders", default="mods,config,defaultconfigs,kubejs,scripts")
    args = parser.parse_args()

    if not VERSION_RE.fullmatch(args.version):
        raise SystemExit(f"Invalid release version '{args.version}': allowed chars [A-Za-z0-9._-]")

    root = Path(__file__).resolve().parent.parent
    registry = load_mod_registry(root)
    force_folders = {item.strip().strip("/") for item in args.force_folders.split(",") if item.strip()}

    authlib_jar = None if args.skip_runtime_jars else ensure_authlib_injector(root / args.authlib_cache if not args.authlib_cache.is_absolute() else args.authlib_cache)
    integrity_jar = None
    if not args.skip_runtime_jars:
        if args.integrity_jar is None or not args.integrity_jar.is_file():
            raise SystemExit("--integrity-jar must point to a compiled phystenia-integrity JAR")
        integrity_jar = args.integrity_jar.resolve()

    client_files = collect_layer_files(root, "client")
    server_files = collect_layer_files(root, "server")
    inject_runtime_jars(client_files, integrity_jar, authlib_jar)
    inject_runtime_jars(server_files, integrity_jar, authlib_jar)

    client_meta = check_mod_metadata(root, client_files, registry)
    server_meta = check_mod_metadata(root, server_files, registry)

    out_dir = Path(args.out).resolve()
    write_client_bundle(out_dir / "client-release.tar.gz", args.version, args.changelog, client_files, client_meta, force_folders, channel=args.channel)
    de1_hashes = {item["sha256"] for item in client_meta.values()} if args.slim_server_bundle else None
    embedded, omitted = write_server_bundle(
        out_dir / "server-sync.tar.gz",
        args.version,
        server_files,
        server_meta,
        channel=args.channel,
        de1_available_hashes=de1_hashes,
    )
    print(f"Prepared release {args.version} (channel={args.channel}): client={len(client_files)} files, server={len(server_files)} files (embedded={embedded}, delta={omitted}) -> {out_dir}")


if __name__ == "__main__":
    main()
