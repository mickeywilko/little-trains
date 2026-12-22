"""Builds every generated asset: 3D models (Java), their textures, item icons and sounds.

Run from the project root:  python tools/make_assets.py
Coordinates are in pixels (16 = one block): x = right, y = up from the rail, z = forward from the centre.
Material swatches in tools/art/ were generated with fal (Nano Banana 3), and the whistles with ElevenLabs.
"""
import json, math, subprocess, tempfile
from pathlib import Path
import numpy as np
from PIL import Image

ROOT = Path(__file__).resolve().parent.parent
ASSETS = ROOT / "src/main/resources/assets/narrowgauge"
MODELS = ROOT / "src/client/java/net/narrowgauge/client/model"
SHEET, SCALE = 256, 2  # model texture units, and image pixels per unit

NAMES = ["green", "black", "steel", "brass", "red", "cream", "oak", "planks",
         "copper", "coal", "fire", "leather", "roof", "iron", "rubber", "maroon"]
_sheet = Image.open(ROOT / "tools/art/materials.png").convert("RGB").resize((128, 128), Image.BOX)
MATERIAL = {}
for i, n in enumerate(NAMES):
    x, y = i % 4 * 32, i // 4 * 32
    tile = np.asarray(_sheet.crop((x, y, x + 32, y + 32))).astype(float)
    if n not in ("cream", "oak", "planks", "coal", "fire", "leather", "maroon"):
        tile = tile[4:28, 4:28]  # drop the bevelled swatch edge
    MATERIAL[n] = tile

# Flat colours for lamps, which also get their own full-brightness texture.
LAMPS = {"headlamp": (255, 232, 168), "taillamp": (214, 30, 24)}
for n, rgb in LAMPS.items():
    MATERIAL[n] = np.full((32, 32, 3), rgb, float)

GAP = 9.6  # between coupled vehicles; Locomotive.COUPLING in pixels

# Keep in step with CarriageColour.java.
COLOURS = {"maroon": (92, 26, 32), "scarlet": (138, 44, 38), "orange": (148, 90, 48), "mustard": (178, 148, 86), "green": (54, 82, 54),
           "teal": (50, 90, 88), "sky": (108, 134, 150), "navy": (40, 52, 82), "purple": (82, 56, 82), "pink": (156, 110, 110)}
# Keep in step with LocomotiveColour.java.
LIVERIES = {"green": (28, 70, 46), "crimson": (122, 24, 30), "blue": (30, 62, 122), "black": (36, 37, 41)}


def mix_livery(rgb):
    """Colours the engine: smooth paint over a little metal grain."""
    steel = MATERIAL["steel"]
    MATERIAL["livery"] = np.array(rgb, float) + (steel - steel.mean((0, 1))) * 0.5


def mix_paint(rgb):
    """Colours the panels of coaches and the boards of wagons, keeping the grain."""
    for name, source, contrast in (("paint", "maroon", 1), ("paintwood", "planks", .8)):
        light = MATERIAL[source].mean(2, keepdims=True)
        MATERIAL[name] = (1 + (light / light.mean() - 1) * contrast) * np.array(rgb, float)


class Box:
    def __init__(self, mat, x0, y0, z0, x1, y1, z1, line=None, grow=0.0, faces=None):
        self.mat, self.line, self.grow, self.faces = mat, line, grow, faces or {}
        self.lo, self.size = (x0, y0, z0), (x1 - x0, y1 - y0, z1 - z0)
        assert min(self.size) > 0, (mat, self.lo, self.size)
        self.uv = None


class Part:
    """A group of boxes turning about a pivot. Box coordinates are relative to the pivot."""
    def __init__(self, name, pivot=(0, 0, 0), xrot=0.0):
        self.name, self.pivot, self.xrot, self.boxes, self.children = name, pivot, xrot, [], []

    def box(self, *a, **k):
        self.boxes.append(Box(*a, **k))
        return self

    def all(self):
        yield self
        for c in self.children:
            yield from c.all()


def wheelset(name, z, radius, half_gauge, tyre="steel", hub="red"):
    """Octagonal wheels made of four crossed slabs, plus the axle."""
    wheel = Part(name, (0, radius, z))
    side = 2 * radius * math.tan(math.pi / 8)
    for k in range(4):
        spoke = Part(f"{name}_{k}", (0, 0, 0), k * math.pi / 4)
        for s in (-1, 1):
            a, b = sorted((s * half_gauge, s * (half_gauge + 1)))
            spoke.box(tyre, a, -radius, -side / 2, b, radius, side / 2, grow=-0.05 * k)
        wheel.children.append(spoke)
    hr = radius * 0.5
    for s in (-1, 1):
        a, b = sorted((s * (half_gauge + 0.5), s * (half_gauge + 1.25)))
        wheel.box(hub, a, -hr, -hr, b, hr, hr)
    wheel.box("black", -half_gauge, -0.5, -0.5, half_gauge, 0.5, 0.5)
    return wheel


