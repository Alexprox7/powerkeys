"""The other ants (tiny, worker, medium red/brown, soldier, queen): each its own shape, not a rescaled giant.

Same conventions as giant_ant_model.py ("preview space": x right, y up from the ground, z forward, Minecraft pixels).
Part names match GiantAntModel (body, head, gaster, mandibles, antennae, leg*_left/right), so one animation class serves all.
Run: python wild_ants_model.py   (writes AntKindsModelLayers.java, one PNG per texture, <kind>_cubes.json for previews)
"""
import json, math, random
from pathlib import Path
from PIL import Image

HERE = Path(__file__).parent
MOD = HERE.parent / "ants-fabric-1.21.4" / "src" / "main"
TEX = 128

def mul(a, b): return [[sum(a[i][k] * b[k][j] for k in range(3)) for j in range(3)] for i in range(3)]
def tr(a): return [[a[j][i] for j in range(3)] for i in range(3)]
def apply(m, v): return [sum(m[i][k] * v[k] for k in range(3)) for i in range(3)]
def rx(t): c, s = math.cos(t), math.sin(t); return [[1, 0, 0], [0, c, -s], [0, s, c]]
def rz(t): c, s = math.cos(t), math.sin(t); return [[c, -s, 0], [s, c, 0], [0, 0, 1]]
def ry(t): c, s = math.cos(t), math.sin(t); return [[c, 0, s], [0, 1, 0], [-s, 0, c]]
def euler_m(e): return mul(rz(e[2]), mul(ry(e[1]), rx(e[0])))
def decompose(r):
    yr = math.asin(max(-1, min(1, -r[2][0])))
    return [math.atan2(r[2][1], r[2][2]), yr, math.atan2(r[1][0], r[0][0])]
def to_model(p): return [p[0], 24 - p[1], -p[2]]
def sub(a, b): return [a[i] - b[i] for i in range(3)]


class Ant:
    def __init__(self): self.parts, self.world = {}, {}

    def part(self, name, parent, pivot, rot=None):
        pw = to_model(pivot); rw = rot or [[1, 0, 0], [0, 1, 0], [0, 0, 1]]
        if parent:
            ppos, prot = self.world[parent]
            lp, lr = apply(tr(prot), sub(pw, ppos)), mul(tr(prot), rw)
        else:
            lp, lr = pw, rw
        self.world[name] = (pw, rw)
        self.parts[name] = {"parent": parent, "pivot": lp, "rot": decompose(lr), "boxes": []}

    def box(self, name, x0, y0, z0, x1, y1, z1, mat):
        pw, _ = self.world[name]
        lo = sub([x0, 24 - y1, -z1], pw)
        self.parts[name]["boxes"].append([*lo, round(x1 - x0), round(y1 - y0), round(z1 - z0), mat])

    def cbox(self, name, cx, cy, cz, w, h, d, mat):  # centred box: x,z centre, y bottom
        self.box(name, cx - w / 2, cy, cz - d / 2, cx + w / 2, cy + h, cz + d / 2, mat)

    def bar(self, name, parent, a, b, w, mat):
        am, bm = to_model(a), to_model(b)
        d = sub(bm, am); n = math.sqrt(sum(c * c for c in d)); d = [c / n for c in d]
        self.part(name, parent, a, mul(rz(math.atan2(-d[0], d[1])), rx(math.asin(d[2]))))
        self.parts[name]["boxes"].append([-w / 2, 0, -w / 2, w, max(1, round(n)), w, mat])
        return b


