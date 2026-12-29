"""Rebuild the moving grayscale bands while preserving the five panel masks."""

import math
from pathlib import Path

from PIL import Image

TEXTURES = Path(__file__).resolve().parents[1] / "src/main/resources/assets/fornalhastech/textures/block"
FRAME_ORDER = (0, 7, 8, 1, 9, 5, 10, 2, 11, 3, 12, 13, 4, 14, 6, 15)
SIZE = 64
CORNER_SIZE = 16
CORNER_START = (SIZE - CORNER_SIZE) // 2
PANEL_INSET = 7 / SIZE


def clamp(x):
    return max(0, min(1, x))


def shade(distance, inner, outer):
    t = clamp((distance - inner) / (outer - inner))
    return round(171 + 84 * t * t * (3 - 2 * t))


def traveling_band(position, phase):
    distance = abs((phase - position + 0.5) % 1 - 0.5)
    return shade(distance, 0.12, 0.34)


def panel_shade(face, x, y, phase):
    u = clamp((x - PANEL_INSET) / (1 - 2 * PANEL_INSET))
    v = clamp((y - PANEL_INSET) / (1 - 2 * PANEL_INSET))
    if face == 0:
        return traveling_band(abs(2 * u - 1), phase)
    if face == 1:
        return traveling_band(1 - abs(2 * u - 1), phase)
    if face in (2, 3):
        # On the west panel U increases toward the back. On the east panel
        # it increases toward the front. The V term carries the pulse down
        # each vertical rail instead of lighting the whole rail at once.
        toward_front = 1 - u if face == 2 else u
        return traveling_band(0.83 * toward_front + 0.17 * v, phase)
    distance_from_center = max(abs(2 * u - 1), abs(2 * v - 1))
    radius = (1 - math.cos(math.tau * phase)) / 2
    return shade(abs(distance_from_center - radius), 0.16, 0.34)


def rebuild(frame, phase):
    path = TEXTURES / f"energy_flow_{frame}.png"
    with Image.open(path) as original:
        mask = original.convert("RGBA").getchannel("A").crop((0, 0, SIZE, 5 * SIZE))
    image = Image.new("RGBA", (SIZE, 6 * SIZE))
    for face in range(5):
        for y in range(SIZE):
            for x in range(SIZE):
                row = face * SIZE + y
                gray = panel_shade(face, (x + 0.5) / SIZE, (y + 0.5) / SIZE, phase)
                image.putpixel((x, row), (gray, gray, gray, mask.getpixel((x, row))))
    for y in range(CORNER_SIZE):
        for x in range(CORNER_SIZE):
            radius = max(abs(2 * (x + 0.5) / CORNER_SIZE - 1), abs(2 * (y + 0.5) / CORNER_SIZE - 1))
            gray = traveling_band(radius, phase)
            image.putpixel((CORNER_START + x, 5 * SIZE + CORNER_START + y), (gray, gray, gray, 255))
    image.save(path, optimize=True)


if __name__ == "__main__":
    for index, frame in enumerate(FRAME_ORDER):
        rebuild(frame, index / len(FRAME_ORDER))