def barrel(p, mat, r, cy, z0, z1, **k):
    """Rounded boiler: three overlapping slabs."""
    p.box(mat, -r, cy - r * .55, z0, r, cy + r * .55, z1, **k)
    p.box(mat, -r * .55, cy - r, z0, r * .55, cy + r, z1, **k)
    p.box(mat, -r * .82, cy - r * .82, z0, r * .82, cy + r * .82, z1, **k)


def buffers(p, y, zend):
    for s in (-1, 1):
        z0, z1 = sorted((s * zend, s * (zend + 1.5)))
        p.box("black", -1.5, y - 1, z0, 1.5, y + 1, z1)


def locomotive():
    b = Part("body")
    # frames and running plate
    b.box("black", -5, 3, -16, 5, 7, 16)
    b.box("black", -9, 7, -17, 9, 8, 17)
    b.box("red", -9, 4, 17, 9, 8, 18, line="brass")
    b.box("red", -9, 4, -18, 9, 8, -17, line="brass")
    buffers(b, 5.5, 18)
    # boiler, smokebox, chimney
    barrel(b, "livery", 5, 14, -4, 9)
    barrel(b, "brass", 5.2, 14, 3, 4)
    barrel(b, "brass", 5.2, 14, 8.5, 9.5)
    barrel(b, "black", 5.3, 14, 9.5, 16)
    b.box("black", -3.5, 10.5, 16, 3.5, 17.5, 16.7)
    b.box("steel", -.5, 11.5, 16.7, .5, 16.5, 17.2)
    b.box("steel", -2.5, 13.5, 16.7, 2.5, 14.5, 17.1)
    b.box("black", -4, 8, 10, 4, 9.5, 16)
    b.box("black", -1.5, 19, 11.5, 1.5, 25.5, 14.5)
    b.box("black", -2.5, 19, 10.5, 2.5, 20, 15.5)
    b.box("brass", -2.2, 25, 10.8, 2.2, 26.8, 15.2)
    # headlamp
    b.box("black", -1, 17.5, 15.8, 1, 19.6, 16.8)
    b.box("brass", -1.7, 19.4, 15.6, 1.7, 22.8, 17.4)
    b.box("headlamp", -1, 20.1, 17.4, 1, 22.1, 17.8)
    b.box("brass", -.8, 22.8, 16, .8, 23.5, 17)
    # dome, safety valve, whistle
    b.box("brass", -2.5, 18.5, 3.5, 2.5, 22, 8.5)
    b.box("brass", -1.8, 22, 4.2, 1.8, 23.2, 7.8)
    b.box("copper", -.7, 18.5, -1, .7, 22.5, .4)
    b.box("brass", 1.5, 18.5, -1.5, 2.3, 23.5, -.7)
    # side tanks
    for s in (-1, 1):
        x0, x1 = sorted((s * 4.6, s * 9))
        b.box("livery", x0, 8, -4, x1, 16, 8, line="brass")
        x0, x1 = sorted((s * 6, s * 8))
        b.box("brass", x0, 16, 4, x1, 17, 6)
        # cylinders
        x0, x1 = sorted((s * 6.2, s * 9.6))
        b.box("livery", x0, 3, 10, x1, 7, 15.5, line="brass")
        # handrail
        x0, x1 = sorted((s * 5.4, s * 6))
        b.box("brass", x0, 17, 0, x1, 17.6, 15)
        # cab side sheet, pillars and step
        x0, x1 = sorted((s * 8, s * 9))
        b.box("livery", x0, 8, -16, x1, 17, -4, line="brass")
        b.box("livery", x0, 17, -5.5, x1, 33, -4)
        b.box("livery", x0, 17, -16, x1, 33, -14.5)
        b.box("brass", x0 + s * .15, 17, -14.5, x1 + s * .15, 17.7, -5.5)
        b.box("steel", x0, 2.5, -9, x1 + (s > 0), 3.5, -5)
    # cab front with one wide window; keep it clear, the driver looks through here
    b.box("livery", -8, 8, -4.6, 8, 21, -4)
    b.box("livery", -8, 31, -4.6, 8, 33, -4)
    # backhead: firedoor and gauges
    b.box("black", -5, 8, -6, 5, 18, -4.6)
    b.box("fire", -2, 9.5, -6.3, 2, 12.5, -5.9)
    b.box("brass", -3.5, 14.5, -6.5, -1.5, 16.5, -5.9, faces={"back": "cream"})
    b.box("brass", 1.5, 14.5, -6.5, 3.5, 16.5, -5.9, faces={"back": "cream"})
    b.box("copper", -.4, 13, -7, .4, 17.5, -5.9)
    # driver's seat, bunker with coal
    b.box("oak", -5, 8, -13, 5, 10, -7)
    b.box("leather", -5, 10, -13, 5, 11.2, -7)
    b.box("livery", -8, 8, -16, 8, 17, -14.5, line="brass")
    b.box("coal", -8, 13, -14.5, 8, 16, -13.2)
    # roof
    b.box("roof", -10, 33, -17.5, 10, 34, -2.5)
    b.box("roof", -8, 34, -17.5, 8, 35, -2.5)
    b.box("roof", -5, 35, -17.5, 5, 35.7, -2.5)
    wheels = [wheelset(f"wheel_{i}", z, 3.5, 6, hub="red") for i, z in enumerate((7.5, 0, -7.5))]
    rods = Part("rods", (0, 3.5, 0))
    for s in (-1, 1):
        x0, x1 = sorted((s * 7.4, s * 8))
        rods.box("iron", x0, -.6, -8.5, x1, .6, 8.5)
        rods.box("iron", x0 + s * .2, -.4, 7.5, x1 + s * .2, .4, 13)
    return [b, rods] + wheels