def build(k):
    """k: proportions of one kind. Body pivot at the thorax; head at +z, gaster at -z."""
    a = Ant()
    ty = k["thorax_y"]  # thorax bottom height
    tw, th, tl = k["thorax"]
    a.part("body", None, (0, ty + th / 2, 0))
    a.cbox("body", 0, ty, 0, tw, th, tl, "thorax")
    a.cbox("body", 0, ty + th - 1, tl / 2 - 2, tw + 1, 2, 4, "thorax")  # pronotum ridge
    z = -tl / 2
    for i in range(k["nodes"]):  # petiole nodes
        a.cbox("body", 0, ty + 1, z - 1.5, 2, 3 + (i == k["nodes"] - 1), 3, "thorax"); z -= 3
    for sx in k.get("spines", []):  # soldier: thorn pairs on the thorax
        a.cbox("body", sx, ty + th, -1, 1, 3, 1, "jaw")
    if k.get("wings"):  # queen: wing stubs left after the nuptial flight
        for s in (-1, 1): a.box("body", s * tw / 2 if s > 0 else -tw / 2 - 4, ty + th - 2, -2, s * tw / 2 + 4 if s > 0 else -tw / 2, ty + th - 1, 3, "wing")

    gw, gh, gl = k["gaster"]
    a.part("gaster", "body", (0, ty + 2, z))
    gy = ty + k["gaster_lift"]
    a.cbox("gaster", 0, gy, z - gl / 2, gw, gh, gl, "gaster")
    a.cbox("gaster", 0, gy + 1, z - gl - 1, gw - 2, gh - 2, 2, "gaster")
    if k.get("stinger"): a.cbox("gaster", 0, gy + gh / 2 - 1, z - gl - 3, 1, 1, 2, "jaw")
    if k.get("bands"):
        for i in range(3, gl - 2, 6): a.cbox("gaster", 0, gy, z - i - 1, gw + 1, gh + 1, 1, "band")

    hw, hh, hd = k["head"]
    hz = tl / 2
    a.part("head", "body", (0, ty + th / 2 + 1, hz))
    hy = ty + k["head_lift"]
    a.cbox("head", 0, hy, hz + hd / 2, hw, hh, hd, "head")
    a.cbox("head", 0, hy + 1, hz + hd + 0.5, hw - 2, max(2, hh - 4), 1, "head")  # clypeus
    e = k["eye"]
    for s in (-1, 1):  # eyes bulge half a pixel out of the head sides
        x0 = -hw / 2 - 0.5 if s < 0 else hw / 2 + 0.5 - e
        a.box("head", x0, hy + hh - e - 1, hz + hd / 2 - e / 2, x0 + e, hy + hh - 1, hz + hd / 2 + e / 2, "eye")
    if k.get("ocelli"):
        for x in (-1.5, 0, 1.5): a.cbox("head", x, hy + hh, hz + hd / 2 + (0 if x == 0 else -1), 1, 1, 1, "jaw")
    ml, mw = k["mandible"]
    my = hy + 1
    for side, s in (("left", -1), ("right", 1)):
        root = (s * (hw / 2 - mw), my, hz + hd)
        tip = (s * (hw / 2 - mw - ml * 0.25), my, hz + hd + ml)
        a.bar(f"mandible_{side}", "head", root, tip, mw, "jaw")
        if k.get("hooked"): a.bar(f"mandible_{side}_tip", f"mandible_{side}", tip, (s * 0.5, my, hz + hd + ml + 2), mw, "jaw")
    al = k["antenna"]
    for side, s in (("left", -1), ("right", 1)):
        knee = a.bar(f"antenna_{side}", "head", (s * 2, hy + hh, hz + hd - 1), (s * (2 + al * 0.4), hy + hh + al * 0.7, hz + hd + al * 0.3), 1, "leg")
        a.bar(f"antenna_{side}_tip", f"antenna_{side}", knee, (s * (3 + al * 0.6), hy + hh + al * 0.55, hz + hd + al), 1, "leg")

    if k.get("rideable"):  # the queen can be ridden like the giant ant: saddle, chests, Steel Mandibles
        a.part("saddle", "body", (0, ty + th + 1, 0))
        a.cbox("saddle", 0, ty + th, 0, tw + 1, 2, tl - 4, "saddle")
        for s in (-1, 1): a.cbox("saddle", s * (tw / 2 + 0.5), ty + th - 4, 1, 1, 4, 3, "saddle")
        for side, s in (("left", -1), ("right", 1)):
            cx = s * (gw / 2 + 1.5)
            a.part(f"chest_{side}", "gaster", (cx, gy + gh / 2, z - gl / 2))
            a.cbox(f"chest_{side}", cx, gy + 2, z - gl / 2, 3, 7, 7, "chest")
            root = (s * (hw / 2 - mw), my - 0.5, hz + hd)
            tip = a.bar(f"steel_{side}", "head", root, (s * (hw / 2 - mw + 1), my - 0.5, hz + hd + ml + 3), mw, "steel")
            a.bar(f"steel_{side}_tip", f"steel_{side}", tip, (-s * 0.5, my - 0.5, hz + hd + ml + 5), mw, "steel")

    lw, reach, knee_h = k["leg"]
    for i, (lz, kdz, fdz) in enumerate(((tl / 2 - 1, 3, 8), (0, 0, 1), (-tl / 2 + 1, -3, -9))):
        for side, s in (("left", -1), ("right", 1)):
            hip, kn, foot = (s * (tw / 2 - 1), ty + 1, lz), (s * (tw / 2 + reach * 0.5), knee_h, lz + kdz), (s * (tw / 2 + reach), 0, lz + fdz)
            n = f"leg{i}_{side}"
            a.part(n, "body", hip)
            a.bar(n + "_femur", n, hip, kn, lw, "leg")
            a.bar(n + "_tibia", n + "_femur", kn, foot, lw, "leg")
    return a


