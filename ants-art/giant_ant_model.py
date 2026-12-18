"""Giant ant: one cube list -> Java model layer, texture, and cube data for the Blender preview.

Coordinates below are "preview space" in Minecraft pixels: x right, y up from the ground, z forward (head at +z).
Minecraft model space is y down with the ground at y=24 and the head toward -z; conversion is model(p) = (x, 24-y, -z).
Run: python giant_ant_model.py   (writes the Java file, the PNG and giant_ant_cubes.json)
"""
import json, math, random
from pathlib import Path
from PIL import Image

HERE = Path(__file__).parent
MOD = HERE.parent / "ants-fabric-1.21.4" / "src" / "main"
TEX_W, TEX_H = 128, 128

# ---- tiny matrix helpers (3x3 as row lists) ----
def mul(a, b): return [[sum(a[i][k] * b[k][j] for k in range(3)) for j in range(3)] for i in range(3)]
def tr(a): return [[a[j][i] for j in range(3)] for i in range(3)]
def apply(m, v): return [sum(m[i][k] * v[k] for k in range(3)) for i in range(3)]
def rx(t): c, s = math.cos(t), math.sin(t); return [[1, 0, 0], [0, c, -s], [0, s, c]]
def ry(t): c, s = math.cos(t), math.sin(t); return [[c, 0, s], [0, 1, 0], [-s, 0, c]]
def rz(t): c, s = math.cos(t), math.sin(t); return [[c, -s, 0], [s, c, 0], [0, 0, 1]]
def euler_m(e): return mul(rz(e[2]), mul(ry(e[1]), rx(e[0])))  # ModelPart: rotationZYX(z, y, x)
def decompose(r):  # inverse of euler_m
    y = math.asin(max(-1, min(1, -r[2][0])))
    return [math.atan2(r[2][1], r[2][2]), y, math.atan2(r[1][0], r[0][0])]
def to_model(p): return [p[0], 24 - p[1], -p[2]]
def sub(a, b): return [a[i] - b[i] for i in range(3)]

# ---- parts: name -> dict(parent, pivot (model, in parent frame), rot, boxes [(x,y,z,w,h,d,material)]) ----
PARTS = {}
WORLD = {}  # name -> (world pivot model space, world rotation matrix)

def part(name, parent, pivot_world_preview, rot_world=None):
    pw = to_model(pivot_world_preview)
    rw = rot_world or [[1, 0, 0], [0, 1, 0], [0, 0, 1]]
    if parent:
        ppos, prot = WORLD[parent]
        local_pivot = apply(tr(prot), sub(pw, ppos))
        local_rot = mul(tr(prot), rw)
    else:
        local_pivot, local_rot = pw, rw
    WORLD[name] = (pw, rw)
    PARTS[name] = {"parent": parent, "pivot": local_pivot, "rot": decompose(local_rot), "boxes": []}

def box(name, x0, y0, z0, x1, y1, z1, mat):
    """World-aligned box (preview space) in an unrotated part."""
    pw, _ = WORLD[name]
    lo = sub([x0, 24 - y1, -z1], pw)
    PARTS[name]["boxes"].append([*lo, round(x1 - x0), round(y1 - y0), round(z1 - z0), mat])

def bar(name, parent, a, b, w, mat):
    """Square-section segment from a to b (preview space); local +y runs along it."""
    am, bm = to_model(a), to_model(b)
    d = sub(bm, am); length = math.sqrt(sum(c * c for c in d)); d = [c / length for c in d]
    xr = math.asin(d[2]); zr = math.atan2(-d[0], d[1])
    part(name, parent, a, mul(rz(zr), rx(xr)))
    PARTS[name]["boxes"].append([-w / 2, 0, -w / 2, w, round(length), w, mat])
    return b

part("body", None, (0, 9, 0))
box("body", -3.5, 6, 2, 3.5, 13, 7, "thorax")      # pronotum
box("body", -3, 6, -5, 3, 11, 2, "thorax")         # rest of the thorax
box("body", -1.5, 7, -8, 1.5, 10, -5, "thorax")    # petiole
box("body", -1.5, 10, -7, 1.5, 12, -6, "thorax")   # petiole node

