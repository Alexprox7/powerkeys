# Textured preview of a generated model. Run: blender -b -P render_preview.py -- <cubes.json> <texture.png> <out_prefix>
import bpy, sys, json, math
from mathutils import Vector

cubes_path, tex_path, prefix = sys.argv[sys.argv.index("--") + 1:][:3]
data = json.load(open(cubes_path))
W, H = data["tex"]
bpy.ops.wm.read_factory_settings(use_empty=True)
scene = bpy.context.scene

# corner index = ix*4 + iy*2 + iz (model space: y down, head toward -z); face order matches the UV rect corners
FACES = {
    "top": (0, 4, 5, 1), "bottom": (2, 6, 7, 3), "front": (0, 4, 6, 2), "back": (5, 1, 3, 7),
    "right": (1, 0, 2, 3), "left": (4, 5, 7, 6),
}
verts, polys, uvs = [], [], []
for c in data["cubes"]:
    base = len(verts)
    verts += [(p[0], p[2], p[1]) for p in c["corners"]]  # preview (x, y up, z fwd) -> blender (x, y fwd, z up)
    for name, idx in FACES.items():
        u, v, w, h = c["uv"][name]
        polys.append([base + i for i in idx])
        uvs.append([(u / W, 1 - v / H), ((u + w) / W, 1 - v / H), ((u + w) / W, 1 - (v + h) / H), (u / W, 1 - (v + h) / H)])
mesh = bpy.data.meshes.new("model"); mesh.from_pydata(verts, [], polys); mesh.update()
layer = mesh.uv_layers.new()
for poly, quad in zip(mesh.polygons, uvs):
    for li, uv in zip(poly.loop_indices, quad): layer.data[li].uv = uv
obj = bpy.data.objects.new("model", mesh); scene.collection.objects.link(obj)

m = bpy.data.materials.new("tex"); m.use_nodes = True
nodes = m.node_tree.nodes; bsdf = nodes["Principled BSDF"]; bsdf.inputs["Roughness"].default_value = 0.5
img = nodes.new("ShaderNodeTexImage"); img.image = bpy.data.images.load(tex_path); img.interpolation = "Closest"
m.node_tree.links.new(img.outputs["Color"], bsdf.inputs["Base Color"])
m.node_tree.links.new(img.outputs["Alpha"], bsdf.inputs["Alpha"])
obj.data.materials.append(m)

bpy.ops.mesh.primitive_plane_add(size=160, location=(0, 0, 0))
g = bpy.data.materials.new("ground"); g.use_nodes = True
g.node_tree.nodes["Principled BSDF"].inputs["Base Color"].default_value = (0.78, 0.7, 0.5, 1)
bpy.context.object.data.materials.append(g)

bpy.ops.object.light_add(type="SUN", rotation=(math.radians(50), 0, math.radians(30))); bpy.context.object.data.energy = 4
w = bpy.data.worlds.new("w"); scene.world = w; w.use_nodes = True
w.node_tree.nodes["Background"].inputs[0].default_value = (0.55, 0.7, 0.9, 1); w.node_tree.nodes["Background"].inputs[1].default_value = 0.9
scene.render.engine = "BLENDER_EEVEE_NEXT"
scene.render.resolution_x, scene.render.resolution_y = 900, 700
scene.view_settings.view_transform = "Standard"
bpy.ops.object.camera_add(); cam = bpy.context.object; scene.camera = cam
cam.data.type = "ORTHO"
views = {"3q": ((45, 40, 30), (0, -3, 9), 62), "side": ((70, -3, 9), (0, -3, 9), 62),
         "head": ((26, 40, 22), (0, 12, 11), 30)}
for name, (pos, target, scale) in views.items():
    cam.data.ortho_scale = scale
    cam.location = Vector(pos)
    cam.rotation_mode = "QUATERNION"; cam.rotation_quaternion = (Vector(target) - cam.location).to_track_quat("-Z", "Y")
    scene.render.filepath = f"{prefix}_{name}.png"
    bpy.ops.render.render(write_still=True)
