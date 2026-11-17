"""Assemble the client or server distribution from common/ + <side>/.

Usage: python tools/assemble.py client|server <output dir or .zip>
"""
import hashlib, json, os, shutil, sys, zipfile

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
side, out = sys.argv[1], sys.argv[2]
if side not in ("client", "server"):
    sys.exit("side must be client or server")

files = {}
for layer in ("common", side):
    base = os.path.join(ROOT, layer)
    for d, _, names in os.walk(base):
        for name in names:
            if name == ".gitkeep" or name.endswith(".example"):
                continue
            path = os.path.join(d, name)
            rel = os.path.relpath(path, base).replace("\\", "/")
            if rel in files:
                sys.exit(f"conflict: {rel} exists in common/ and {side}/")
            files[rel] = path

registry = {item["path"]: item for item in json.load(open(os.path.join(ROOT, "licenses.json"), encoding="utf-8"))["mods"]}
for rel, path in files.items():
    if rel.startswith("mods/"):
        key = os.path.relpath(path, ROOT).replace("\\", "/")
        entry = registry.get(key)
        if entry is None:
            sys.exit(f"{key} is missing from licenses.json")
        with open(path, "rb") as handle:
            if hashlib.sha256(handle.read()).hexdigest() != entry["sha256"]:
                sys.exit(f"{key}: SHA-256 differs from licenses.json (is Git LFS installed?)")

if out.endswith(".zip"):
    os.makedirs(os.path.dirname(os.path.abspath(out)), exist_ok=True)
    with zipfile.ZipFile(out, "w", zipfile.ZIP_DEFLATED) as archive:
        for rel in sorted(files):
            archive.write(files[rel], rel)
else:
    for rel, path in files.items():
        target = os.path.join(out, *rel.split("/"))
        os.makedirs(os.path.dirname(target), exist_ok=True)
        shutil.copyfile(path, target)
print(f"{side}: {len(files)} files -> {out}")
