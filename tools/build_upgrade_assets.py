"""Generate the Tech Upgrade item resources and the two replacement front panels."""

import json
from argparse import ArgumentParser
from io import BytesIO
from pathlib import Path
from zipfile import ZipFile

from PIL import Image, ImageChops, ImageDraw, ImageFont, ImageOps

RESOURCES = Path(__file__).resolve().parents[1] / "src/main/resources"
ASSETS = RESOURCES / "assets/fornalhastech"
TEXTURES = ASSETS / "textures"
TIERS = {
    "copper": ("Cobre", "Copper", "copper_ingot", 0xE59B70),
    "iron": ("Ferro", "Iron", "iron_ingot", 0xF2F3F6),
    "gold": ("Ouro", "Gold", "gold_ingot", 0xFFCC53),
    "emerald": ("Esmeralda", "Emerald", "emerald", 0x5BD481),
    "diamond": ("Diamante", "Diamond", "diamond", 0x66DEEE),
    "netherite": ("Netherita", "Netherite", "netherite_ingot", 0x82746D),
}
CATEGORIES = {
    "fuel": ("Eficiência de Combustível", "Fuel Efficiency", "coal"),
    "mineral": ("Eficiência Mineral", "Mineral Efficiency", "raw_iron"),
    "generator": ("Geração Energética", "Power Generation", "redstone_block"),
    "storage": ("Armazenamento", "Storage", "chest"),
}
CONTENTS = {"fuel": "item/coal", "mineral": "item/raw_iron", "generator": "block/redstone_block"}
ROW_LABELS = {"fuel": "Combustível", "mineral": "Mineral", "generator": "Energia", "storage": "Armazenamento"}
SIZE = 32
OPENING = 24
ITEM_SIZE = 18
NEAREST = Image.Resampling.NEAREST


def write_json(path, data):
    path.write_text(json.dumps(data, ensure_ascii=False, indent=2) + "\n")


def read_texture(client, path):
    with Image.open(BytesIO(client.read(f"assets/minecraft/textures/{path}.png"))) as image:
        return image.convert("RGBA")


def resize_frame(wood):
    # Map the 2-pixel strips around the leather in the 16x16 vanilla texture.
    source_x = (1, 3, 13, 15)
    source_y = (3, 5, 13, 15)
    target = (0, 4, 28, SIZE)
    frame = Image.new("RGBA", (SIZE, SIZE))
    # Bake a neutral brightness map so Minecraft can tint the wood by material.
    wood = ImageOps.grayscale(wood).point(lambda sample: min(255, round(sample * 255 / 214)))
    for row in range(3):
        for column in range(3):
            if row == column == 1:
                continue
            strip = wood.crop((source_x[column], source_y[row], source_x[column + 1], source_y[row + 1]))
            extent = (target[column + 1] - target[column], target[row + 1] - target[row])
            frame.paste(strip.resize(extent, NEAREST).convert("RGBA"), (target[column], target[row]))
    return frame


