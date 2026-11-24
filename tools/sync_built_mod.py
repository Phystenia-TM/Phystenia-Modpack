"""Put a freshly built mod jar into a modpack layer and update licenses.json.

Removes older jars of the same mod (same --file-prefix) from the layer and their licenses.json
entries, copies the new jar and writes its SHA-256 and size. Prints "changed" or "unchanged".

Usage:
  python tools/sync_built_mod.py --jar explosion-optimizer/build/libs/x-1.0.0.jar --side server \
      --file-prefix explosion-optimizer-neoforge- --mod-id explosionopt --name "Explosion Optimizer" \
      --version 1.0.0 --license "All Rights Reserved"
"""
import argparse, hashlib, json, os, shutil

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))


def sha256(path):
    with open(path, "rb") as handle:
        return hashlib.sha256(handle.read()).hexdigest()


def main():
    p = argparse.ArgumentParser()
    p.add_argument("--jar", required=True)
    p.add_argument("--side", required=True, choices=["common", "client", "server"])
    p.add_argument("--file-prefix", required=True)
    p.add_argument("--mod-id", required=True)
    p.add_argument("--name", required=True)
    p.add_argument("--version", required=True)
    p.add_argument("--license", default="All Rights Reserved")
    a = p.parse_args()

    file = os.path.basename(a.jar)
    rel = f"{a.side}/mods/{file}"
    digest = sha256(a.jar)
    size = os.path.getsize(a.jar)

    lic_path = os.path.join(ROOT, "licenses.json")
    with open(lic_path, encoding="utf-8") as handle:
        data = json.load(handle)
    mods = data["mods"]

    current = next((m for m in mods if m["path"] == rel), None)
    if current and current["sha256"] == digest and os.path.isfile(os.path.join(ROOT, rel)):
        print("unchanged")
        return

    # drop older builds of this mod (any layer)
    for layer in ("common", "client", "server"):
        folder = os.path.join(ROOT, layer, "mods")
        if not os.path.isdir(folder):
            continue
        for name in os.listdir(folder):
            if name.startswith(a.file_prefix) and name.endswith(".jar"):
                os.remove(os.path.join(folder, name))
    mods[:] = [m for m in mods if m.get("modId") != a.mod_id and not m["file"].startswith(a.file_prefix)]

    shutil.copyfile(a.jar, os.path.join(ROOT, rel))
    mods.append({
        "path": rel,
        "side": a.side,
        "file": file,
        "sha256": digest,
        "size": size,
        "modId": a.mod_id,
        "name": a.name,
        "version": a.version,
        "license": a.license,
        "homepage": None,
        "source": None,
        "redistributionConfirmed": True,
    })
    mods.sort(key=lambda m: m["path"])
    with open(lic_path, "w", encoding="utf-8", newline="\n") as handle:
        json.dump(data, handle, ensure_ascii=False, indent=2)
        handle.write("\n")
    print("changed")


if __name__ == "__main__":
    main()
