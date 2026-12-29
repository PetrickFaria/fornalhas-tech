"""Generate the Tech Upgrade item resources and the two replacement front panels."""

import json
from pathlib import Path

from PIL import Image, ImageDraw

RESOURCES = Path(__file__).resolve().parents[1] / "src/main/resources"
ASSETS = RESOURCES / "assets/fornalhastech"
TEXTURES = ASSETS / "textures"
TIERS = {
    "iron": ("Ferro", "Iron", None, ("#363d42", "#68747d", "#a6b0b8", "#e3e9eb")),
    "gold": ("Ouro", "Gold", "gold_ingot", ("#59381d", "#a56c24", "#eab23b", "#ffe782")),
    "emerald": ("Esmeralda", "Emerald", "emerald", ("#164935", "#248754", "#45c477", "#a1eda5")),
    "diamond": ("Diamante", "Diamond", "diamond", ("#21545e", "#278c9c", "#54cdd6", "#b0f4ec")),
    "netherite": ("Netherita", "Netherite", "netherite_ingot", ("#382a29", "#68524a", "#a17c6c", "#d0a897")),
}
CATEGORIES = {
    "fuel": ("Eficiência de Combustível", "Fuel Efficiency", "coal"),
    "mineral": ("Eficiência Mineral", "Mineral Efficiency", "raw_iron"),
    "generator": ("Geração Energética", "Power Generation", "redstone_block"),
}
SYMBOLS = {
    "fuel": (
        [".........", "...aa....", "..abca...", ".abdcba..", ".accbca..",
         "abccdbba.", ".abccba..", "..abaa...", "........."],
        ("#14161b", "#2e333c", "#4d555e", "#68717c"),
    ),
    "mineral": (
        [".........", "...aa....", "..abda...", ".abdcbaa.", ".accbcba.",
         "abddcbda.", ".abbccba.", "..aaaaa..", "........."],
        ("#52382d", "#855e4d", "#b88a70", "#e3b396"),
    ),
    "generator": (
        [".........", ".aaaaaaa.", ".addcdda.", ".adcbbca.", ".acddbca.",
         ".adcbcca.", ".acccdda.", ".aaaaaaa.", "........."],
        ("#550d1c", "#a91625", "#ed2d38", "#ff6860"),
    ),
}


def write_json(path, data):
    path.write_text(json.dumps(data, ensure_ascii=False, indent=2) + "\n")


def draw_sprite(category, metal):
    dark, mid, light, edge = metal
    image = Image.new("RGBA", (16, 16))
    draw = ImageDraw.Draw(image)
    draw.polygon([(4, 1), (11, 1), (14, 4), (14, 11), (11, 14), (4, 14), (1, 11), (1, 4)],
                 fill="#17181d")
    draw.polygon([(4, 2), (11, 2), (13, 4), (13, 11), (11, 13), (4, 13), (2, 11), (2, 4)],
                 fill=dark)
    draw.line([(2, 10), (2, 4), (4, 2), (11, 2), (13, 4)], fill=light)
    draw.line([(4, 3), (7, 3)], fill=edge)
    draw.line([(11, 12), (12, 11), (12, 5)], fill=mid)
    draw.rectangle((4, 4, 11, 11), fill="#10141a")
    for x, y in ((3, 7), (12, 7), (7, 12)):
        draw.line((x, y, x + (y == 12), y + (y == 7)), fill=mid)
    draw.point((3, 5), fill=edge)
    draw.point((12, 10), fill=dark)

    rows, palette = SYMBOLS[category]
    for y, row in enumerate(rows, 3):
        for x, pixel in enumerate(row, 3):
            if pixel != ".":
                draw.point((x, y), fill=palette[ord(pixel) - ord("a")])
    if category == "generator":
        for x in (5, 10):
            draw.line((x, 4, x, 5), fill=mid)
            draw.line((x, 10, x, 11), fill=light)
        for x in (4, 11):
            draw.line((x, 7, x, 8), fill=light)
    return image


