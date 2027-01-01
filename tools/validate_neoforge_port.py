#!/usr/bin/env python3
"""Validates inset furnace geometry, neutral accents, and retained visual effects."""
import hashlib
import json
import re
import struct
import zlib
from collections import defaultdict
from colorsys import rgb_to_hsv
from itertools import combinations, product
from pathlib import Path

from build_energy_flow import FRAMES, PULSE_WIDTH, panel_position, traveling_band

ROOT = Path(__file__).resolve().parents[1]
ASSETS = ROOT / "src/main/resources/assets/fornalhastech"
JAVA = ROOT / "src/main/java/br/com/petrick/fornalhastech"
BLOCK = (JAVA / "block/TechFurnaceBlock.java").read_text()
BLOCKS = (JAVA / "registry/ModBlocks.java").read_text()
LIGHT = (JAVA / "block/FurnaceLightLevel.java").read_text()
ENTITY = (JAVA / "blockentity/TechFurnaceEntity.java").read_text()
PHASE = (JAVA / "client/EnergyFlowPhase.java").read_text()
RENDERER = (JAVA / "client/TechFurnaceEnergyRenderer.java").read_text()
IRIS_GLOW = (JAVA / "client/IrisGlowAtlas.java").read_text()
GLOW_FRAGMENT = (ASSETS / "shaders/core/tech_furnace_glow.fsh").read_text()
GLOW_VERTEX = (ASSETS / "shaders/core/tech_furnace_glow.vsh").read_text()
PARTICLES = (JAVA / "registry/ModParticles.java").read_text()
PROVIDER = (JAVA / "client/TechFlameParticleProvider.java").read_text()
CLIENT = (JAVA / "client/ClientEvents.java").read_text()
CUSTOM_GUI = (JAVA / "client/TechFurnaceCustomizationScreen.java").read_text()

def png_info(path):
    data = path.read_bytes()
    assert data[:8] == b"\x89PNG\r\n\x1a\n", path
    length = struct.unpack(">I", data[8:12])[0]
    assert data[12:16] == b"IHDR" and length == 13, path
    width, height, depth, color = struct.unpack(">IIBB", data[16:26])
    return width, height, depth, color