def underframe(b):
    b.box("black", -5, 4, -14, 5, 6, 14)
    b.box("black", -8.5, 6, -16, 8.5, 7.5, 16)
    buffers(b, 6, 16)
    for z in (-8.8, 8.8):
        for s in (-1, 1):
            x0, x1 = sorted((s * 7.2, s * 8.2))
            b.box("steel", x0, 2, z - 1.5, x1, 6, z + 1.5)
    return [wheelset(f"wheel_{i}", z, 3, 6, hub="iron") for i, z in enumerate((8.8, -8.8))]


def tail_lamps(b, x, y):
    """Two small red lamps on the back end."""
    for s in (-1, 1):
        b.box("black", s * x - 1.4, y - 1.4, -16.8, s * x + 1.4, y + 1.4, -16)
        b.box("taillamp", s * x - 1, y - 1, -17.6, s * x + 1, y + 1, -16.8)


def coupling():
    """Drawbar and safety chains across the gap to the vehicle ahead, shown when coupled."""
    p = Part("coupling")
    end, middle = 16 + GAP, 16 + GAP / 2
    p.box("steel", -1, 4.6, 15, 1, 6.2, end + 1)
    p.box("brass", -1.6, 4.2, middle - .8, 1.6, 6.6, middle + .8)
    p.box("iron", -.5, 6.6, middle - .4, .5, 7.8, middle + .4)
    links = 7
    for s in (-1, 1):
        x = s * 7.4
        for i in range(links):
            t = i / (links - 1)
            y, z = 6.6 - 2.2 * (1 - (2 * t - 1) ** 2), 15.8 + (GAP + .4) * t
            w, h = (1, .5) if i % 2 else (.5, 1)
            p.box("brass", x - w, y - h, z - 1.1, x + w, y + h, z + 1.1)
    return p


def coach():
    b = Part("body")
    wheels = underframe(b)
    b.box("oak", -9.5, 7.5, -16, 9.5, 8.5, 16)
    for s in (-1, 1):
        z0, z1 = sorted((s * 15, s * 16))
        b.box("paint", -9.5, 8.5, z0, 9.5, 17, z1, line="cream")
        b.box("cream", -9.7, 17, z0 - .1, 9.7, 18, z1 + .1)
        # half-height side panels, leaving a doorway to each bench
        x0, x1 = sorted((s * 8.7, s * 9.6))
        for a, c in ((-15, -11), (-2.5, 3.5), (11, 15)):
            b.box("paint", x0, 8.5, a, x1, 16, c, line="cream")
        for z in (-15.9, -.4, 14.9):
            b.box("cream", x0, 16, z, x1, 33, z + 1)
        b.box("cream", x0, 31.5, -15, x1, 33, 15)
        b.box("steel", x0 - (s < 0), 4, -13, x1 + (s > 0), 5, 13)
    for front in (7.5, -7):
        b.box("oak", -8.5, 8.5, front - 5.5, 8.5, 10, front)
        b.box("leather", -8.5, 10, front - 5.5, 8.5, 11.2, front)
        b.box("oak", -8.5, 10, front - 6.7, 8.5, 18, front - 5.5)
    b.box("cream", -9.5, 32, -16, 9.5, 33, 16)
    tail_lamps(b, 7.5, 12.8)
    b.box("roof", -10.5, 33, -17, 10.5, 34, 17)
    b.box("roof", -8.5, 34, -17, 8.5, 35, 17)
    b.box("roof", -5, 35, -17, 5, 35.7, 17)
    return [b, coupling()] + wheels