def build_items():
    lang_dir = ASSETS / "lang"
    pt = json.loads((lang_dir / "pt_br.json").read_text())
    en = {}
    for category, (pt_name, en_name, ingredient) in CATEGORIES.items():
        previous = None
        for tier, (pt_tier, en_tier, material, metal) in TIERS.items():
            identifier = f"upgrade_{category}_{tier}"
            pt[f"item.fornalhastech.{identifier}"] = f"Aprimorador de {pt_name} ({pt_tier})"
            en[f"item.fornalhastech.{identifier}"] = f"{en_tier} {en_name} Upgrade"
            draw_sprite(category, metal).save(TEXTURES / "item" / f"{identifier}.png", optimize=True)
            write_json(ASSETS / "items" / f"{identifier}.json",
                       {"model": {"type": "minecraft:model", "model": f"fornalhastech:item/{identifier}"}})
            write_json(ASSETS / "models/item" / f"{identifier}.json",
                       {"parent": "minecraft:item/generated", "textures": {"layer0": f"fornalhastech:item/{identifier}"}})
            key = {"n": "minecraft:iron_nugget"}
            if previous is None:
                pattern = ["nRn", "RCR", "nRn"]
                key.update({"R": "minecraft:redstone", "C": f"minecraft:{ingredient}"})
            else:
                pattern = ["nMn", "nPn", "nnn"]
                key.update({"M": f"minecraft:{material}", "P": f"fornalhastech:{previous}"})
            write_json(RESOURCES / "data/fornalhastech/recipe" / f"{identifier}.json",
                       {"type": "minecraft:crafting_shaped", "category": "misc", "pattern": pattern,
                        "key": key, "result": {"id": f"fornalhastech:{identifier}", "count": 1}})
            previous = identifier

    pt.update({
        "tooltip.fornalhastech.upgrade.fuel": "Reduz o consumo de combustível em %s%%.",
        "tooltip.fornalhastech.upgrade.mineral": "%s%% de chance de obter um lingote adicional de minério bruto.",
        "tooltip.fornalhastech.upgrade.generator": "Ativa o modo gerador. Capacidade: %s ER.",
        "container.fornalhastech.generator": "Gerador de Energia Redstônica",
        "container.fornalhastech.generator.energy": "%s / %s ER",
    })
    en.update({
        "tooltip.fornalhastech.upgrade.fuel": "Reduces fuel consumption by %s%%.",
        "tooltip.fornalhastech.upgrade.mineral": "%s%% chance of an extra ingot from raw ore.",
        "tooltip.fornalhastech.upgrade.generator": "Enables generator mode. Capacity: %s FE.",
        "container.fornalhastech.generator": "Redstone Energy Generator",
        "container.fornalhastech.generator.energy": "%s / %s FE",
    })
    write_json(lang_dir / "pt_br.json", pt)
    write_json(lang_dir / "en_us.json", en)


def build_fronts():
    for suffix in ("", "_neutral"):
        base = Image.open(TEXTURES / "block" / f"tech_base_flat_north{suffix}.png").convert("RGBA")
        blast = base.copy()
        draw = ImageDraw.Draw(blast)
        # Heavy steel intake, with a recessed horizontal grille.
        draw.polygon([(20, 11), (43, 11), (45, 15), (45, 23), (18, 23), (18, 15)], fill="#30373c")
        draw.rectangle((20, 14, 43, 22), fill="#14181b")
        for y in (15, 18, 21):
            draw.line((21, y, 42, y), fill="#6c787d")
            draw.line((21, y + 1, 42, y + 1), fill="#323a40")
        for x in (24, 31, 38):
            draw.rectangle((x, 14, x + 1, 22), fill="#495459")
        draw.line((21, 12, 42, 12), fill="#9ba6aa")
        for x in (18, 45):
            draw.point((x, 22), fill="#b2bcc1")
        blast.save(TEXTURES / "block" / f"tech_front_blast{suffix}.png", optimize=True)

        smoker = base.copy()
        draw = ImageDraw.Draw(smoker)
        # Dark wood smoke box with iron bands and an exhaust slit.
        draw.polygon([(20, 11), (43, 11), (45, 15), (45, 23), (18, 23), (18, 15)], fill="#382822")
        for x in range(20, 44, 4):
            draw.rectangle((x, 13, x + 2, 22), fill="#735340" if x % 8 else "#664735")
            draw.line((x + 1, 15, x + 1, 20), fill="#805d46")
        for x in (22, 39):
            draw.rectangle((x, 12, x + 2, 22), fill="#4a4d4c")
            draw.line((x, 12, x, 22), fill="#81817a")
            draw.point((x + 1, 21), fill="#a5a093")
        draw.rectangle((27, 15, 36, 19), fill="#262121")
        draw.line((27, 15, 36, 15), fill="#a5988b")
        draw.line((29, 17, 34, 17), fill="#0e0c0b")
        smoker.save(TEXTURES / "block" / f"tech_front_smoker{suffix}.png", optimize=True)


if __name__ == "__main__":
    build_items()
    build_fronts()