def sha(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()

def rgba_png(path):
    data = path.read_bytes()
    assert data[:8] == b"\x89PNG\r\n\x1a\n", path
    offset = 8
    compressed = bytearray()
    while offset < len(data):
        length = struct.unpack(">I", data[offset:offset + 4])[0]
        kind = data[offset + 4:offset + 8]
        chunk = data[offset + 8:offset + 8 + length]
        offset += length + 12
        if kind == b"IHDR":
            width, height, depth, color_type, compression, filtering, interlace = struct.unpack(">IIBBBBB", chunk)
            assert depth == 8 and color_type == 6 and compression == 0 and filtering == 0 and interlace == 0, path
        elif kind == b"IDAT":
            compressed.extend(chunk)
        elif kind == b"IEND":
            break
    raw = zlib.decompress(compressed)
    stride = width * 4
    rows = []
    prior = bytearray(stride)
    pos = 0
    for _ in range(height):
        filter_type = raw[pos]
        pos += 1
        scan = bytearray(raw[pos:pos + stride])
        pos += stride
        for i in range(stride):
            left = scan[i - 4] if i >= 4 else 0
            up = prior[i]
            upper_left = prior[i - 4] if i >= 4 else 0
            if filter_type == 1:
                scan[i] = (scan[i] + left) & 255
            elif filter_type == 2:
                scan[i] = (scan[i] + up) & 255
            elif filter_type == 3:
                scan[i] = (scan[i] + ((left + up) >> 1)) & 255
            elif filter_type == 4:
                p = left + up - upper_left
                pa, pb, pc = abs(p - left), abs(p - up), abs(p - upper_left)
                predictor = left if pa <= pb and pa <= pc else up if pb <= pc else upper_left
                scan[i] = (scan[i] + predictor) & 255
            else:
                assert filter_type == 0, (path, filter_type)
        rows.append(scan)
        prior = scan
    pixels = [tuple(row[i:i + 4]) for row in rows for i in range(0, stride, 4)]
    return (width, height), pixels

assert "mod_version=1.0.70" in (ROOT / "gradle.properties").read_text()
assert 'version="${version}"' in (ROOT / "src/main/resources/META-INF/neoforge.mods.toml").read_text()

# Only animation intensity may vary. The silhouettes and cutouts are the
# same masks as in 1.0.57.
assert FRAMES == 24 and f"public static final int FRAMES = {FRAMES};" in PHASE
assert "IDLE_CYCLE_TICKS = 80.0" in PHASE and "ACTIVE_CYCLE_TICKS = 40.0" in PHASE
assert "phase - phaseFrame" in RENDERER
panel_mask_sha = "eaaca9e064ce25a2c5ff348a41a2cd87bf68b0b30644bbb53a0d9f4bee851044"
corner_mask = bytes(255 if 24 <= x < 40 and 24 <= y < 40 else 0 for y in range(64) for x in range(64))
flow_frames = []
for i in range(FRAMES):
    image = ASSETS / f"textures/block/energy_flow_{i}.png"
    assert png_info(image) == (64, 384, 8, 6), (i, png_info(image))
    _, frame = rgba_png(image)
    flow_mask = bytes(pixel[3] for pixel in frame)
    assert hashlib.sha256(flow_mask[:5 * 4096]).hexdigest() == panel_mask_sha
    assert flow_mask[5 * 4096:] == corner_mask
    assert all(r == g == b for r, g, b, _ in frame)
    flow_frames.append([pixel[0] for pixel in frame])
    meta = json.loads((ASSETS / f"textures/block/energy_flow_{i}.png.mcmeta").read_text())
    assert meta == {"texture": {"blur": False, "clamp": True}}

assert PULSE_WIDTH == 0.25
for count in (1, 3):
    pos = 0.5
    phases = [traveling_band(pos, i / 2400, count) for i in range(2400)]
    starts = [i for i, shade in enumerate(phases) if shade < 255 and phases[i-1] == 255]
    assert len(starts) == count
    assert sum(shade < 255 for shade in phases) / (2400 * count) > 0.24
    assert sum(shade < 255 for shade in phases) / (2400 * count) <= 0.25
    assert min(phases) == 0 and max(phases) == 255
    assert all((b - a) == 2400 // count for a, b in zip(starts, starts[1:]))
    assert any(0 < shade < 255 for shade in phases)
assert traveling_band(0, 0, 3) == traveling_band(1, 0, 3) == 255

# Points on the same normal produce the same contours. Direction is set by
# the signed phase projection, independently of the number of pulses.
for x, y in ((0.61, 0.72), (0.69, 0.60), (0.77, 0.61)):
    front = panel_position(0, x, y)
    assert abs(front - panel_position(0, 1 - x, y)) < 1e-8
    assert abs(front - panel_position(0, x + 0.08, y - 0.08)) < 1e-8
    assert abs(front + panel_position(1, x, y) - 1) < 1e-8
    assert abs(panel_position(2, x, y) - panel_position(3, 1 - x, y)) < 1e-8
    assert abs(panel_position(2, x, y) - panel_position(2, x + 0.06, y + 0.06)) < 1e-8
    assert panel_position(2, x - 0.05, y) > panel_position(2, x, y)
assert panel_position(4, 0.75, 0.5) > panel_position(4, 0.625, 0.5)
assert abs(panel_position(4, 0.75, 0.5) - panel_position(4, 0.65, 0.7)) < 1e-8

for i, frame in enumerate(flow_frames):
    for face in range(5):
        for x, y in ((9, 31), (30, 31), (42, 18), (54, 49)):
            position = panel_position(face, (x + 0.5) / 64, (y + 0.5) / 64)
            assert frame[(face * 64 + y) * 64 + x] == traveling_band(position, i / FRAMES, 3)
    for x, y in ((24, 31), (29, 28), (35, 36), (31, 31)):
        radius = abs((x - 23.5) / 16 - 0.5) + abs((y - 23.5) / 16 - 0.5)
        assert frame[(5 * 64 + y) * 64 + x] == traveling_band(radius, i / FRAMES, 3)

contrast_source = (JAVA / "client/EnergyFlowContrast.java").read_text()
assert "DARK_LUMINANCE = 0.75F" in contrast_source
assert "mix(FLOW_DARK_LUMINANCE, 1.0, shade)" in GLOW_FRAGMENT
assert "if (flow.y == 0.0) discard;" in GLOW_FRAGMENT
assert "attenuateSrgb(glow.rgb, flow.x / flow.y)" in GLOW_FRAGMENT
assert "FLOW_CORNER_PIXELS" in GLOW_FRAGMENT and "FLOW_CORNER_PIXELS" in RENDERER
assert "EnergyFlowContrast.irisRamp(Shading.ACTIVE)" in IRIS_GLOW
assert "EnergyFlowContrast.irisRamp(Shading.IDLE)" in IRIS_GLOW
assert "glow = Color;" in GLOW_VERTEX and "Sampler2" not in GLOW_VERTEX
assert "IDLE_GLOW_INTENSITY = 0.8F" in RENDERER
assert "lit ? activeGlowColor(colorIndex) : ARGB.scaleRGB(glowColor(colorIndex), IDLE_GLOW_INTENSITY)" in RENDERER
idle, active = [
    RENDERER.split(f"static int {method}(int color)", 1)[1].split("};", 1)[0]
    for method in ("glowColor", "activeGlowColor")
]
for index, (previous, burning) in enumerate(zip(
        ("FF343E", "F3FCFF", "FFD221", "2DF76A", "24ECFF", "D4864B"),
        ("FF2828", "FFFFFF", "FFEC00", "29FF32", "00E5FF", "E08C48")), start=1):
    assert f"case {index} -> 0xFF{previous};" in idle
    assert f"case {index} -> 0xFF{burning};" in active
for palette, copper in ((idle, "FF6010"), (active, "FF7410")):
    assert f"case TechFurnaceEntity.COPPER_COLOR -> 0xFF{copper};" in palette
assert "default -> 0xFF000000" in idle and "default -> 0xFF000000" in active
assert "if (!state.getValue(TechFurnaceBlock.CORE) || colorIndex == 0) return;" in RENDERER
assert "state.lightCoords" not in RENDERER
assert "ARGB.color(alpha, gray, gray, gray)" in IRIS_GLOW
assert "IrisPipelines.copyPipeline(RenderPipelines.ENTITY_TRANSLUCENT_EMISSIVE, EMISSIVE_PIPELINE)" in IRIS_GLOW
assert "useLightmap" not in IRIS_GLOW
assert ".withDepthWrite(false)" in IRIS_GLOW
blend = (JAVA / "client/IrisChannelBlend.java").read_text()
assert "pipeline == IrisGlowAtlas.EMISSIVE_PIPELINE || pipeline == IrisGlowAtlas.ACTIVE_EMISSIVE_PIPELINE" in blend
assert "IrisGlowAtlas.shadersActive()" in blend
assert "GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA" in blend
assert "IrisPipelines.assignPipeline(ACTIVE_EMISSIVE_PIPELINE, ShaderKey.ENTITIES_EYES)" in IRIS_GLOW
assert "IrisGlowAtlas.renderType(lit)" in RENDERER
assert "frame, face, color" in RENDERER
assert "frame, IrisGlowAtlas.CORNER, color" in RENDERER
assert ".setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT)" in RENDERER.split("private static void drawIrisFace", 1)[1]
for face in range(6):
    positions = [i for i in range(face * 4096, (face + 1) * 4096) if flow_mask[i] == 255]
    shades = [frame[i] for frame in flow_frames for i in positions]
    assert min(shades) == 0 and max(shades) == 255, face

assert "FRAME_PAIRS[state.framePair]" in RENDERER
assert '.withShaderDefine("FLOW_DARK_LUMINANCE", EnergyFlowContrast.DARK_LUMINANCE)' in RENDERER
assert "var hdr = collector.order(1);" in RENDERER
assert "hdr.submitCustomGeometry(poses, IrisGlowAtlas.activeRadiance()" in RENDERER
assert "IrisPipelines.assignPipeline(ACTIVE_RADIANCE_PIPELINE, ShaderKey.ENTITIES_EYES)" in IRIS_GLOW
assert "GL11.GL_SRC_ALPHA, GL11.GL_ONE, GL11.GL_ZERO, GL11.GL_ONE" in blend
assert "if (irisInstalled && IrisGlowAtlas.shadersActive())" in RENDERER
assert "IrisApi.getInstance().isShaderPackInUse()" in IRIS_GLOW
assert "MipmapGenerator.generateMipLevels" in IRIS_GLOW
assert ".withCull(true)" in RENDERER
assert 'event.registerPipeline(TechFurnaceEnergyRenderer.GLOW_PIPELINE)' in CLIENT
assert 'tintIndex != 0 && tintIndex != 1' in CLIENT
assert 'state.getValue(TechFurnaceBlock.CORE) ? state.getValue(TechFurnaceBlock.VISUAL_COLOR) : 0' in CLIENT
assert 'TechFurnaceEnergyRenderer.activeGlowColor(color) : TechFurnaceEnergyRenderer.glowColor(color)' in CLIENT

# Keep the unscaled idle palette consistent with the original core colors.
def glow_colors(source):
    return [tuple(int(value[i:i + 2], 16) for i in (0, 2, 4))
            for value in re.findall(r"case [1-6] -> 0xFF([0-9A-F]{6})", source)]

def hsv(rgb):
    return rgb_to_hsv(*(channel / 255 for channel in rgb))

before, after = glow_colors(BLOCK), glow_colors(idle)
assert len(before) == len(after) == 6
for (h0, s0, v0), (h1, s1, v1) in zip(map(hsv, before), map(hsv, after)):
    assert min(abs(h0 - h1), 1 - abs(h0 - h1)) <= 0.07
    assert s1 >= s0 and v1 >= v0

# Reduce the corner side length by 10% while keeping the 1.0.39 exterior planes.
dimensions = {
    name: float(re.search(rf"\b{name}\s*=\s*([\d.]+)F;", BLOCK).group(1))
    for name in ("CASING_INSET", "CORNER_INSET", "CORNER_SIZE")
}
casing_inset = dimensions["CASING_INSET"]
corner_inset = dimensions["CORNER_INSET"]
corner_size = dimensions["CORNER_SIZE"]
assert casing_inset == 0.75
assert casing_inset - corner_inset == 0.34375
assert abs(corner_size - 0.9 * 3.9375) < 1e-9
light_size = float(re.search(r"CORNER_LIGHT_SIZE = ([\d.]+)F;", RENDERER).group(1))
light_depth = 0.203125
assert abs((light_size / corner_size) ** 2 - 0.15) < 1e-7
assert (corner_size - light_size) / 2 > 1.0
assert corner_inset + light_depth < casing_inset
assert f"CORNER_LIGHT_DEPTH = {light_depth}F;" in RENDERER

# Preserve the light openings and check the mirrored metal geometry.
for model_name in ("tech_furnace_base_animated.json", "tech_furnace_base_neutral_geometry.json",
                   "tech_furnace_base.json"):
    model = json.loads((ASSETS / f"models/block/{model_name}").read_text())
    groups = {i: [] for i in range(8)}
    for element in model["elements"]:
        name = element.get("name", "")
        if name.startswith("vertex126_"):
            groups[int(name.split("_", 2)[1])].append(element)
    assert all(len(groups[i]) == 28 for i in range(8))
    for i in range(8):
        body = next(e for e in groups[i] if e["name"] == f"vertex126_{i}_body")
        far_inset = 16 - corner_inset - corner_size
        expected_min = [far_inset if i & bit else corner_inset for bit in (4, 2, 1)]
        assert all(abs(actual - expected) < 1e-9 for actual, expected in zip(body["from"], expected_min))
        assert all(abs(end - start - corner_size) < 1e-9 for start, end in zip(body["from"], body["to"]))
        assert all(
            body["from"][axis] < 16 - casing_inset and body["to"][axis] > casing_inset
            for axis in range(3)
        ), ("detached corner", model_name, i)
        for detail in groups[i]:
            assert all(
                body["from"][a] <= detail["from"][a] <= detail["to"][a] <= body["to"][a]
                for a in range(3)
            ), ("detail outside corner", model_name, detail["name"])
        caps = {next(iter(e["faces"])): e for e in groups[i] if e["name"].endswith("_cap")}
        animated = model_name == "tech_furnace_base_animated.json"
        backings = {next(iter(e["faces"])): e for e in groups[i] if e["name"].endswith("_backing")}
        assert len(caps) == (0 if animated else 3)
        assert len(backings) == (3 if animated else 0)
        corner_faces = ((4, "west", "east"), (2, "down", "up"), (1, "north", "south"))
        for axis, (bit, near_face, far_face) in enumerate(corner_faces):
            far = bool(i & bit)
            face = far_face if far else near_face
            outer = (body["to"] if far else body["from"])[axis]
            inner = outer - light_depth if far else outer + light_depth
            floor = inner
            surface = backings[face] if animated else caps[face]
            if animated:
                # Keep the dark backing behind the animated face and ahead
                # of the glowing body channels that it needs to occlude.
                floor += -0.015625 if far else 0.015625
                assert surface["faces"][face]["texture"] == "#corner_neutral"
            assert all(abs(surface[bound][axis] - floor) < 1e-8 for bound in ("from", "to"))
            prefix = f"vertex126_{i}_{face}"
            walls = [e for e in groups[i] if e["name"].startswith(prefix + "_wall_")]
            rims = [e for e in groups[i] if e["name"].startswith(prefix + "_rim_")]
            assert len(walls) == len(rims) == 4
            assert all((e["from"][axis], e["to"][axis]) == tuple(sorted((inner, outer))) for e in walls)
            assert all(e["from"][axis] == e["to"][axis] == outer for e in rims)
            tangents = tuple(a for a in range(3) if a != axis)
            for tangent in tangents:
                middle = (body["from"][tangent] + body["to"][tangent]) / 2
                assert abs(surface["from"][tangent] - (middle - light_size / 2)) < 1e-8
                assert abs(surface["to"][tangent] - (middle + light_size / 2)) < 1e-8
                limits = [e["from"][tangent] for e in walls if e["from"][tangent] == e["to"][tangent]]
                assert len(limits) == 2
                assert all(abs(value - expected) < 1e-8 for value, expected in zip(
                    sorted(limits), (middle - light_size / 2, middle + light_size / 2)))
            for panel in model["elements"]:
                if panel["name"].startswith("vertex126_") or face not in panel["faces"]:
                    continue
                plane = panel["to" if far else "from"][axis]
                behind = plane < floor if far else plane > floor
                if not behind:
                    opening = tuple((body["from"][a] + body["to"][a]) / 2 for a in tangents)
                    assert any(
                        min(panel["to"][a], center + light_size / 2)
                        <= max(panel["from"][a], center - light_size / 2)
                        for a, center in zip(tangents, opening)
                    ), ("body hides corner opening", model_name, i, face, panel["name"])
    shell = [e for e in model["elements"] if not e["name"].startswith("vertex126_")]
    assert all(0.63 < value < 15.37 for e in shell for edge in ("from", "to") for value in e[edge])
assert "TechFurnaceBlock.CORNER_INSET" in RENDERER
assert "TechFurnaceBlock.CORNER_SIZE" in RENDERER
assert "TechFurnaceBlock.CASING_INSET" in RENDERER

# The model-space bounds survive all four Y rotations and guarantee clearance
# against both an adjacent full block and another copy of the furnace.
assert json.loads((ASSETS / "models/item/tech_furnace.json").read_text())["parent"] == (
    "fornalhastech:block/tech_furnace_base"
)
directions = {
    "west": (0, "from"), "east": (0, "to"), "down": (1, "from"),
    "up": (1, "to"), "north": (2, "from"), "south": (2, "to"),
}
for model_path in (ASSETS / "models/block").glob("tech_furnace*.json"):
    planes = defaultdict(list)
    model = json.loads(model_path.read_text())
    for e in model.get("elements", []):
        assert "rotation" not in e, (model_path.name, e)
        for x, y, z in product(*zip(e["from"], e["to"])):
            for rotated_x, rotated_z in ((x, z), (16 - z, x), (16 - x, 16 - z), (z, 16 - x)):
                assert all(0 <= value <= 16 for value in (rotated_x, y, rotated_z)), (model_path.name, e)
        for face in e["faces"]:
            axis, edge = directions[face]
            u, v = [i for i in range(3) if i != axis]
            planes[face, e[edge][axis]].append((e["from"][u], e["from"][v], e["to"][u], e["to"][v]))
    for plane, rectangles in planes.items():
        for (left, bottom, right, top), (x0, y0, x1, y1) in combinations(rectangles, 2):
            assert min(right, x1) <= max(left, x0) or min(top, y1) <= max(bottom, y0), (
                "coplanar faces", model_path.name, plane
            )

# Light emission follows VISUAL_COLOR, not CORE; state changes are synchronized
# with setBlock flags 3 and the selection is persisted in the block entity NBT.
assert re.search(r"FurnaceLightLevel\.get\(\s*\w+\.getValue\(TechFurnaceBlock\.VISUAL_COLOR\)", BLOCKS)
assert "public static int get(int visualColor, boolean burning)" in LIGHT
assert "if (!burning) return 0;" in LIGHT
assert "return visualColor > 0 ? 15 : 10;" in LIGHT
assert "level.getChunkSource().getLightEngine().checkBlock(pos)" in ENTITY
assert "TechFurnaceBlock.VISUAL_COLOR, furnace.effectiveVisualColor()" in ENTITY
assert "TechFurnaceBlock.VISUAL_COLOR, effectiveVisualColor()" in ENTITY
assert "level.setBlock(worldPosition, next, 3)" in ENTITY
assert 'output.putInt("Color", color)' in ENTITY and 'input.getIntOr("Color", 0)' in ENTITY
assert "color = value" in ENTITY and "effectiveVisualColor()" in ENTITY
assert "int budget = FuelWork.speedMultiplier(coreTier()) * FuelWork.WORK_PER_TICK" in ENTITY

# Empty appearance is pure black, bypasses emissive overlays and emits no redstone dust.
assert "default -> 0xFF000000" in BLOCK
assert "visualColor == 0 || !(state.getValue(COOKING) || state.getValue(GENERATING))" in BLOCK
assert "!state.getValue(TechFurnaceBlock.CORE) || colorIndex == 0) return" in RENDERER
assert "default -> 0xFF000000" in RENDERER
assert sha(ASSETS / "textures/block/corner_neutral.png") == "abc58d5127d7cdf313beb9ec8ee839860a9c6bfbc48c8b8eb6a3f7d8bb63de6f"

# Match the black–graphite–black border on the inside of the channel.
vertical_faces = ("north", "south", "east", "west")
upright_rows = range(15, 49)
upright_silver = {(x, y) for y in upright_rows for x in (*range(1, 4), *range(60, 63))}
upright_outline = {(x, y) for y in upright_rows for x in (4, 59)}
upright_pixels_to_check = upright_silver | upright_outline
previous_silver = {(x, y) for y in upright_rows for x in (*range(1, 5), *range(59, 63))}
restored_border = {(x, y) for y in range(14, 50) for x in (*range(1, 6), *range(58, 63))}
restored_border.update((y + 2, y) for y in range(11, 28))
restored_border.update((y - 5, y) for y in range(19, 35))
restored_border -= previous_silver
restored_border_hashes = {
    "east": "14a3197a0a9ed8b8efcb7971339d70943fc0495583a40b3ac399be095b80caa7",
    "west": "8af51443566dfcb39af6d30b293855f366d21453b7ea625254af3fc8fe0bd87e",
}
upright_pixels = {}
preserved_vertical_pixels = bytearray()
protected_face_hashes = {
    "north": "870e8082894fb49d5c07210b8cca7613571de7c317e4c5d99d49f061b18b8e64",
    "south": "fef396ab0ce9ffff1c8c146c19066064655da4f14d96a9cb0e3dcc4d3b406af9",
    "east": "922b8f463232ec85cf048ccb3534b69a83000317601b1e9bf539ea7473e1c1a1",
    "west": "ee77aae8fcc82997e1973b12e0d93d36d7d2643d3713aaf134ce6c0ca74351ef",
    "up": "2897210394e26d95fbdc56e6c035bb944501e60924d87dcfbf316bafe66966cd",
    "down": "89a81bf2e9323594d762bd0e91970c9dcd2599941906d61e3cac61b861cf0c71",
}
for face, expected in protected_face_hashes.items():
    base_size, base_pixels = rgba_png(ASSETS / f"textures/block/tech_base_flat_{face}.png")
    mask_size, mask_pixels = rgba_png(ASSETS / f"textures/block/tech_base_flat_{face}_emissive.png")
    assert base_size == mask_size == (64, 64)
    if face in restored_border_hashes:
        indices = [y * 64 + (x if face == "east" else 63 - x) for x, y in sorted(restored_border)]
        dark_pixels = bytes(channel for i in indices for channel in base_pixels[i])
        assert hashlib.sha256(dark_pixels).hexdigest() == restored_border_hashes[face], face
    if face in vertical_faces:
        for y in upright_rows:
            for black, graphite, inner, glow in ((4, 5, 6, 7), (59, 58, 57, 56)):
                assert all(base_pixels[y * 64 + x] == (0, 0, 0, 255) for x in (black, inner))
                assert 16 <= min(base_pixels[y * 64 + graphite][:3]) <= max(base_pixels[y * 64 + graphite][:3]) <= 58
                assert all(mask_pixels[y * 64 + x][3] == 0 for x in (black, graphite, inner))
                assert mask_pixels[y * 64 + glow][3] == 255
    protected = bytearray()
    plate_tones = set()
    for i, (rgba, mask) in enumerate(zip(base_pixels, mask_pixels)):
        rgb = rgba[:3]
        y, x = divmod(i, 64)
        if face in vertical_faces:
            affected = (x, y) in upright_outline or (face in ("north", "south") and (x, y) in upright_silver)
            if not affected:
                preserved_vertical_pixels.extend(rgba)
        if face == "west":
            x = 63 - x
        if face in vertical_faces and (x, y) in upright_pixels_to_check:
            assert rgba[3] == 255 and mask[3] == 0
            if (x, y) in upright_silver:
                assert min(rgb) >= 150
                upright_pixels[face, x, y] = rgba
            protected.extend(b"\0" * 4)
            continue
        dark_panel = (rgba[3] == 255 and mask[3] == 0
                      and 16 <= min(rgb) <= max(rgb) <= 58 and max(rgb) - min(rgb) <= 8)
        if dark_panel:
            protected.extend(b"\0" * 4)
            plate_tones.add(rgb)
        else:
            protected.extend(rgba)
    assert hashlib.sha256(protected).hexdigest() == expected, ("protected face pixels", face)
    assert len(plate_tones) >= 20, ("flat dark plate", face)
assert hashlib.sha256(preserved_vertical_pixels).hexdigest() == "89a81b34b7913ab906537505a8929cf471f5eaf86190c5ffa0d3c39e12798eb8"
assert all(upright_pixels["east", x, y] == upright_pixels["west", x, y] for x, y in upright_silver)
assert all(upright_pixels[face, x, y] == upright_pixels[face, 63 - x, y]
           for face in ("north", "south") for x, y in upright_silver)

# The empty appearance uses neutral copies on the five colorable faces only.
# Each copy preserves all non-emissive pixels, while every emissive-mask pixel
# is absolute black. Colored models continue to reference the approved bases.
neutral_model = json.loads((ASSETS / "models/block/tech_furnace_base_neutral.json").read_text())
neutral_geometry = json.loads((ASSETS / "models/block/tech_furnace_base_neutral_geometry.json").read_text())
colored_model = json.loads((ASSETS / "models/block/tech_furnace_base.json").read_text())
animated_model = json.loads((ASSETS / "models/block/tech_furnace_base_animated.json").read_text())
assert not any(element.get("light_emission") for element in animated_model["elements"])
assert not any(face["texture"].endswith("_emissive") or face["texture"] == "#corner_light"
               for element in animated_model["elements"] for face in element["faces"].values())
recess = float(re.search(r"float D = ([\d.]+)F / 16\.0F", RENDERER).group(1))
near_glow = casing_inset + (16 - 2 * casing_inset) * recess / 16
for row, face in enumerate(("north", "south", "west", "east", "up")):
    base_path = ASSETS / f"textures/block/tech_base_flat_{face}.png"
    mask_path = ASSETS / f"textures/block/tech_base_flat_{face}_emissive.png"
    neutral_path = ASSETS / f"textures/block/tech_base_flat_{face}_neutral.png"
    base_size, base_pixels = rgba_png(base_path)
    mask_size, mask_pixels = rgba_png(mask_path)
    neutral_size, neutral_pixels = rgba_png(neutral_path)
    assert neutral_model["textures"][face] == f"fornalhastech:block/tech_base_flat_{face}_neutral"
    assert colored_model["textures"][face] == f"fornalhastech:block/tech_base_flat_{face}"
    assert animated_model["textures"][face] == f"fornalhastech:block/tech_base_flat_{face}"
    assert base_size == mask_size == neutral_size == (64, 64)
    start = row * 64 * 64
    assert flow_mask[start:start + 64 * 64] == bytes(pixel[3] for pixel in mask_pixels)
    # The live renderer fills the original openings in the baked metal. No
    # second emissive element occupies those openings in the animated model.
    expected_pixels = set()
    axis, bound = directions[face]
    plane = near_glow if bound == "from" else 16 - near_glow
    for element in colored_model["elements"]:
        quad = element["faces"].get(face)
        if not quad or quad["texture"] != f"#{face}_emissive":
            continue
        assert abs(element[bound][axis] - plane) < 1e-8
        u0, v0, u1, v1 = (round(uv * 4) for uv in quad["uv"])
        expected_pixels.update(y * 64 + x for x in range(u0, u1) for y in range(v0, v1))
    assert expected_pixels == {i for i, pixel in enumerate(mask_pixels) if pixel[3]}
    for base_pixel, mask_pixel, neutral_pixel in zip(base_pixels, mask_pixels, neutral_pixels):
        if mask_pixel[3] > 0:
            assert neutral_pixel[:3] == (0, 0, 0) and neutral_pixel[3] == base_pixel[3]
        else:
            assert neutral_pixel == base_pixel
down_size, down_mask = rgba_png(ASSETS / "textures/block/tech_base_flat_down_emissive.png")
assert down_size == (64, 64) and all(pixel[3] == 0 for pixel in down_mask)
assert neutral_geometry["textures"]["down"] == "fornalhastech:block/tech_base_flat_down"

blockstates = json.loads((ASSETS / "blockstates/tech_furnace.json").read_text())["variants"]
for facing in ("north", "east", "south", "west"):
    for lit in ("false", "true"):
        for core in ("false", "true"):
            for cooking in ("false", "true"):
                key = f"facing={facing},lit={lit},core={core},cooking={cooking},mode=0,visual_color=0"
                assert blockstates[key]["model"] == "fornalhastech:block/tech_furnace_base_neutral"
                for color in range(1, 8):
                    key = f"facing={facing},lit={lit},core={core},cooking={cooking},mode=0,visual_color={color}"
                    assert blockstates[key]["model"] == "fornalhastech:block/tech_furnace_base_animated"

# Front flames and the shared top dust retain their original parameters.
assert "ParticleTypes.SMOKE" not in BLOCK and "ParticleTypes.FLAME" not in BLOCK
assert "ModParticles.TECH_FLAME.get()" in BLOCK
assert BLOCK.count("level.addParticle(particle, x, y, z,") == 1
assert "new DustParticleOptions(color, 0.55F)" in BLOCK
assert "random.nextFloat() >= 0.7875F" in BLOCK
assert "FlameParticle.Provider" in PROVIDER and "particle.scale(0.75F)" in PROVIDER
assert "event.registerSpriteSet(ModParticles.TECH_FLAME.get(), TechFlameParticleProvider::new)" in CLIENT
assert "ModParticles.TYPES.register(bus)" in (JAVA / "FornalhasTech.java").read_text()
assert json.loads((ASSETS / "particles/tech_flame.json").read_text()) == {"textures": ["minecraft:flame"]}

# The P control uses only neutral grayscale edges; other colored option frames remain separate.
assert "neutralFrame(graphics,left+RETURN_X" in CUSTOM_GUI
assert "int textureX = copper ? 12 : 12 + color * 23;" in CUSTOM_GUI
assert "x, top+41, textureX, 41, 18, 18, 176, 89" in CUSTOM_GUI
assert "menu.getAccentColor()" not in CUSTOM_GUI
for color in ("0xFF101010", "0xFFF0F0F0", "0xFFB8B8B8", "0xFF555555", "0xFF777777"):
    assert color in CUSTOM_GUI

# Keep the five-panel flame overlay and its orientation-independent resource sheets unchanged.
fire_hashes = {
    0: "53b722d0ae2ce58321b14cabf715b6b8cb560817ee972836f68aee8253e072a3",
    1: "cd54c5e2962a19463b9073e851df3b756d59ffa2f7d3145d4ed1f1709404ee73",
    2: "1b8823375b333d72df73f51ac479da26e4144a4a4efc728e35efc3c7860ec400",
    3: "d29679d02aabbcef496eadd12891e65d5313980f66a4a2d56f6ce890fe1557e4",
    4: "38eba50308697c2e11a391c3d186b447b8afb45bbcae591affd4b151419180f7",
}
for i, expected in fire_hashes.items():
    assert sha(ASSETS / f"textures/block/fire_panel_{i}.png") == expected
assert "FIRE_PASSES = new RenderType[5]" in RENDERER

# Keep the colored frames in the background, before the inherited slot and
# carried-item rendering. The foreground only schedules the tooltip.
screen = (JAVA / "client/TechFurnaceScreen.java").read_text()
background = screen.split("protected void renderBg(", 1)[1].split("private void sprite(", 1)[0]
assert background.index("else nativeSlot(") < background.index("frame(graphics, slot.x - 1, slot.y - 1, 18, 18, COLORS[selected]);")
render = screen.split("void render(GuiGraphics", 1)[1].split("void renderBackground(", 1)[0]
assert render.index("super.render(") < render.index("renderTooltip(")

layout = (JAVA / "menu/TechFurnaceLayout.java").read_text()
pixels = {name: int(value) for name, value in re.findall(r"(\w+) = (\d+)", layout)}
assert pixels["INPUT_X"] + 8 + pixels["CHARGE_X"] + 8 == pixels["WIDTH"]
assert pixels["GENERATOR_ARROW_X"] + 12 == pixels["WIDTH"] // 2
assert 58 < pixels["GENERATOR_SLOT_Y"] < pixels["FUEL_Y"]
assert pixels["ENERGY_BAR_HEIGHT"] >= 2 * (2 + 1) + 9 + 1  # Two borders, padding, font and shadow.
assert (pixels["GENERATOR_SLOT_Y"] + 17 < pixels["ENERGY_BAR_Y"]
        < pixels["ENERGY_BAR_Y"] + pixels["ENERGY_BAR_HEIGHT"]
        < pixels["ENERGY_LABEL_Y"] < pixels["ENERGY_LABEL_Y"] + 9
        < pixels["INVENTORY_TITLE_Y"] < pixels["INVENTORY_Y"])

assert pixels["SLOT_STEP"] - pixels["SLOT_FRAME"] == 2
assert "container.fornalhastech.storage.input" not in screen
assert "container.fornalhastech.storage.output" not in screen
indicator_size, indicator_pixels = rgba_png(ASSETS / "textures/gui/furnace_indicators.png")
for u, v in ((79, 34), (176, 14)):
    columns = [x for x in range(24) if any(
        indicator_pixels[(v + y) * indicator_size[0] + u + x][3] for y in range(16))]
    assert min(columns) == 1 and max(columns) == 22
    assert pixels["ARROW_TRANSPARENT_EDGE"] == min(columns)
    assert pixels["ARROW_VISIBLE_WIDTH"] == max(columns) - min(columns) + 1

# Only held display contexts opt into the 3D model.
hands = {"firstperson_righthand", "firstperson_lefthand", "thirdperson_righthand", "thirdperson_lefthand"}
item_models = ASSETS / "models/item"
item_textures = ASSETS / "textures/item"
core_sprites = {
    "base": "f301e1084a58dee56688143b9a425903c0f6caae805b23c8a0bb167044435b39",
    "iron": "f9d28561d856f60052d5142b263c7fa07a461596f2e8b2666cacccf4eb254218",
    "gold": "dcb134a754e703f5e0d5e70fda8dea8e66442597729c0743e1c83bc358cff169",
    "emerald": "cf972af6ba2337be37ee4a692472d16ce8814f551658ec7720f46266cfeba35e",
    "diamond": "225d5e64037dfaae5bcac8ff76c040bc315b94b2717d2b9fe0dc6e9ca6d2f21e",
    "netherite": "31ca68d1febf5ea02d03f23266b69d24bf9dbe2ec59a085ddcc5479e6dc26f6b",
}
core_sprites["copper"] = "ebd58baab385282e08be1928abe0157fe40cdda8d1df3c9543825658910a5394"
assert core_sprites["copper"] != core_sprites["base"]
for tier, digest in core_sprites.items():
    name = f"core_{tier}"
    assert sha(item_textures / f"{name}.png") == digest
    assert png_info(item_textures / f"{name}_shell.png") == (64, 64, 8, 2)
    definition = json.loads((ASSETS / "items" / f"{name}.json").read_text())["model"]
    assert definition["type"] == "minecraft:select" and definition["property"] == "minecraft:display_context"
    (held_case,) = definition["cases"]
    assert set(held_case["when"]) == hands
    assert held_case["model"] == {"type": "minecraft:model", "model": f"fornalhastech:item/{name}_held"}
    assert definition["fallback"] == {"type": "minecraft:model", "model": f"fornalhastech:item/{name}"}
    sprite = json.loads((item_models / f"{name}.json").read_text())
    assert sprite == {"parent": "minecraft:item/generated", "textures": {"layer0": f"fornalhastech:item/{name}"}}
    shell = json.loads((item_models / f"{name}_held.json").read_text())
    assert shell["parent"] == "fornalhastech:item/core_sphere"
    assert shell["textures"]["shell"] == f"fornalhastech:item/{name}_shell"

# The shell is the closed surface of a centered, symmetric voxel sphere.
core = json.loads((item_models / "core_sphere.json").read_text())
assert set(core["display"]) == hands
directions = {"west": (0, -1), "east": (0, 1), "down": (1, -1), "up": (1, 1), "north": (2, -1), "south": (2, 1)}
assert len(core["elements"]) < 160
surface = set()
for element in core["elements"]:
    ((face, quad),) = element["faces"].items()
    axis, sign = directions[face]
    assert all(3 <= x <= 13 for x in element["from"] + element["to"])
    start, end = ([round((x - 3) * 9 / 10) for x in element[key]] for key in ("from", "to"))
    assert start[axis] == end[axis]
    assert quad["texture"] == "#shell" and all(0 <= u <= 16 for u in quad["uv"])
    start[axis] -= sign > 0
    end[axis] = start[axis] + 1
    tiles = {(face, x, y, z) for x in range(start[0], end[0]) for y in range(start[1], end[1])
             for z in range(start[2], end[2])}
    assert tiles and surface.isdisjoint(tiles), ("duplicate core faces", element)
    surface.update(tiles)
voxels = {(x, y, z) for x in range(9) for y in range(9) for z in range(9)
          if (x - 4)**2 + (y - 4)**2 + (z - 4)**2 <= 19}
assert surface == {(face, *pos) for pos in voxels for face, (axis, sign) in directions.items()
                   if tuple(value + (sign if i == axis else 0) for i, value in enumerate(pos)) not in voxels}
modules = []
for name in ("module_blast_furnace", "module_smoker"):
    size, sprite = rgba_png(item_textures / f"{name}.png")
    assert size == (16, 16)
    for y in range(16):
        for x in range(16):
            pixel = sprite[y * 16 + x]
            assert pixel == sprite[y * 16 + 15 - x], (name, x, y)
            if x in (0, 15) or y in (0, 15):
                assert pixel[3] == 0
            elif x in range(3, 13) and y in range(3, 13):
                assert pixel[3] == 255
    modules.append(sprite)
for y in range(16):
    for x in range(16):
        if x not in range(3, 13) or y not in range(3, 13):
            assert modules[0][y * 16 + x] == modules[1][y * 16 + x]
assert modules[0] != modules[1]
# Specializations inherit the full shell and swap only the north artwork.
models = ASSETS / "models/block"
variants = json.loads((ASSETS / "blockstates/tech_furnace.json").read_text())["variants"]
for number, mode in ((1, "blast"), (2, "smoker")):
    for suffix, parent in (("", "animated"), ("_neutral", "neutral")):
        model = json.loads((models / f"tech_furnace_{mode}{suffix}.json").read_text())
        assert model == {"parent": f"fornalhastech:block/tech_furnace_base_{parent}",
                         "textures": {"north": f"fornalhastech:block/tech_front_{mode}{suffix}"}}
        size, front = rgba_png(ASSETS / f"textures/block/tech_front_{mode}{suffix}.png")
        _, base = rgba_png(ASSETS / f"textures/block/tech_base_flat_north{suffix}.png")
        _, mask = rgba_png(ASSETS / "textures/block/tech_base_flat_north_emissive.png")
        changed = [i for i, pixel in enumerate(front) if pixel != base[i]]
        assert size == (64, 64) and changed
        assert all(18 <= i % 64 <= 45 and 11 <= i // 64 <= 23 and mask[i][3] == 0 for i in changed)
    expected = f"fornalhastech:block/tech_furnace_{mode}"
    for key, variant in variants.items():
        if f",mode={number}," in key:
            suffix = "_neutral" if key.endswith("visual_color=0") else ""
            assert variant["model"] == expected + suffix

lang = json.loads((ASSETS / "lang/pt_br.json").read_text())
size, frame = rgba_png(item_textures / "upgrade_frame.png")
assert size == (32, 32)
assert all(r == g == b for r, g, b, a in frame if a)
for y, x in product(range(32), repeat=2):
    assert frame[y * 32 + x][3] == (0 if 4 <= x < 28 and 4 <= y < 28 else 255)

size, generator_frame = rgba_png(item_textures / "upgrade_generator_frame.png")
assert size == (32, 32)
bars = {11, 12, 19, 20}
grille = {y * 32 + x for x, y in product(range(4, 28), repeat=2) if x in bars or y in bars}
assert len(grille) == 176
for index, pixel in enumerate(generator_frame):
    if index not in grille:
        assert pixel == frame[index]
        continue
    x, y = index % 32, index // 32
    r, g, b, a = pixel
    assert r == g == b and a == 255
    assert pixel == generator_frame[y * 32 + 31 - x] == generator_frame[(31 - y) * 32 + x]
assert len({generator_frame[index] for index in grille}) == 2

center_bounds = {"fuel": (7, 7, 25, 25), "mineral": (7, 8, 25, 24), "generator": (4, 4, 28, 28),
                 "storage": (7, 7, 25, 25)}
tints = {"copper": 0xE59B70, "iron": 0xF2F3F6, "gold": 0xFFCC53, "emerald": 0x5BD481, "diamond": 0x66DEEE, "netherite": 0x82746D}
for category, bounds in center_bounds.items():
    size, center = rgba_png(item_textures / f"upgrade_center_{category}.png")
    assert size == (32, 32) and all(alpha in (0, 255) for _, _, _, alpha in center)
    opaque = [(i % 32, i // 32) for i, pixel in enumerate(center) if pixel[3]]
    xs, ys = zip(*opaque)
    assert (min(xs), min(ys), max(xs) + 1, max(ys) + 1) == bounds
    if category == "generator":
        assert {y * 32 + x for x, y in opaque} == {
            y * 32 + x for x, y in product(range(4, 28), repeat=2)
        } - grille
    else:
        frame_size, backed_frame = rgba_png(item_textures / f"upgrade_{category}_frame.png")
        assert frame_size == size
        for y, x in product(range(32), repeat=2):
            i = y * 32 + x
            expected = (105, 105, 105, 255) if 4 <= x < 28 and 4 <= y < 28 and center[i][3] == 0 else frame[i]
            assert backed_frame[i] == expected
            assert backed_frame[i][3] + center[i][3] == 255
    for tier, tint in tints.items():
        identifier = f"upgrade_{category}_{tier}"
        model = json.loads((ASSETS / f"models/item/{identifier}.json").read_text())
        assert model == {"parent": "minecraft:item/generated",
                         "textures": {"layer0": f"fornalhastech:item/upgrade_{category}_frame",
                                      "layer1": f"fornalhastech:item/upgrade_center_{category}"}}
        item = json.loads((ASSETS / f"items/{identifier}.json").read_text())["model"]
        assert item["model"] == f"fornalhastech:item/{identifier}"
        assert item["tints"] == [{"type": "minecraft:constant", "value": tint},
                                  {"type": "minecraft:constant", "value": 0xFFFFFF}]
        assert not (item_textures / f"{identifier}.png").exists()
        assert f"item.fornalhastech.{identifier}" in lang
        assert f"tooltip.fornalhastech.upgrade.{category}" in lang
print("Checks passed: furnace geometry, emissions, animation, specialization fronts and upgrade assets.")
