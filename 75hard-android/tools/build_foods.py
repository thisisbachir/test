"""Builds app/src/main/assets/foods/foods.tsv, the food database bundled in the app.

Sources:
  * USDA FoodData Central (Foundation Foods + SR Legacy), public domain. Read from the compact JSON
    export in github.com/vishveshshah1/macrosnap (src/data/usda-foods.json, MIT), passed as argv[1].
  * tools/chinese_foods.tsv: common Chinese dishes and staples, approximate values per 100 g.

Output columns (tab separated, per 100 g): id, name, category, kcal, protein, carbs, fat,
serving grams, serving name.

    python3 tools/build_foods.py path/to/usda-foods.json
"""
import json
import pathlib
import re
import sys

ROOT = pathlib.Path(__file__).resolve().parent.parent
OUT = ROOT / "app/src/main/assets/foods/foods.tsv"
SKIP_CATEGORIES = {"Baby Foods", "Quality Control Materials"}

# Household servings for everyday foods (grams, label), matched against the cleaned name.
SERVINGS = [
    (r"^Egg, whole, (raw, fresh|cooked)", 50, "1 large egg"),
    (r"^Bananas, raw$", 118, "1 medium banana"),
    (r"^Apples, raw", 182, "1 medium apple"),
    (r"^Oranges, raw", 140, "1 orange"),
    (r"^Bread, (white|whole-wheat)", 30, "1 slice"),
    (r"^Milk, ", 244, "1 cup (240 ml)"),
    (r"^Oats", 40, "1/2 cup dry"),
    (r"^Peanut butter", 32, "2 tbsp"),
    (r"^Yogurt, Greek", 170, "1 pot"),
    (r"^Oil, ", 13.6, "1 tbsp"),
    (r"^Butter, ", 14, "1 tbsp"),
    (r"^Rice, .*cooked", 158, "1 cup cooked"),
    (r"^Chicken, broiler.*breast.*cooked", 140, "1 breast"),
]


def clean(name: str) -> str:
    name = re.sub(r"\s*\(Includes foods for USDA's Food Distribution Program\)", "", name)
    return re.sub(r"\s+", " ", name).strip()


def num(x):
    return "" if x is None else f"{x:g}"


def main(src: str) -> None:
    data = json.load(open(src))
    cats = data["categories"]
    cols = data["columns"]
    i_kcal, i_p, i_f, i_c = (4 + cols.index(c) for c in ("kcal", "protein_g", "fat_g", "carbs_g"))
    rows, seen = [], set()
    for f in data["foods"]:
        name = clean(f[1])
        cat = cats.get(str(f[2]), "")
        if cat in SKIP_CATEGORIES or name.lower() in seen:
            continue
        p, fat, c = (f[i] or 0.0 for i in (i_p, i_f, i_c))
        kcal = f[i_kcal]
        if kcal is None:
            if p == fat == c == 0:
                continue
            kcal = round(p * 4 + c * 4 + fat * 9)
        seen.add(name.lower())
        serving = next(((g, label) for pat, g, label in SERVINGS if re.search(pat, name)), (None, ""))
        rows.append(["u%d" % f[0], name, cat, num(kcal), num(round(p, 2)), num(round(c, 2)), num(round(fat, 2)), num(serving[0]), serving[1]])
    for line in (ROOT / "tools/chinese_foods.tsv").read_text(encoding="utf-8").splitlines():
        if line.strip() and not line.startswith("#"):
            rows.append(line.split("\t"))
    OUT.parent.mkdir(parents=True, exist_ok=True)
    with open(OUT, "w", encoding="utf-8") as out:
        out.write("# Per 100 g. USDA FoodData Central (public domain) and common Chinese dishes (estimates).\n")
        for r in rows:
            out.write("\t".join(r) + "\n")
    print(f"{len(rows)} foods -> {OUT} ({OUT.stat().st_size // 1024} KB)")


if __name__ == "__main__":
    main(sys.argv[1])