def wagon():
    b = Part("body")
    wheels = underframe(b)
    b.box("planks", -9, 7.5, -16, 9, 8.5, 16)
    for s in (-1, 1):
        x0, x1 = sorted((s * 8, s * 9))
        b.box("paintwood", x0, 8.5, -16, x1, 16, 16)
        z0, z1 = sorted((s * 15, s * 16))
        b.box("paintwood", -8, 8.5, z0, 8, 16, z1)
        x0, x1 = sorted((s * 8.9, s * 9.4))
        for z in (-15.5, -5.5, 4, 14):
            b.box("steel", x0, 7, z, x1, 16.3, z + 1.5)
        z0, z1 = sorted((s * 15.9, s * 16.4))
        for x in (-6, 4.5):
            b.box("steel", x, 7, z0, x + 1.5, 16.3, z1)
    tail_lamps(b, 7.6, 12.8)
    return [b, coupling()] + wheels


# ---------------------------------------------------------------- packing and painting

def separate(boxes, gap=0.06):
    """Boxes sharing a surface flicker where they overlap, so sink the later one's face slightly. Boxes are (lo, hi) lists."""
    fixed = 0
    for n, (lo, hi) in enumerate(boxes):
        for side, ends in ((-1, lo), (1, hi)):
            for a in range(3):
                b, c = (a + 1) % 3, (a + 2) % 3
                clash = True
                while clash:
                    clash = any(abs((olo if side < 0 else ohi)[a] - ends[a]) < gap * .9
                                and all(min(hi[k], ohi[k]) - max(lo[k], olo[k]) > gap * 1.5 for k in (b, c))
                                for olo, ohi in boxes[:n])
                    if clash:
                        ends[a] -= side * gap
                        fixed += 1
        assert all(h > l for l, h in zip(lo, hi)), (n, lo, hi)
    return fixed


def dims(box):
    return [max(1, math.ceil(s - 1e-6)) for s in box.size]


def pack(parts):
    for p in parts:
        for q in p.all():
            ends = [(list(b.lo), [l + s for l, s in zip(b.lo, b.size)]) for b in q.boxes]
            for b, (lo, hi) in zip(q.boxes, ends if separate(ends) else ()):
                b.lo, b.size = tuple(lo), tuple(h - l for l, h in zip(lo, hi))
    boxes = [b for p in parts for q in p.all() for b in q.boxes]
    x = y = shelf = 0
    for b in sorted(boxes, key=lambda b: -(dims(b)[1] + dims(b)[2])):
        w, h, d = dims(b)
        fw, fh = 2 * (w + d), h + d
        if x + fw > SHEET:
            x, y, shelf = 0, y + shelf, 0
        assert y + fh <= SHEET, "texture sheet is full"
        b.uv = (x, y)
        x, shelf = x + fw, max(shelf, fh)
    return boxes


SHADE = {"top": 1.1, "bottom": .6, "left": .95, "right": .95, "front": 1.0, "back": 1.0}


def paint_lamps(boxes):
    """Only the lamps, on a clear background. They are lit a little less at the rim so they look round."""
    img = np.zeros((SHEET * SCALE, SHEET * SCALE, 4), np.uint8)
    for b in boxes:
        for face, (fx, fy, fw, fh) in face_areas(b).items():
            mat = b.faces.get(face, b.mat)
            if mat not in LAMPS:
                continue
            ys, xs = np.mgrid[0:fh * SCALE, 0:fw * SCALE]
            r = np.hypot((xs + .5) / (fw * SCALE) - .5, (ys + .5) / (fh * SCALE) - .5)
            px = np.array(LAMPS[mat], float) * np.clip(1.15 - r, .5, 1)[..., None]
            area = img[fy * SCALE:(fy + fh) * SCALE, fx * SCALE:(fx + fw) * SCALE]
            area[..., :3], area[..., 3] = px, 255
    return Image.fromarray(img)


def face_areas(b):
    """Where each face of a box lies on the sheet, as (x, y, width, height)."""
    w, h, d = dims(b)
    u, v = b.uv
    return {"top": (u + d, v, w, d), "bottom": (u + d + w, v, w, d), "left": (u, v + d, d, h),
            "front": (u + d, v + d, w, h), "right": (u + d + w, v + d, d, h), "back": (u + 2 * d + w, v + d, w, h)}


