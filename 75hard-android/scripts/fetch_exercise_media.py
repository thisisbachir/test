#!/usr/bin/env python3
"""Bundle the exercise images the program uses.

Reads every dataset id from MediaMap.kt, downloads those exercises from
free-exercise-db (public domain) and writes them into the app's assets:

    app/src/main/assets/exercises/exercises.json   (name, instructions, muscles)
    app/src/main/assets/exercises/<id>/0.jpg, 1.jpg (start and end position)

(The dataset keeps exercises.json under dist/ and the images under exercises/.)

The app reads only these local files: nothing is fetched at runtime.
Run once after changing MediaMap.kt:   python3 scripts/fetch_exercise_media.py
If raw.githubusercontent.com is blocked where you are, clone the dataset
somewhere it isn't and pass --source /path/to/free-exercise-db.
"""
import argparse
import json
import pathlib
import re
import shutil
import sys
import urllib.request

ROOT = pathlib.Path(__file__).resolve().parent.parent
MEDIA_MAP = ROOT / "app/src/main/java/com/seventyfivehard/tracker/program/MediaMap.kt"
OUT = ROOT / "app/src/main/assets/exercises"
BASE_URL = "https://raw.githubusercontent.com/yuhonas/free-exercise-db/main"
FIELDS = ["id", "name", "instructions", "primaryMuscles", "secondaryMuscles", "equipment"]


def read(source, path):
    if source:
        return (pathlib.Path(source) / path).read_bytes()
    with urllib.request.urlopen(f"{BASE_URL}/{path}", timeout=60) as response:
        return response.read()


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--source", help="local clone of free-exercise-db instead of downloading")
    args = parser.parse_args()

    ids = sorted(set(re.findall(r'dataset\("([^"]+)"\)', MEDIA_MAP.read_text())))
    catalog = {e["id"]: e for e in json.loads(read(args.source, "dist/exercises.json"))}
    missing = [i for i in ids if i not in catalog]
    if missing:
        sys.exit(f"Not in the dataset, fix MediaMap.kt: {missing}")

    if OUT.exists():
        shutil.rmtree(OUT)
    OUT.mkdir(parents=True)
    subset = []
    for exercise_id in ids:
        entry = catalog[exercise_id]
        subset.append({k: entry.get(k) for k in FIELDS})
        folder = OUT / exercise_id
        folder.mkdir()
        for index, image in enumerate(entry["images"][:2]):
            (folder / f"{index}.jpg").write_bytes(read(args.source, f"exercises/{image}"))
        print("ok", exercise_id)
    (OUT / "exercises.json").write_text(json.dumps(subset, indent=1, ensure_ascii=False) + "\n")
    print(f"{len(ids)} exercises written to {OUT.relative_to(ROOT)}")


if __name__ == "__main__":
    main()