KINDS = {
    "tiny": dict(thorax=(4, 3, 6), thorax_y=3, nodes=2, gaster=(7, 6, 8), gaster_lift=1, stinger=True,
                 head=(8, 6, 7), head_lift=1, eye=1, mandible=(3, 1), antenna=5, leg=(1, 5, 5)),
    "worker": dict(thorax=(5, 4, 9), thorax_y=4, nodes=1, gaster=(8, 7, 10), gaster_lift=1,
                   head=(7, 6, 7), head_lift=1, eye=2, mandible=(4, 1), antenna=9, leg=(1, 8, 8)),
    "medium": dict(thorax=(6, 5, 11), thorax_y=5, nodes=2, gaster=(10, 9, 13), gaster_lift=0,
                   head=(9, 8, 8), head_lift=1, eye=2, mandible=(5, 2), antenna=9, leg=(2, 10, 9)),
    "soldier": dict(thorax=(7, 6, 12), thorax_y=6, nodes=2, gaster=(10, 9, 12), gaster_lift=0, spines=(-2.5, 2.5),
                    head=(13, 10, 11), head_lift=0, eye=2, mandible=(9, 3), hooked=True, antenna=7, leg=(2, 11, 10)),
    "queen": dict(thorax=(9, 8, 14), thorax_y=6, nodes=2, gaster=(14, 12, 22), gaster_lift=-1, bands=True, wings=True,
                  head=(9, 8, 8), head_lift=1, eye=2, ocelli=True, mandible=(5, 2), antenna=10, leg=(2, 12, 11), rideable=True),
}
# texture variants: kind -> {texture name: palette}
PALETTES = {
    "tiny": {"tiny_ant": dict(head=(170, 60, 25), thorax=(160, 55, 22), gaster=(40, 22, 18), leg=(150, 60, 30), jaw=(110, 40, 20), eye=(15, 12, 12))},
    "worker": {"worker_ant": dict(head=(36, 32, 34), thorax=(30, 27, 30), gaster=(26, 24, 28), leg=(48, 42, 44), jaw=(90, 70, 50), eye=(10, 10, 12))},
    "medium": {"red_ant": dict(head=(150, 42, 28), thorax=(138, 38, 26), gaster=(120, 30, 22), leg=(160, 60, 40), jaw=(90, 30, 20), eye=(15, 12, 12)),
               "brown_ant": dict(head=(102, 62, 34), thorax=(92, 56, 30), gaster=(84, 50, 28), leg=(120, 76, 44), jaw=(70, 40, 20), eye=(15, 12, 12))},
    "soldier": {"soldier_ant": dict(head=(98, 30, 20), thorax=(70, 24, 18), gaster=(60, 22, 16), leg=(90, 40, 26), jaw=(40, 18, 12), eye=(12, 10, 10))},
    "queen": {"queen_ant": dict(head=(64, 30, 18), thorax=(58, 28, 18), gaster=(52, 26, 18), leg=(84, 44, 26), jaw=(120, 70, 30), eye=(15, 12, 12),
                                band=(190, 150, 60), wing=(200, 210, 220),
                                saddle=(120, 62, 28), chest=(150, 104, 52), steel=(150, 150, 160))},
}
LIGHT = {"top": 1.25, "bottom": 0.6, "front": 1.0, "back": 0.85, "left": 0.9, "right": 0.9}