def paint(boxes):
    img = np.zeros((SHEET * SCALE, SHEET * SCALE, 4), np.uint8)
    for n, b in enumerate(boxes):
        for i, (face, (fx, fy, fw, fh)) in enumerate(face_areas(b).items()):
            tile = MATERIAL[b.faces.get(face, b.mat)]
            pw, ph = fw * SCALE, fh * SCALE
            oy = 0 if b.mat in ("oak", "planks", "paintwood", "cream") else (n * 5 + i * 3)
            ys = (np.arange(ph) + oy) % tile.shape[0]
            xs = (np.arange(pw) + n * 7 + i * 11) % tile.shape[1]
            px = tile[np.ix_(ys, xs)] * SHADE[face]
            if ph >= 6 and pw >= 6:  # soft bevel
                px[0] *= 1.18
                px[-1] *= .78
                px[:, 0] *= .92
                px[:, -1] *= .88
            if b.line and ph >= 12 and pw >= 12 and face not in ("top", "bottom"):
                c = MATERIAL[b.line].mean((0, 1)) * SHADE[face]
                px[2, 3:-3] = px[-3, 3:-3] = c
                px[3:-3, 2] = px[3:-3, -3] = c
            y0, x0 = fy * SCALE, fx * SCALE
            img[y0:y0 + ph, x0:x0 + pw, :3] = np.clip(px, 0, 255)
            img[y0:y0 + ph, x0:x0 + pw, 3] = 255
    return Image.fromarray(img)


def f(v):
    v = round(v, 4)
    return f"{0.0 if v == 0 else v}F"


def emit(cls, parts):
    out = ["package net.narrowgauge.client.model;", "",
           "import net.minecraft.client.model.geom.PartPose;",
           "import net.minecraft.client.model.geom.builders.CubeDeformation;",
           "import net.minecraft.client.model.geom.builders.CubeListBuilder;",
           "import net.minecraft.client.model.geom.builders.LayerDefinition;",
           "import net.minecraft.client.model.geom.builders.MeshDefinition;",
           "import net.minecraft.client.model.geom.builders.PartDefinition;", "",
           "/** Generated by tools/make_assets.py; edit that instead. */",
           f"public final class {cls} {{", f"\tprivate {cls}() {{", "\t}", "",
           "\tpublic static LayerDefinition create() {", "\t\tMeshDefinition mesh = new MeshDefinition();",
           "\t\tPartDefinition root = mesh.getRoot();"]

    def write(part, parent, top):
        # Model space is y-down with the ground at 24 and faces -z.
        px, py, pz = part.pivot
        pose = f"PartPose.offsetAndRotation({f(-px)}, {f(24 - py if top else -py)}, {f(-pz)}, {f(part.xrot)}, 0.0F, 0.0F)"
        out.append(f"\t\tPartDefinition {part.name} = {parent}.addOrReplaceChild(\"{part.name}\", CubeListBuilder.create()")
        for b in part.boxes:
            (x, y, z), (w, h, d) = b.lo, b.size
            # The game lays out textures by box size, so declare whole sizes and shrink the shape back to its true size.
            # Fractional sizes would read past the painted area and leave holes.
            whole = dims(b)
            grows = [b.grow - (n - s) / 2 for n, s in zip(whole, (w, h, d))]
            x, y, z = (v - (n - s) / 2 for v, n, s in zip((x, y, z), whole, (w, h, d)))
            w, h, d = whole
            grow = f", new CubeDeformation({', '.join(map(f, grows))})" if any(abs(g) > 1e-6 for g in grows) else ""
            out.append(f"\t\t\t.texOffs({b.uv[0]}, {b.uv[1]}).addBox({f(-x - w)}, {f(-y - h)}, {f(-z - d)}, {f(w)}, {f(h)}, {f(d)}{grow})")
        out[-1] += f",\n\t\t\t{pose});"
        for c in part.children:
            write(c, part.name, False)

    for p in parts:
        write(p, "root", True)
    out += [f"\t\treturn LayerDefinition.create(mesh, {SHEET}, {SHEET});", "\t}", "}", ""]
    return "\n".join(out)


# ---------------------------------------------------------------- icons

