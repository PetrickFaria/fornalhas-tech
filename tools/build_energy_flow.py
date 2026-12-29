"""Regenerate the animation tiles using the existing channel and lens masks."""

from math import hypot, sqrt
from pathlib import Path

TEXTURES = Path(__file__).resolve().parents[1] / "src/main/resources/assets/fornalhastech/textures/block"
FRAMES = 24
SIZE = 64
PANELS = 5
CORNER_SIZE = 16
CORNER_START = (SIZE - CORNER_SIZE) // 2
PANEL_INSET = 7 / SIZE
PULSE_WIDTH = 0.25
PULSE_EDGE = 0.035
LIMIT_FADE = 0.045


def smoothstep(low, high, value):
    t = max(0, min(1, (value - low) / (high - low)))
    return t * t * (3 - 2 * t)


def traveling_band(position, phase, count):
    half_width = PULSE_WIDTH / 2
    distances = [abs((phase + i / count - position + 0.5) % 1 - 0.5) for i in range(count)]
    band = 1 - smoothstep(half_width - PULSE_EDGE, half_width, min(distances))
    # Fade at the ends of the route so rings dissolve at the boundary.
    edge_fade = smoothstep(0, LIMIT_FADE, position) * smoothstep(0, LIMIT_FADE, 1 - position)
    return round(255 * (1 - band * edge_fade))


def panel_position(face, x, y):
    # Normalize to the luminous channels rather than the unused tile margins.
    u = (x - PANEL_INSET) / (1 - 2 * PANEL_INSET)
    v = (y - PANEL_INSET) / (1 - 2 * PANEL_INSET)
    if face == 0:
        return abs(u - 0.5) + abs(v - 0.5)
    if face == 1:
        return 1 - (abs(u - 0.5) + abs(v - 0.5))
    if face in (2, 3):
        # Normalize the 45-degree projection by its full diagonal span.
        # West and east have opposite U axes in the model.
        toward_front = 1 - u if face == 2 else u
        return (toward_front + v) / 2
    return hypot(2 * u - 1, 2 * v - 1) / sqrt(2)


def write_frame(frame, mask):
    from PIL import Image

    phase = frame / FRAMES
    path = TEXTURES / f"energy_flow_{frame}.png"
    image = Image.new("RGBA", (SIZE, (PANELS + 1) * SIZE))
    for face in range(PANELS):
        for y in range(SIZE):
            for x in range(SIZE):
                row = face * SIZE + y
                position = panel_position(face, (x + 0.5) / SIZE, (y + 0.5) / SIZE)
                shade = traveling_band(position, phase, 3)
                image.putpixel((x, row), (shade, shade, shade, mask.getpixel((x, row))))
    for y in range(CORNER_SIZE):
        for x in range(CORNER_SIZE):
            radius = abs((x + 0.5) / CORNER_SIZE - 0.5) + abs((y + 0.5) / CORNER_SIZE - 0.5)
            shade = traveling_band(radius, phase, 3)
            image.putpixel((CORNER_START + x, PANELS * SIZE + CORNER_START + y), (shade, shade, shade, 255))
    image.save(path, optimize=True)
    path.with_suffix(".png.mcmeta").write_text('{"texture":{"blur":false,"clamp":true}}\n')


if __name__ == "__main__":
    from PIL import Image

    with Image.open(TEXTURES / "energy_flow_0.png") as original:
        mask = original.convert("RGBA").getchannel("A").crop((0, 0, SIZE, PANELS * SIZE))
    for frame in range(FRAMES):
        write_frame(frame, mask)
