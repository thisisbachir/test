#!/usr/bin/env python3
"""Bundle the exercise library: every exercise in free-exercise-db (public domain).

Writes into the app's assets:

    app/src/main/assets/exercises/exercises.json   (name, category, equipment, muscles, instructions)
    app/src/main/assets/exercises/<id>/0.webp, 1.webp  (start and end position, 360 px)

The app reads only these local files: nothing is fetched at runtime.

    git clone --depth 1 https://github.com/yuhonas/free-exercise-db /tmp/free-exercise-db
    python3 scripts/fetch_exercise_media.py --source /tmp/free-exercise-db

Needs Pillow with WebP support.
"""
import argparse
import io
import json
import pathlib
import re
import shutil
import sys

from PIL import Image

ROOT = pathlib.Path(__file__).resolve().parent.parent
MEDIA_MAP = ROOT / "app/src/main/java/com/seventyfivehard/tracker/program/MediaMap.kt"
OUT = ROOT / "app/src/main/assets/exercises"
FIELDS = ["id", "name", "category", "equipment", "level", "primaryMuscles", "secondaryMuscles", "instructions"]
WIDTH = 360
QUALITY = 60


def webp(path: pathlib.Path) -> bytes:
    image = Image.open(path).convert("RGB")
    image.thumbnail((WIDTH, WIDTH * 2))
    out = io.BytesIO()
    image.save(out, "WEBP", quality=QUALITY, method=6)
    return out.getvalue()


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--source", required=True, help="local clone of free-exercise-db")
    args = parser.parse_args()
    source = pathlib.Path(args.source)

    catalog = json.loads((source / "dist/exercises.json").read_text())
    ids = {e["id"] for e in catalog}
    used = set(re.findall(r'dataset\("([^"]+)"\)', MEDIA_MAP.read_text()))
    missing = sorted(used - ids)
    if missing:
        sys.exit(f"Not in the dataset, fix MediaMap.kt: {missing}")

    if OUT.exists():
        shutil.rmtree(OUT)
    OUT.mkdir(parents=True)
    entries = []
    for e in sorted(catalog, key=lambda x: x["name"].lower()):
        images = e.get("images", [])[:2]
        if len(images) < 2:
            continue
        folder = OUT / e["id"]
        folder.mkdir()
        for index, image in enumerate(images):
            (folder / f"{index}.webp").write_bytes(webp(source / "exercises" / image))
        entries.append({k: e.get(k) for k in FIELDS})
    (OUT / "exercises.json").write_text(json.dumps(entries, ensure_ascii=False, separators=(",", ":")) + "\n")
    size = sum(p.stat().st_size for p in OUT.rglob("*") if p.is_file())
    print(f"{len(entries)} exercises written to {OUT.relative_to(ROOT)} ({size / 1e6:.1f} MB)")


if __name__ == "__main__":
    main()