def faces(u, v, w, h, d):
    return {"top": (u + d, v, w, d), "bottom": (u + d + w, v, w, d), "right": (u, v + d, d, h),
            "front": (u + d, v + d, w, h), "left": (u + d + w, v + d, d, h), "back": (u + 2 * d + w, v + d, w, h)}

def f(n): return f"{n:.4f}".rstrip("0").rstrip(".") + "F" if n != int(n) else f"{int(n)}.0F"

methods, report = [], []
for kind, k in KINDS.items():
    a = build(k)
    x = y = shelf = 0
    for p in a.parts.values():
        for b in p["boxes"]:
            uw, uh = 2 * (b[3] + b[5]), b[5] + b[4]
            if x + uw > TEX: x, y, shelf = 0, y + shelf, 0
            b.append((x, y)); x += uw; shelf = max(shelf, uh)
    assert y + shelf <= TEX, kind + ": atlas too small"
    for tex, pal in PALETTES[kind].items():
        rnd = random.Random(tex)
        img = Image.new("RGBA", (TEX, TEX), (0, 0, 0, 0)); px = img.load()
        for p in a.parts.values():
            for b in p["boxes"]:
                w, h, d, mat, (u, v) = *b[3:7], b[7]
                base = pal[mat]
                for fname, (fu, fv, fw, fh) in faces(u, v, w, h, d).items():
                    for i in range(fw):
                        for j in range(fh):
                            kk = LIGHT[fname] * (0.9 + rnd.random() * 0.2)
                            if mat in ("head", "thorax", "gaster", "leg", "jaw") and (i in (0, fw - 1) or j in (0, fh - 1)): kk *= 0.8
                            if mat == "gaster" and fname in ("left", "right", "top", "bottom") and i % 3 == 2: kk *= 0.75  # segments
                            if mat in ("head", "thorax", "gaster") and fname == "top" and (i + j) % 6 == 0: kk *= 1.3  # gloss
                            c = tuple(max(0, min(255, int(cv * kk))) for cv in base) + (255,)
                            if mat == "wing": c = c[:3] + (150,)
                            if mat == "eye" and fname in ("left", "right") and i == 0 and j == 0: c = (220, 220, 220, 255)
                            if mat == "chest" and (j in (0, fh - 1) or i in (0, fw - 1)): c = tuple(int(cv * 0.6) for cv in c[:3]) + (255,)
                            px[fu + i, fv + j] = c
        img.save(MOD / "resources" / "assets" / "powerkeys_ants" / "textures" / "entity" / f"{tex}.png")
        img.resize((TEX * 4, TEX * 4), Image.NEAREST).save(HERE / f"{tex}_texture_x4.png")

    if k.get("rideable"):  # horse armour plates: light grey on head, thorax and abdomen, tinted by the renderer
        arm = Image.new("RGBA", (TEX, TEX), (0, 0, 0, 0)); ap = arm.load(); rnd = random.Random(kind + "armor")
        for p in a.parts.values():
            for b in p["boxes"]:
                w, h, d, mat, (u, v) = *b[3:7], b[7]
                if mat not in ("head", "thorax", "gaster", "band"): continue
                for fname, (fu, fv, fw, fh) in faces(u, v, w, h, d).items():
                    for i in range(fw):
                        for j in range(fh):
                            g = int(215 * LIGHT[fname] * (0.92 + rnd.random() * 0.1) * (0.8 if i in (0, fw - 1) or j in (0, fh - 1) else 1))
                            ap[fu + i, fv + j] = (min(255, g),) * 3 + (255,)
        arm.save(MOD / "resources" / "assets" / "powerkeys_ants" / "textures" / "entity" / f"{kind}_ant_armor.png")

    lines = []
    def kids(par): return [n for n, p in a.parts.items() if p["parent"] == par]
    def emit(name, pv):
        p = a.parts[name]
        cubes = "CubeListBuilder.create()" + "".join(
            f".texOffs({b[7][0]}, {b[7][1]}).addBox({f(b[0])}, {f(b[1])}, {f(b[2])}, {f(float(b[3]))}, {f(float(b[4]))}, {f(float(b[5]))}, deformation)" for b in p["boxes"])
        r = p["rot"]; q = p["pivot"]
        pose = (f"PartPose.offsetAndRotation({f(q[0])}, {f(q[1])}, {f(q[2])}, {f(r[0])}, {f(r[1])}, {f(r[2])})"
                if any(abs(t) > 1e-6 for t in r) else f"PartPose.offset({f(q[0])}, {f(q[1])}, {f(q[2])})")
        var = name.replace("_", "")
        lines.append(f'        PartDefinition {var} = {pv}.addOrReplaceChild("{name}", {cubes}, {pose});')
        for c in kids(name): emit(c, var)
    for c in kids(None): emit(c, "root")
    methods.append(f'''    @SuppressWarnings("unused")
    static LayerDefinition {kind}(CubeDeformation deformation) {{
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();
{chr(10).join(lines)}
        return LayerDefinition.create(mesh, {TEX}, {TEX});
    }}''')

    def world_of(n):
        p = a.parts[n]; m = euler_m(p["rot"])
        if p["parent"]:
            pp, pr = world_of(p["parent"])
            return [s + t for s, t in zip(pp, apply(pr, p["pivot"]))], mul(pr, m)
        return p["pivot"], m
    cubes = []
    for n, p in a.parts.items():
        pos, rot = world_of(n)
        for b in p["boxes"]:
            x0, y0, z0, w, h, d = b[:6]
            cs = []
            for cx in (x0, x0 + w):
                for cy in (y0, y0 + h):
                    for cz in (z0, z0 + d):
                        wm = [s + t for s, t in zip(pos, apply(rot, [cx, cy, cz]))]
                        cs.append([wm[0], 24 - wm[1], -wm[2]])
            cubes.append({"part": n, "corners": cs, "uv": faces(*b[7], w, h, d)})
    (HERE / f"{kind}_cubes.json").write_text(json.dumps({"tex": [TEX, TEX], "cubes": cubes}), encoding="utf-8")
    report.append(f"{kind}: {len(cubes)} cubes")

(MOD / "java" / "dev" / "powerkeys" / "ants" / "client" / "AntKindsModelLayers.java").write_text(f'''package dev.powerkeys.ants.client;

import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;

/** GENERATED by ants-art/wild_ants_model.py: edit the script, not this file. One shape per kind of ant. */
final class AntKindsModelLayers {{
    private AntKindsModelLayers() {{}}

{chr(10).join(methods)}
}}
''', encoding="utf-8")
print("; ".join(report))