def center_texture(image, extent):
    # Fit the visible sprite instead of counting its original transparent margin.
    image = image.crop(image.getbbox())
    scale = extent / max(image.size)
    patch = image.resize((round(image.width * scale), round(image.height * scale)), NEAREST)
    centered = Image.new("RGBA", (SIZE, SIZE))
    centered.paste(patch, ((SIZE - patch.width) // 2, (SIZE - patch.height) // 2))
    return centered


def add_energy_grille(frame, center):
    frame = frame.copy()
    center = center.copy()
    # The 20 remaining pixels in each axis form openings of 7, 6 and 7 pixels.
    shades = {11: 231, 12: 186, 19: 186, 20: 231}
    for y in range(4, 28):
        for x in range(4, 28):
            shade = max(shades.get(x, 0), shades.get(y, 0))
            if shade:
                frame.putpixel((x, y), (shade, shade, shade, 255))
                # Keep the two generated model layers disjoint, including at the intersections.
                center.putpixel((x, y), (0, 0, 0, 0))
    return frame, center


def add_darker_backing(frame, center):
    frame = frame.copy()
    for y in range(4, 28):
        for x in range(4, 28):
            # Cover only the visible gaps. The tinted layer never covers item pixels.
            if center.getpixel((x, y))[3] == 0:
                frame.putpixel((x, y), (105, 105, 105, 255))
    return frame


def chest_front(texture):
    front = Image.new("RGBA", (14, 14))
    # SOUTH faces of the vanilla chest model: body, lid, and lock.
    front.paste(texture.crop((42, 33, 56, 43)).transpose(Image.Transpose.FLIP_TOP_BOTTOM), (0, 4))
    front.paste(texture.crop((42, 14, 56, 19)).transpose(Image.Transpose.FLIP_TOP_BOTTOM), (0, 0))
    front.paste(texture.crop((4, 1, 6, 5)).transpose(Image.Transpose.FLIP_TOP_BOTTOM), (6, 3))
    return front


def build_sprites(client_jar):
    with ZipFile(client_jar) as client:
        frame = resize_frame(read_texture(client, "item/item_frame"))
        contents = {
            category: center_texture(read_texture(client, path),
                                     OPENING if category == "generator" else ITEM_SIZE)
            for category, path in CONTENTS.items()
        }
        contents["storage"] = center_texture(chest_front(read_texture(client, "entity/chest/normal")), ITEM_SIZE)

    item_textures = TEXTURES / "item"
    generator_frame, contents["generator"] = add_energy_grille(frame, contents["generator"])
    frames = {"generator": generator_frame}
    frame.save(item_textures / "upgrade_frame.png", optimize=True)
    for category, center in contents.items():
        if category != "generator":
            frames[category] = add_darker_backing(frame, center)
        frame_name = f"upgrade_{category}_frame"
        frames[category].save(item_textures / f"{frame_name}.png", optimize=True)
        center.save(item_textures / f"upgrade_center_{category}.png", optimize=True)
        for tier, (_, _, _, tint) in TIERS.items():
            identifier = f"upgrade_{category}_{tier}"
            (item_textures / f"{identifier}.png").unlink(missing_ok=True)
            write_json(ASSETS / "items" / f"{identifier}.json", {
                "model": {
                    "type": "minecraft:model",
                    "model": f"fornalhastech:item/{identifier}",
                    "tints": [{"type": "minecraft:constant", "value": tint},
                              {"type": "minecraft:constant", "value": 0xFFFFFF}],
                }
            })
            write_json(ASSETS / "models/item" / f"{identifier}.json", {
                "parent": "minecraft:item/generated",
                "textures": {"layer0": f"fornalhastech:item/{frame_name}",
                             "layer1": f"fornalhastech:item/upgrade_center_{category}"},
            })
    return frames, contents


def build_sheet(destination, frames, contents):
    sheet = Image.new("RGB", (173 + len(TIERS) * 191, 153 + 181 * len(contents)), "#172129")
    draw = ImageDraw.Draw(sheet)
    heading = ImageFont.truetype("DejaVuSans-Bold.ttf", 27)
    label = ImageFont.truetype("DejaVuSans-Bold.ttf", 17)
    small = ImageFont.truetype("DejaVuSans.ttf", 15)
    title = {("generator",): "Aprimoradores de Geração Energética",
             ("fuel", "mineral"): "Aprimoradores de Eficiência",
             ("storage",): "Aprimoradores de Armazenamento"}.get(tuple(contents), "Aprimoradores Tech")
    draw.text((27, 20), title, font=heading, fill="#F0F4F6")
    draw.text((28, 59), "Sprites de 32 × 32 px · Ampliação 4× e tamanho de slot de 16 px",
              font=small, fill="#B9C8D0")
    for column, (material, _, _, _) in enumerate(TIERS.values()):
        draw.text((237 + column * 191, 108), material, font=label, fill="#E0E9EC", anchor="mt")
    for row, (category, center) in enumerate(contents.items()):
        category_frame = frames[category]
        top = 145 + 181 * row
        if len(contents) > 1:
            draw.text((18, top + 68), ROW_LABELS[category], font=small, fill="#E0E9EC")
        for column, (_, _, _, color) in enumerate(TIERS.values()):
            x = 173 + 191 * column
            rgb = (color >> 16, (color >> 8) & 255, color & 255)
            colored = ImageChops.multiply(category_frame, Image.new("RGBA", category_frame.size, (*rgb, 255)))
            sprite = Image.alpha_composite(colored, center)
            draw.rectangle((x, top, x + 127, top + 127), fill="#2A343C")
            large = sprite.resize((128, 128), NEAREST)
            sheet.paste(large, (x, top), large)
            item = sprite.resize((16, 16), NEAREST)
            slot_x, slot_y = x + 55, top + 138
            draw.rectangle((slot_x - 1, slot_y - 1, slot_x + 16, slot_y + 16), fill="#373737")
            draw.rectangle((slot_x, slot_y, slot_x + 15, slot_y + 15), fill="#8B8B8B")
            sheet.paste(item, (slot_x, slot_y), item)
    sheet.save(destination, optimize=True)


DATA = RESOURCES / "data/fornalhastech"


def unlock_recipe(identifier, ingredient):
    qualified = f"fornalhastech:{identifier}"
    path = DATA / "advancement/recipes" / f"{identifier}.json"
    path.parent.mkdir(parents=True, exist_ok=True)
    write_json(path, {
        "parent": "minecraft:recipes/root",
        "criteria": {
            "has_ingredient": {
                "trigger": "minecraft:inventory_changed", "conditions": {"items": [{"items": ingredient}]},
            },
            "has_recipe": {
                "trigger": "minecraft:recipe_unlocked", "conditions": {"recipe": qualified},
            },
        },
        "requirements": [["has_ingredient", "has_recipe"]],
        "rewards": {"recipes": [qualified]},
    })


def write_shaped(identifier, pattern, key, unlock_ingredient):
    write_json(DATA / "recipe" / f"{identifier}.json", {
        "type": "minecraft:crafting_shaped", "category": "misc", "pattern": pattern,
        "key": key, "result": {"id": f"fornalhastech:{identifier}", "count": 1},
    })
    unlock_recipe(identifier, unlock_ingredient)


def write_smithing(identifier, previous):
    base = f"fornalhastech:{previous}"
    write_json(DATA / "recipe" / f"{identifier}.json", {
        "type": "minecraft:smithing_transform",
        "template": "minecraft:netherite_upgrade_smithing_template",
        "base": base, "addition": "minecraft:netherite_ingot",
        "result": {"id": f"fornalhastech:{identifier}"},
    })
    unlock_recipe(identifier, base)


def build_core_recipes():
    previous = "core_base"
    for tier in ("copper", "iron", "gold", "emerald", "diamond"):
        identifier = f"core_{tier}"
        write_shaped(identifier, ["LML", "LAL", "LLL"], {
            "L": "minecraft:iron_ingot", "M": f"minecraft:{tier}_block", "A": f"fornalhastech:{previous}",
        }, f"fornalhastech:{previous}")
        previous = identifier
    write_smithing("core_netherite", previous)


def build_items():
    lang_dir = ASSETS / "lang"
    pt = json.loads((lang_dir / "pt_br.json").read_text())
    en = json.loads((lang_dir / "en_us.json").read_text())
    for category, (pt_name, en_name, ingredient) in CATEGORIES.items():
        previous = None
        for tier, (pt_tier, en_tier, material, _) in TIERS.items():
            identifier = f"upgrade_{category}_{tier}"
            pt[f"item.fornalhastech.{identifier}"] = f"Aprimorador de {pt_name} ({pt_tier})"
            en[f"item.fornalhastech.{identifier}"] = f"{en_tier} {en_name} Upgrade"
            if tier == "copper":
                write_shaped(identifier, ["RCR", "CIC", "RCR"], {
                    "R": "minecraft:redstone", "C": "minecraft:copper_ingot", "I": f"minecraft:{ingredient}",
                }, f"minecraft:{ingredient}")
            elif tier == "netherite":
                write_smithing(identifier, previous)
            else:
                write_shaped(identifier, ["LML", "MAM", "LML"], {
                    "L": "minecraft:iron_ingot", "M": f"minecraft:{material}", "A": f"fornalhastech:{previous}",
                }, f"fornalhastech:{previous}")
            previous = identifier

    pt.update({
        "item.fornalhastech.core_copper": "Núcleo Tech (Cobre)",
        "container.fornalhastech.tech_furnace.core_copper": "Fornalha Tech (Cobre)",
        "tooltip.fornalhastech.upgrade.storage": "Entrada: %s · Combustível: %s · Saída: %s",
        "container.fornalhastech.storage.fuel": "Combustível",
        "container.fornalhastech.storage.input": "Entrada",
        "container.fornalhastech.storage.output": "Saída",
        "container.fornalhastech.storage.empty_slots": "Esvazie os slots adicionais que serão fechados.",
        "tooltip.fornalhastech.upgrade.fuel": "Reduz o consumo de combustível em %s%%.",
        "tooltip.fornalhastech.upgrade.mineral": "%s%% de chance de obter um lingote adicional de minério bruto.",
        "tooltip.fornalhastech.upgrade.generator": "Ativa o modo gerador. Capacidade: %s ER.",
        "container.fornalhastech.generator": "Gerador de Energia Redstônica",
        "container.fornalhastech.generator.energy": "%s / %s ER",
    })
    en.update({
        "item.fornalhastech.core_copper": "Tech Core (Copper)",
        "container.fornalhastech.tech_furnace.core_copper": "Tech Furnace (Copper)",
        "tooltip.fornalhastech.upgrade.storage": "Input: %s · Fuel: %s · Output: %s",
        "container.fornalhastech.storage.fuel": "Fuel",
        "container.fornalhastech.storage.input": "Input",
        "container.fornalhastech.storage.output": "Output",
        "container.fornalhastech.storage.empty_slots": "Empty the additional slots that would close.",
        "tooltip.fornalhastech.upgrade.fuel": "Reduces fuel consumption by %s%%.",
        "tooltip.fornalhastech.upgrade.mineral": "%s%% chance of an extra ingot from raw ore.",
        "tooltip.fornalhastech.upgrade.generator": "Enables generator mode. Capacity: %s FE.",
        "container.fornalhastech.generator": "Redstone Energy Generator",
        "container.fornalhastech.generator.energy": "%s / %s ER",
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
    parser = ArgumentParser(description=__doc__)
    parser.add_argument("client_jar", type=Path, help="Local Minecraft 1.21.11 client JAR")
    parser.add_argument("--sheet", type=Path, help="Optional PNG showing all upgrades")
    parser.add_argument("--storage-sheet", type=Path, help="Optional PNG showing the storage items")
    parser.add_argument("--generator-sheet", type=Path, help="Optional PNG showing the generator items")
    parser.add_argument("--efficiency-sheet", type=Path, help="Optional PNG showing the efficiency items")
    parser.add_argument("--sprites-only", action="store_true", help="Skip recipe, translation and front panel generation")
    args = parser.parse_args()
    frames, contents = build_sprites(args.client_jar)
    if args.sheet:
        build_sheet(args.sheet, frames, contents)
    if args.storage_sheet:
        build_sheet(args.storage_sheet, frames, {"storage": contents["storage"]})
    if args.generator_sheet:
        build_sheet(args.generator_sheet, frames, {"generator": contents["generator"]})
    if args.efficiency_sheet:
        build_sheet(args.efficiency_sheet, frames, {category: contents[category] for category in ("fuel", "mineral")})
    if not args.sprites_only:
        build_items()
        build_core_recipes()
        build_fronts()