def icons():
    src = Image.open(ROOT / "tools/art/icons.png").convert("RGBA")
    a = np.asarray(src).copy()
    a[..., 3] = np.where(a[..., 3] > 200, 255, 0)
    for name, (x0, x1) in {"locomotive": (98, 463), "coach": (565, 930), "wagon": (1031, 1396)}.items():
        cell = a[135:505, x0:x1]
        ys, xs = np.nonzero(cell[..., 3])
        art = Image.fromarray(cell[ys.min():ys.max() + 1, xs.min():xs.max() + 1])
        side = max(art.size)
        square = Image.new("RGBA", (side, side))
        square.paste(art, ((side - art.width) // 2, (side - art.height) // 2))
        # Average colour only over opaque pixels, so edges do not go grey.
        s = np.asarray(square).astype(float)
        s[..., :3] *= s[..., 3:] / 255
        small = np.stack([np.asarray(Image.fromarray(s[..., c]).resize((48, 48), Image.BOX)) for c in range(4)], -1)
        alpha = small[..., 3:]
        rgb = np.where(alpha > 0, small[..., :3] * 255 / np.maximum(alpha, 1), 0)
        out = np.concatenate([rgb, np.where(alpha > 110, 255, 0)], -1)
        icon = Image.fromarray(np.clip(out, 0, 255).astype(np.uint8))
        path = ASSETS / f"textures/item/{name}.png"
        path.parent.mkdir(parents=True, exist_ok=True)
        icon.save(path)
        if name == "locomotive":
            icon.resize((192, 192), Image.NEAREST).save(ASSETS / "icon.png")


# ---------------------------------------------------------------- sounds

RATE = 44100


def save_sound(name, wave):
    if not name.startswith("whistle"):  # already levelled to match each other
        wave = wave / np.abs(wave).max() * .85
    wave = np.clip(wave, -1, 1)
    path = ASSETS / f"sounds/{name}.ogg"
    path.parent.mkdir(parents=True, exist_ok=True)
    subprocess.run(["ffmpeg", "-y", "-loglevel", "error", "-f", "s16le", "-ar", str(RATE), "-ac", "1", "-i", "-",
                    "-c:a", "libvorbis", "-q:a", "5", str(path)], input=(wave * 32767).astype("<i2").tobytes(), check=True)


def recording(path):
    """Loads a sound, trims the silence, softens the ends and evens out the loudness."""
    raw = subprocess.run(["ffmpeg", "-loglevel", "error", "-i", str(path), "-f", "f32le", "-ar", str(RATE), "-ac", "1", "-"],
                         capture_output=True, check=True).stdout
    wave = np.frombuffer(raw, "<f4").astype(float)
    loud = np.flatnonzero(np.abs(wave) > np.abs(wave).max() * .03)
    wave = wave[max(0, loud[0] - int(.01 * RATE)):loud[-1] + int(.05 * RATE)].copy()
    ramp = int(.01 * RATE)
    wave[:ramp] *= np.linspace(0, 1, ramp)
    tail = min(len(wave) // 4, int(.15 * RATE))
    wave[-tail:] *= np.linspace(1, 0, tail)
    level = np.sqrt(np.mean(wave[np.abs(wave) > np.abs(wave).max() * .1] ** 2))
    return np.tanh(wave / level * .35)


def band(rng, n, lo, hi):
    spec = np.fft.rfft(rng.standard_normal(n))
    fr = np.fft.rfftfreq(n, 1 / RATE)
    spec *= np.exp(-np.maximum(0, lo - fr) / (lo * .3)) * np.exp(-np.maximum(0, fr - hi) / (hi * .3))
    out = np.fft.irfft(spec, n)
    return out / np.abs(out).max()


def sounds():
    rng = np.random.default_rng(7)
    for n in (1, 2, 3):
        save_sound(f"whistle_{n}", recording(ROOT / f"tools/art/whistle_{n}.mp3"))
    t = np.arange(int(RATE * .3)) / RATE
    puff = band(rng, len(t), 180, 1100) + .4 * band(rng, len(t), 2000, 5000)
    save_sound("chuff", puff * np.minimum(t / .012, 1) * np.exp(-t / .07))
    t = np.arange(int(RATE * 2.2)) / RATE
    bell = lambda at, hz: (t > at) * sum(a * np.sin(2 * np.pi * hz * k * (t - at)) * np.exp(-np.maximum(0, t - at) * d)
                                         for k, a, d in ((1, 1, 2.6), (2.01, .5, 4), (3.02, .25, 7), (4.2, .12, 11)))
    save_sound("chime", (bell(0, 784) + bell(.45, 659) + bell(.9, 523)) * np.minimum(1, (2.2 - t) / .3))
    t = np.arange(int(RATE * .5)) / RATE
    clank = sum(np.sin(2 * np.pi * hz * t) * np.exp(-t / d) for hz, d in ((410, .09), (1130, .07), (1870, .05), (2790, .03)))
    save_sound("couple", clank + np.roll(clank, int(.09 * RATE)) * .5 * (t > .09) + band(rng, len(t), 300, 3000) * np.exp(-t / .015))


# ---------------------------------------------------------------- blocks

def cube(lo, hi, tex, turn=None, faces=None):
    """One block model element. Texture coordinates follow its size, so nothing is stretched."""
    lo, hi = list(map(float, lo)), list(map(float, hi))
    w, h, d = (min(16, b - a) for a, b in zip(lo, hi))
    uv = {"north": (w, h), "south": (w, h), "east": (d, h), "west": (d, h), "up": (w, d), "down": (w, d)}
    e = {"from": lo, "to": hi, "faces": {k: {"uv": [0, 0, *v], "texture": "#" + (faces or {}).get(k, tex)} for k, v in uv.items()}}
    if turn:
        e["rotation"] = {"origin": [8, 26, 8], "axis": "z", "angle": turn}
    return e


def write_json(path, body):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(body, indent=2) + "\n")


def lineside():
    folder = ASSETS / "textures/block"
    folder.mkdir(parents=True, exist_ok=True)
    for n in ("cream", "maroon", "black", "roof"):
        t = np.tile(MATERIAL[n], (2, 2, 1))[:32, :32]
        if n == "cream":
            t = t.mean((0, 1)) + (t - t.mean((0, 1))) * .3  # calm enough to read writing on
        Image.fromarray(np.clip(t, 0, 255).astype(np.uint8)).save(folder / f"{n}.png")
    red = np.tile(MATERIAL["red"], (2, 2, 1))[:32, :32] * 1.25
    red[:, 16:20] = 235  # white band near the tip of the arm
    Image.fromarray(np.clip(red, 0, 255).astype(np.uint8)).save(folder / "signal_arm.png")
    for n, c in {"lamp_red": (255, 60, 40), "lamp_green": (70, 255, 120), "lamp_off": (45, 25, 25)}.items():
        g = np.hypot(*np.mgrid[-1:1:32j, -1:1:32j])[..., None]
        Image.fromarray(np.clip(np.array(c) * (1.1 - .35 * g), 0, 255).astype(np.uint8)).save(folder / f"{n}.png")

    names = {n: f"narrowgauge:block/{n}" for n in ("cream", "maroon", "black", "roof", "signal_arm", "lamp_red", "lamp_green", "lamp_off")}
    display = {"gui": {"rotation": [20, 205, 0], "translation": [0, -4, 0], "scale": [.46] * 3},
               "ground": {"translation": [0, 2, 0], "scale": [.25] * 3},
               "fixed": {"rotation": [0, 180, 0], "translation": [0, -4, 0], "scale": [.45] * 3}}

    def model(name, used, elements):
        ends = [(e["from"], e["to"]) for e in elements if "rotation" not in e]
        separate(ends)
        textures = {k: names[k] for k in used} | {"particle": names[used[0]]}
        write_json(ASSETS / f"models/block/{name}.json",
                   {"parent": "minecraft:block/block", "ambientocclusion": False, "textures": textures, "display": display, "elements": elements})

    # Drivers see the north face. The game picks the arm that keeps clear of the track; the short one stays between two tracks.
    arms = {"left": ([4.5, 24, 6.4], [21, 28, 7], -45), "right": ([-5, 24, 6.4], [11.5, 28, 7], 45), "short": ([3, 24, 6.4], [13, 28, 7], -45)}
    signals = [(arm, clear, f"signal_{'clear' if clear else 'danger'}{'' if arm == 'left' else '_' + arm}") for arm in arms for clear in (False, True)]
    for arm, clear, name in signals:
        lamp = "lamp_green" if clear else "lamp_red"
        lo, hi, lowered = arms[arm]
        model(name, ["cream", "black", "signal_arm", lamp], [
            cube([5, 0, 5], [11, 2, 11], "black"),
            cube([7, 2, 7], [9, 30, 9], "cream"),
            cube([6.5, 30, 6.5], [9.5, 32, 9.5], "black"),
            cube(lo, hi, "signal_arm", lowered if clear else None),
            cube([5.5, 17, 5], [10.5, 22, 7], "black", faces={"north": lamp}),
        ])
    write_json(ASSETS / "blockstates/signal.json", {"variants": {
        f"arm={arm},clear={str(clear).lower()},facing={f}": {"model": f"narrowgauge:block/{name}", "y": y}
        for arm, clear, name in signals for f, y in (("north", 0), ("east", 90), ("south", 180), ("west", 270))}})
    write_json(ASSETS / "items/signal.json", {"model": {"type": "minecraft:model", "model": "narrowgauge:block/signal_danger"}})

    model("station", ["maroon", "cream", "roof"], [
        cube([-3, 0, 7], [-1, 28, 9], "maroon"),
        cube([17, 0, 7], [19, 28, 9], "maroon"),
        cube([-4, 16, 7.2], [20, 27, 8.8], "maroon"),
        cube([-3, 17, 7], [19, 26, 9], "cream"),
        cube([-5, 27, 6], [21, 28.5, 10], "roof"),
    ])
    write_json(ASSETS / "blockstates/station.json", {"variants": {
        f"facing={f},half={h}": {"model": f"narrowgauge:block/station{t}", "y": y} for h, t in (("lower", ""), ("upper", "_upper")) for f, y in (("north", 0), ("east", 90), ("south", 180), ("west", 270))}})
    write_json(ASSETS / "models/block/station_upper.json", {"textures": {"particle": names["maroon"]}})  # drawn by the lower half
    write_json(ASSETS / "items/station.json", {"model": {"type": "minecraft:model", "model": "narrowgauge:block/station"}})


def points():
    """Ordinary rail models with an arrow on top. Drawn for points facing north: the single line is at the bottom."""
    pictures = {"straight": ["......##......", ".....####.....", "....######....", "...########...", "......##......", "......##......",
                             "......##......", "......##......", "......##......", "......##......"],
                "left": ["....##........", "...###........", "..##########..", ".###########..", "..##########..", "...###....##..",
                         "....##....##..", "..........##..", "..........##..", "..........##.."]}
    pictures["right"] = [row[::-1] for row in pictures["left"]]
    folder = ASSETS / "textures/block"
    images = {}
    for name, rows in pictures.items():
        shift = {"straight": 1, "left": -1, "right": 3}[name]  # keeps the arrow's tail in the middle
        img = np.zeros((16, 16, 4), np.uint8)
        for y, row in enumerate(rows):
            for x, c in enumerate(row):
                if c == "#" and 0 <= x + shift < 16:
                    img[y + 3, x + shift] = (*((120, 235, 110) if y < 7 else (84, 190, 80)), 255)
        solid = img[..., 3] > 0
        edge = np.zeros_like(solid)
        for dy, dx in ((0, 1), (1, 0), (0, -1), (-1, 0)):
            edge |= np.roll(np.pad(solid, 1), (dy, dx), (0, 1))[1:-1, 1:-1]
        img[edge & ~solid] = (24, 48, 28, 255)
        images[name] = Image.fromarray(img)
        images[name].save(folder / f"points_{name}.png")
        face = {"uv": [0, 0, 16, 16], "texture": "#arrow"}
        write_json(ASSETS / f"models/block/points_{name}.json", {
            "ambientocclusion": False, "textures": {"arrow": f"narrowgauge:block/points_{name}", "particle": "minecraft:block/rail"},
            "elements": [{"from": [0, 1.3, 0], "to": [16, 1.3, 16], "faces": {"up": face}}]})
    turns = (("north", 0), ("east", 90), ("south", 180), ("west", 270))
    rails = {"north_south": ("rail", 0), "east_west": ("rail", 90), "south_east": ("rail_corner", 0), "south_west": ("rail_corner", 90),
             "north_west": ("rail_corner", 180), "north_east": ("rail_corner", 270)}
    write_json(ASSETS / "blockstates/points.json", {"multipart":
        [{"when": {"shape": s}, "apply": {"model": f"minecraft:block/{m}", "y": y}} for s, (m, y) in rails.items()]
        + [{"when": {"facing": f, "exit": e}, "apply": {"model": f"narrowgauge:block/points_{e}", "y": y}} for f, y in turns for e in pictures]})
    write_json(ASSETS / "models/item/points.json", {"parent": "minecraft:item/generated", "textures": {
        "layer0": "minecraft:block/rail", "layer1": "narrowgauge:block/points_left"}})
    write_json(ASSETS / "items/points.json", {"model": {"type": "minecraft:model", "model": "narrowgauge:item/points"}})


def main():
    for name, parts in {"locomotive": locomotive(), "coach": coach(), "wagon": wagon()}.items():
        boxes = pack(parts)
        folder = ASSETS / "textures/entity"
        folder.mkdir(parents=True, exist_ok=True)
        if name == "locomotive":
            for colour, rgb in LIVERIES.items():
                mix_livery(rgb)
                paint(boxes).save(folder / f"{name}_{colour}.png")
        else:
            for colour, rgb in COLOURS.items():
                mix_paint(rgb)
                paint(boxes).save(folder / f"{name}_{colour}.png")
        paint_lamps(boxes).save(folder / f"{name}_lamps.png")
        cls = name.capitalize() + "Mesh"
        (MODELS / f"{cls}.java").write_text(emit(cls, parts), encoding="utf-8", newline="\n")
        for kind, body in {
            "items": {"model": {"type": "minecraft:model", "model": f"narrowgauge:item/{name}"}},
            "models/item": {"parent": "minecraft:item/generated", "textures": {"layer0": f"narrowgauge:item/{name}"}},
        }.items():
            p = ASSETS / kind / f"{name}.json"
            p.parent.mkdir(parents=True, exist_ok=True)
            p.write_text(json.dumps(body, indent=2) + "\n")
        print(name, len(boxes), "boxes")
    icons()
    sounds()
    lineside()
    points()


main()
