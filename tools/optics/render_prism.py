"""Bake the optical glass body only. Light and sample sweeps are animated in the app."""

import sys
from pathlib import Path
import bpy

if not bpy.app.background:
    raise RuntimeError("Run from Blender in background mode with --factory-startup")

args = sys.argv[sys.argv.index("--") + 1 :]
target = Path(args[0]).resolve().with_suffix(".png")
width = int(args[1]) if len(args) > 1 else 800
samples = int(args[2]) if len(args) > 2 else 132
bpy.ops.wm.read_factory_settings(use_empty=True)
scene = bpy.context.scene
scene.render.engine = "CYCLES"
scene.cycles.samples = samples
scene.cycles.use_denoising = True
scene.cycles.max_bounces = 18
scene.cycles.transmission_bounces = 15
scene.cycles.glossy_bounces = 15
scene.render.film_transparent = True
scene.render.resolution_x = scene.render.resolution_y = width
scene.render.resolution_percentage = 100
scene.render.image_settings.file_format = "PNG"
scene.render.image_settings.color_mode = "RGBA"
scene.view_settings.view_transform = "AgX"
scene.view_settings.look = "AgX - Medium High Contrast"
world = bpy.data.worlds.new("Midnight")
world.use_nodes = True
scene.world = world
world.node_tree.nodes.get("Background").inputs[0].default_value = (
    0.017,
    0.043,
    0.135,
    1,
)
bpy.ops.object.camera_add(location=(0, 0, 7))
cam = scene.camera = bpy.context.object
cam.data.type = "ORTHO"
cam.data.ortho_scale = 2.54

# Optical faces and polished chamfers
verts = [
    (x, y, z) for z in (0.47, -0.47) for x, y in [(-1, -0.812), (1, -0.812), (0, 0.92)]
]
mesh = bpy.data.meshes.new("Equilateral optical prism")
mesh.from_pydata(
    verts, [], [(0, 1, 2), (5, 4, 3), (0, 3, 4, 1), (1, 4, 5, 2), (2, 5, 3, 0)]
)
glass = bpy.data.objects.new("Crown glass", mesh)
scene.collection.objects.link(glass)
glass.rotation_euler = (0.142, -0.31, 0.019)
mod = glass.modifiers.new("Polished edges", "BEVEL")
mod.width = 0.038
mod.segments = 6
mat = bpy.data.materials.new("Glass")
mat.use_nodes = True
nodes = mat.node_tree.nodes
links = mat.node_tree.links
nodes.clear()
output = nodes.new("ShaderNodeOutputMaterial")
color = None
for i, ior in enumerate((1.501, 1.517, 1.538)):
    node = nodes.new("ShaderNodeBsdfGlass")
    node.inputs["Color"].default_value = tuple(
        0.997 if k == i else 0 for k in range(3)
    ) + (1,)
    node.inputs["Roughness"].default_value = 0.027
    node.inputs["IOR"].default_value = ior
    if color is None:
        color = node.outputs[0]
    else:
        add = nodes.new("ShaderNodeAddShader")
        links.new(color, add.inputs[0])
        links.new(node.outputs[0], add.inputs[1])
        color = add.outputs[0]
links.new(color, output.inputs["Surface"])
glass.data.materials.append(mat)
bpy.context.view_layer.update()
for vertex in mesh.vertices:
    x, y, z = glass.matrix_world @ vertex.co
    print("vertex", round(x, 4), round(-y, 4), round(z, 4))


def panel(x, y, z, w, h, c, twist=0):
    bpy.ops.mesh.primitive_plane_add(location=(x, y, z))
    ob = bpy.context.object
    ob.scale = (w / 2, h / 2, 1)
    ob.rotation_euler = (-ob.location).to_track_quat("Z", "Y").to_euler()
    ob.rotation_euler.rotate_axis("Z", twist)
    ob.visible_camera = False
    mat = bpy.data.materials.new("Card")
    mat.use_nodes = True
    em = mat.node_tree.nodes.new("ShaderNodeEmission")
    em.inputs[0].default_value = (*c, 1)
    n, l = mat.node_tree.nodes, mat.node_tree.links
    coords = n.new("ShaderNodeTexCoord")
    split = n.new("ShaderNodeSeparateXYZ")
    l.new(coords.outputs["Generated"], split.inputs[0])
    ramp = n.new("ShaderNodeValToRGB")
    ramp.color_ramp.interpolation = "EASE"
    ramp.color_ramp.elements[0].color = (0.012, 0.025, 0.1, 1.0)
    ramp.color_ramp.elements[1].color = (0.012, 0.025, 0.1, 1.0)
    ramp.color_ramp.elements.new(0.24).color = (*c, 1)
    ramp.color_ramp.elements.new(0.82).color = tuple(i * 0.025 for i in c) + (1,)
    l.new(split.outputs["X" if w < h else "Y"], ramp.inputs[0])
    l.new(ramp.outputs[0], em.inputs[0])
    mat.node_tree.links.new(
        em.outputs[0], mat.node_tree.nodes.get("Material Output").inputs[0]
    )
    ob.data.materials.append(mat)


panel(2.8, -0.5, 3, 1.3, 7, (1.1, 3.0, 6.1), -0.17)
panel(-2, 2.45, 3, 0.4, 7, (4.3, 6.8, 10.0), -0.26)
panel(-3.4, 0.6, 0.5, 0.7, 6, (0.55, 1.12, 5))
panel(0.4, -3, 0.1, 6, 0.5, (0.18, 0.81, 2.95))
panel(-0.5, 3.9, -1, 5, 1.6, (0.78, 1.25, 4.1))
panel(2.3, 2, -2, 0.53, 7, (2, 5.1, 7), 0.1)
panel(2.8, 0, -0.65, 0.15, 6, (1.6, 7.5, 9.5))
panel(-1.5, 0.8, -3, 0.52, 6, (1.1, 3.6, 7), -0.4)
panel(1.25, -0.68, -3, 1.18, 6, (0.085, 0.28, 1.2), -0.68)
panel(-0.36, 1.7, 3, 1.3, 7, (5.3, 7.1, 11), 0.42)
panel(-0.61, -1.8, 0.5, 1.3, 7, (1.4, 0.45, 3.2), 0.65)
panel(2.8, 0.75, 1, 0.8, 6, (6, 1.3, 0.72), 0.94)
panel(-1.18, 0.55, 2, 1.0, 6, (3, 5.0, 9.0), 0.62)
panel(-1.95, -2.3, -1.8, 6, 0.65, (0.45, 0.9, 3))
panel(1, -2, 4, 0.83, 6, (0.69, 0.27, 2), 0.18)
panel(-0.7, -0.62, -3, 1.36, 5, (0.04, 0.088, 0.26), 0.6)
panel(-1.01, -1.24, 2.5, 2.38, 6, (0.12, 0.66, 1.2), 0.45)
panel(-0.6, 1.26, 2, 1.65, 6, (0.27, 0.92, 2.6), -0.33)
scene.render.filepath = str(target)
bpy.ops.render.render(write_still=True)