part("gaster", "body", (0, 10, -8))
box("gaster", -6, 5, -21, 6, 16, -10, "gaster")
box("gaster", -5, 6, -10, 5, 15, -8, "gaster")
box("gaster", -5, 6, -23, 5, 15, -21, "gaster")
box("gaster", -3, 8, -25, 3, 13, -23, "gaster")
box("gaster", -5, 16, -19, 5, 17, -12, "gaster_top")

part("saddle", "body", (0, 12, -1))
box("saddle", -4, 11, -5, 4, 13, 2, "saddle")
box("saddle", -4.5, 7, -3, -3.5, 11, 0, "saddle")
box("saddle", 3.5, 7, -3, 4.5, 11, 0, "saddle")

part("chest_left", "gaster", (-7.5, 11, -15))
box("chest_left", -9, 8, -19, -6, 15, -12, "chest")
part("chest_right", "gaster", (7.5, 11, -15))
box("chest_right", 6, 8, -19, 9, 15, -12, "chest")

part("head", "body", (0, 10, 7))
box("head", -5, 6, 7, 5, 15, 15, "head")
box("head", -4, 7, 15, 4, 13, 16, "head")
box("head", -4, 15, 8, 4, 16, 14, "head")
box("head", -5.5, 11, 11, -3.5, 14, 14, "eye")
box("head", 3.5, 11, 11, 5.5, 14, 14, "eye")
bar("mandible_left", "head", (-3, 8, 15), (-0.5, 8, 21), 2, "jaw")
bar("mandible_right", "head", (3, 8, 15), (0.5, 8, 21), 2, "jaw")
# Steel Mandibles (shown instead of the natural ones when equipped): longer, hooked tips
tip = bar("steel_left", "head", (-3.5, 7.5, 15), (-2, 7.5, 23), 2, "steel")
bar("steel_left_tip", "steel_left", tip, (0.5, 7.5, 25), 2, "steel")
tip = bar("steel_right", "head", (3.5, 7.5, 15), (2, 7.5, 23), 2, "steel")
bar("steel_right_tip", "steel_right", tip, (-0.5, 7.5, 25), 2, "steel")
for side, s in (("left", -1), ("right", 1)):
    knee = bar(f"antenna_{side}", "head", (s * 2, 15, 14), (s * 5, 22, 17), 1, "leg")
    bar(f"antenna_{side}_tip", f"antenna_{side}", knee, (s * 7, 20, 24), 1, "leg")

# six legs: an unrotated hip part (animated), femur (fixed pose), tibia (child of the femur)
for i, (z, knee_dz, foot_dz) in enumerate(((4, 3, 10), (0, 0, 1), (-4, -4, -12))):
    for side, s in (("left", -1), ("right", 1)):
        hip, knee, foot = (s * 3, 8, z), (s * 11, 15, z + knee_dz), (s * 17, 0, z + foot_dz)
        name = f"leg{i}_{side}"
        part(name, "body", hip)
        bar(name + "_femur", name, hip, knee, 2, "leg")
        bar(name + "_tibia", name + "_femur", knee, foot, 2, "leg")

# wings (winged ant only; the giant ant hides them): folded back over the abdomen, spread and beating in flight
for side, s in (("left", -1), ("right", 1)):
    part(f"wing_{side}", "body", (s * 1.5, 13.5, 2))
    box(f"wing_{side}", min(s * 1, s * 7), 13, -20, max(s * 1, s * 7), 14, 2, "wing")

# ---- UV packing (shelf) ----
def uv_size(w, h, d): return 2 * (w + d), d + h
x = y = shelf = 0
for p in PARTS.values():
    for b in p["boxes"]:
        w, h, d = b[3], b[4], b[5]
        uw, uh = uv_size(w, h, d)
        if x + uw > TEX_W: x, y, shelf = 0, y + shelf, 0
        b.append((x, y)); x += uw; shelf = max(shelf, uh)
assert y + shelf <= TEX_H, "texture atlas too small"

