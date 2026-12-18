# Giant ant cube model (Minecraft pixels: 16 px = 1 block). Run: blender -b -P giant_ant_preview.py -- <out_dir>
# Renders a few angles so the model can be approved before writing the Java model code.
import bpy, sys, math
from mathutils import Vector

out = sys.argv[sys.argv.index("--") + 1] if "--" in sys.argv else "."
bpy.ops.wm.read_factory_settings(use_empty=True)
scene = bpy.context.scene

def mat(name, rgb):
    m = bpy.data.materials.new(name); m.use_nodes = True
    b = m.node_tree.nodes["Principled BSDF"]
    b.inputs["Base Color"].default_value = (*rgb, 1); b.inputs["Roughness"].default_value = 0.45
    return m

CHITIN = mat("chitin", (0.10, 0.045, 0.025))
DARK = mat("dark", (0.04, 0.02, 0.012))
LEG = mat("leg", (0.16, 0.075, 0.04))
MARK = mat("mark", (0.10, 0.55, 0.12))
EYE = mat("eye", (0.02, 0.02, 0.02))
JAW = mat("jaw", (0.30, 0.16, 0.06))
SADDLE = mat("saddle", (0.45, 0.22, 0.08))
GROUND = mat("ground", (0.75, 0.68, 0.5))

def box(x0, y0, z0, x1, y1, z1, m):
    """Axis-aligned cube in MC pixels: x right, y up, z forward (head at +z)."""
    bpy.ops.mesh.primitive_cube_add(size=1, location=((x0 + x1) / 2, (z0 + z1) / 2, (y0 + y1) / 2))
    o = bpy.context.object; o.scale = (x1 - x0, z1 - z0, y1 - y0); o.data.materials.append(m)
    return o

def bar(a, b, w, m):
    """Square-section cube from point a to point b (MC pixels), like a rotated ModelPart."""
    a, b = Vector((a[0], a[2], a[1])), Vector((b[0], b[2], b[1]))
    bpy.ops.mesh.primitive_cube_add(size=1, location=(a + b) / 2)
    o = bpy.context.object; d = b - a
    o.scale = (w, w, d.length); o.rotation_mode = "QUATERNION"; o.rotation_quaternion = d.to_track_quat("Z", "Y")
    o.data.materials.append(m)
    return o

# body: head (+z) - thorax - petiole - gaster; stepped boxes give rounded, Minecraft-style volumes
box(-5, 6, 7, 5, 15, 15, CHITIN)          # head 10x9x8
box(-4, 7, 15, 4, 13, 16, CHITIN)         # face
box(-4, 15, 8, 4, 16, 14, CHITIN)         # head top
box(-5.3, 11, 11, -3.3, 14, 14, EYE); box(3.3, 11, 11, 5.3, 14, 14, EYE)
box(-3.5, 6, 2, 3.5, 13, 7, DARK)         # pronotum (raised front of the thorax)
box(-3, 6, -5, 3, 11, 2, DARK)            # rest of the thorax
box(-1.5, 7, -8, 1.5, 10, -5, DARK)       # petiole
box(-1.5, 10, -7, 1.5, 12, -6, DARK)      # petiole node
box(-6, 5, -21, 6, 16, -10, CHITIN)       # gaster core 12x11x11
box(-5, 6, -10, 5, 15, -8, CHITIN)        # gaster front cap
box(-5, 6, -23, 5, 15, -21, CHITIN)       # gaster rear cap
box(-3, 8, -25, 3, 13, -23, CHITIN)       # gaster tip
box(-5, 16, -19, 5, 17, -12, CHITIN)      # gaster top
box(-2, 17, -18, 2, 17.5, -13, MARK)      # green mark on the back (tameable)
box(-1.5, 16, -19.5, 1.5, 17.5, -18, MARK)
box(-4, 11, -5, 4, 12.5, 2, SADDLE)       # saddle on the thorax
# mandibles and antennae
bar((-3, 8, 15), (-0.5, 8, 21), 2, JAW); bar((3, 8, 15), (0.5, 8, 21), 2, JAW)
bar((-2, 15, 14), (-5, 22, 17), 1, LEG); bar((-5, 22, 17), (-7, 20, 24), 1, LEG)
bar((2, 15, 14), (5, 22, 17), 1, LEG); bar((5, 22, 17), (7, 20, 24), 1, LEG)
# six legs: hip on the thorax, knee high and out, foot far on the ground (front ones forward, back ones back)
for z, knee_dz, foot_dz in ((4, 3, 10), (0, 0, 1), (-4, -4, -12)):
    for s in (-1, 1):
        hip, knee, foot = (s * 3, 8, z), (s * 11, 15, z + knee_dz), (s * 17, 0, z + foot_dz)
        bar(hip, knee, 2, LEG); bar(knee, foot, 1.5, LEG)

box(-60, -1, -60, 60, 0, 60, GROUND)

# light and render
bpy.ops.object.light_add(type="SUN", rotation=(math.radians(50), 0, math.radians(30))); bpy.context.object.data.energy = 4
w = bpy.data.worlds.new("w"); scene.world = w; w.use_nodes = True
w.node_tree.nodes["Background"].inputs[0].default_value = (0.55, 0.7, 0.9, 1); w.node_tree.nodes["Background"].inputs[1].default_value = 0.8
scene.render.engine = "BLENDER_EEVEE_NEXT"
scene.render.resolution_x, scene.render.resolution_y = 900, 700
bpy.ops.object.camera_add(); cam = bpy.context.object; scene.camera = cam
cam.data.type = "ORTHO"; cam.data.ortho_scale = 62
target = Vector((0, -3, 9))
for name, pos in {"3q": (45, 40, 30), "side": (70, -3, 9), "front": (0, 70, 12), "top": (0.01, -3, 80)}.items():
    cam.location = Vector(pos)
    cam.rotation_mode = "QUATERNION"; cam.rotation_quaternion = (target - cam.location).to_track_quat("-Z", "Y")
    scene.render.filepath = f"{out}/giant_ant_{name}.png"
    bpy.ops.render.render(write_still=True)