# ---- texture painting ----
PAL = {
    "head": (78, 38, 22), "thorax": (52, 26, 16), "gaster": (70, 34, 20), "gaster_top": (70, 34, 20),
    "leg": (96, 50, 28), "jaw": (140, 84, 40), "eye": (18, 16, 16), "saddle": (120, 62, 28), "chest": (150, 104, 52), "steel": (150, 150, 160), "wing": (215, 225, 240),
}
def paint(PAL, name, mark):
    global rnd, faces, shade, LIGHT, img, px
    img = Image.new("RGBA", (TEX_W, TEX_H), (0, 0, 0, 0))
    px = img.load()
    rnd = random.Random(7)

    def shade(c, k): return tuple(max(0, min(255, int(v * k))) for v in c) + (255,)

    def faces(u, v, w, h, d):
        """Minecraft box UV layout: name -> (u0, v0, width, height)."""
        return {"top": (u + d, v, w, d), "bottom": (u + d + w, v, w, d), "right": (u, v + d, d, h),
                "front": (u + d, v + d, w, h), "left": (u + d + w, v + d, d, h), "back": (u + 2 * d + w, v + d, w, h)}

    LIGHT = {"top": 1.25, "bottom": 0.6, "front": 1.0, "back": 0.85, "left": 0.9, "right": 0.9}
    for p in PARTS.values():
        for b in p["boxes"]:
            w, h, d, mat, (u, v) = b[3], b[4], b[5], b[6], b[7]
            base = PAL[mat]
            for fname, (fu, fv, fw, fh) in faces(u, v, w, h, d).items():
                for i in range(fw):
                    for j in range(fh):
                        k = LIGHT[fname] * (0.9 + rnd.random() * 0.2)
                        edge = i == 0 or j == 0 or i == fw - 1 or j == fh - 1
                        if mat in ("head", "thorax", "gaster", "gaster_top", "leg", "jaw") and edge: k *= 0.8
                        if mat == "gaster" and fname in ("left", "right", "top", "bottom") and i % 4 == 3: k *= 0.7  # segment rings
                        if mat in ("head", "thorax", "gaster", "gaster_top") and fname == "top" and (i + j) % 7 == 0: k *= 1.25  # gloss
                        if mat == "saddle" and (j == 1 or j == fh - 2) and i % 2 == 0: k *= 1.5  # stitches
                        if mat == "chest" and (j in (0, fh - 1) or i in (0, fw - 1)): k *= 0.6
                        if mat == "jaw" and fname in ("left", "right") and j == fh - 1: k *= 0.5
                        if mat == "steel" and fname == "top" and j % 3 == 0: k *= 1.35  # polished ridges
                        c = shade(base, k)
                        if mat == "eye" and fname in ("left", "right") and i == 1 and j == 0: c = (230, 230, 230, 255)  # glint
                        if mat == "gaster_top" and fname == "top" and 3 <= i <= fw - 4 and 1 <= j <= fh - 2:
                            c = shade(mark, 0.9 + rnd.random() * 0.2)  # coloured mark: tameable
                        if mat == "chest" and fname in ("left", "right") and abs(i - fw // 2) < 1 and abs(j - fh // 2) < 1:
                            c = (200, 200, 200, 255)  # latch
                        if mat == "wing": c = c[:3] + ((200,) if i % 5 == 0 or j % 6 == 0 else (110,))  # veins on clear membrane
                        px[fu + i, fv + j] = c
    img.save(MOD / "resources" / "assets" / "powerkeys_ants" / "textures" / "entity" / f"{name}.png")
    img.resize((TEX_W * 4, TEX_H * 4), Image.NEAREST).save(HERE / f"{name}_texture_x4.png")

paint(PAL, "giant_ant", (40, 170, 60))
paint(dict(PAL, head=(34, 30, 34), thorax=(28, 24, 30), gaster=(40, 30, 30), gaster_top=(40, 30, 30), leg=(60, 46, 40), jaw=(150, 110, 50)),
      "winged_ant", (220, 170, 40))

# ---- armor plates: same atlas, only the shell of head, thorax and abdomen, grayscale (tinted per material in game) ----
armor = Image.new("RGBA", (TEX_W, TEX_H), (0, 0, 0, 0))
apx = armor.load()
for p in PARTS.values():
    for b in p["boxes"]:
        w, h, d, mat, (u, v) = b[3], b[4], b[5], b[6], b[7]
        if mat not in ("head", "thorax", "gaster", "gaster_top"): continue
        for fname, (fu, fv, fw, fh) in faces(u, v, w, h, d).items():
            if fname == "bottom": continue
            for i in range(fw):
                for j in range(fh):
                    if fname in ("left", "right", "front", "back") and j > fh * 0.7: continue  # plates stop above the belly
                    k = LIGHT[fname] * (0.92 + rnd.random() * 0.1)
                    if i == 0 or j == 0 or i == fw - 1: k *= 0.7  # plate rims
                    if fname == "top" and i % 4 == 2 and j % 4 == 2: k *= 0.55  # rivets
                    g = max(0, min(255, int(205 * k)))
                    apx[fu + i, fv + j] = (g, g, g, 255)
armor.save(MOD / "resources" / "assets" / "powerkeys_ants" / "textures" / "entity" / "giant_ant_armor.png")

# ---- Java model layer ----
def f(n): return f"{n:.4f}".rstrip("0").rstrip(".") + "F" if n != int(n) else f"{int(n)}.0F"
lines = []
def children(parent): return [n for n, p in PARTS.items() if p["parent"] == parent]
def emit(name, parent_var):
    p = PARTS[name]
    cubes = "CubeListBuilder.create()" + "".join(
        f".texOffs({b[7][0]}, {b[7][1]}).addBox({f(b[0])}, {f(b[1])}, {f(b[2])}, {f(float(b[3]))}, {f(float(b[4]))}, {f(float(b[5]))}, deformation)" for b in p["boxes"])
    px_, py_, pz_ = p["pivot"]; r = p["rot"]
    pose = (f"PartPose.offsetAndRotation({f(px_)}, {f(py_)}, {f(pz_)}, {f(r[0])}, {f(r[1])}, {f(r[2])})"
            if any(abs(a) > 1e-6 for a in r) else f"PartPose.offset({f(px_)}, {f(py_)}, {f(pz_)})")
    var = name.replace("_", "")
    lines.append(f'        PartDefinition {var} = {parent_var}.addOrReplaceChild("{name}", {cubes}, {pose});')
    for c in children(name): emit(c, var)
for c in children(None): emit(c, "root")
java = f'''package dev.powerkeys.ants.client;

import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;

/** GENERATED by ants-art/giant_ant_model.py: edit the script, not this file. */
final class GiantAntModelLayer {{
    private GiantAntModelLayer() {{}}

    @SuppressWarnings("unused")
    /** NONE for the ant itself, inflated for the armor layer (same UVs, plate texture). */
    static LayerDefinition create(CubeDeformation deformation) {{
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();
{chr(10).join(lines)}
        return LayerDefinition.create(mesh, {TEX_W}, {TEX_H});
    }}
}}
'''
(MOD / "java" / "dev" / "powerkeys" / "ants" / "client" / "GiantAntModelLayer.java").write_text(java, encoding="utf-8")

# ---- cubes for the Blender preview: world-space corners (preview space) + UV rects ----
def world_of(name):
    p = PARTS[name]; m = euler_m(p["rot"]); pos = p["pivot"]
    if p["parent"]:
        ppos, prot = world_of(p["parent"])
        return [a + b for a, b in zip(ppos, apply(prot, pos))], mul(prot, m)
    return pos, m
out = []
for name, p in PARTS.items():
    pos, rot = world_of(name)
    for b in p["boxes"]:
        x0, y0, z0, w, h, d = b[:6]
        corners = []
        for cx in (x0, x0 + w):
            for cy in (y0, y0 + h):
                for cz in (z0, z0 + d):
                    wm = [a + c for a, c in zip(pos, apply(rot, [cx, cy, cz]))]
                    corners.append([wm[0], 24 - wm[1], -wm[2]])
        out.append({"part": name, "corners": corners, "uv": faces(*b[7], w, h, d)})
(HERE / "giant_ant_cubes.json").write_text(json.dumps({"tex": [TEX_W, TEX_H], "cubes": out}), encoding="utf-8")
print(len(out), "cubes; atlas rows used:", y + shelf)
