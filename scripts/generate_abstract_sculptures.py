#!/usr/bin/env python3
"""
Generate lightweight, bright Cloud Crystal abstract 3D sculpture assets in Blender 5.x
for Spatial Agents (PICO OS 6.3):
  - assets/blender/sculptures/*.blend
  - app/src/main/assets/models/sculptures/*.glb:
      * core_torus_knot.glb   - Parametric (2,3) trefoil frosted-porcelain torus knot
      * core_crystal_prism.glb - Flat-shaded faceted glacier-crystal cluster
      * monolith_slab.glb     - Chamfered porcelain slab for kinetic helix monoliths
      * thought_shard.glb     - Faceted diamond octahedron for thought packets & beacons
      * ripple_base.glb       - Concentric Cloud Crystal topographic ripple dish

Run with:
  blender -b --python scripts/generate_abstract_sculptures.py
"""

import math
import os
import bpy
import bmesh
from mathutils import Euler, Vector

REPO_ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
BLEND_DIR = os.path.join(REPO_ROOT, "assets", "blender", "sculptures")
GLB_DIR = os.path.join(REPO_ROOT, "app", "src", "main", "assets", "models", "sculptures")

os.makedirs(BLEND_DIR, exist_ok=True)
os.makedirs(GLB_DIR, exist_ok=True)


def srgb_to_linear(c: float) -> float:
    return c / 12.92 if c <= 0.04045 else ((c + 0.055) / 1.055) ** 2.4


def hex_to_linear_rgba(hex_str: str, alpha: float = 1.0):
    h = hex_str.lstrip("#")
    r, g, b = int(h[0:2], 16) / 255.0, int(h[2:4], 16) / 255.0, int(h[4:6], 16) / 255.0
    return (srgb_to_linear(r), srgb_to_linear(g), srgb_to_linear(b), alpha)


def hex_to_srgb_rgba(hex_str: str, alpha: float = 1.0):
    h = hex_str.lstrip("#")
    return (int(h[0:2], 16) / 255.0, int(h[2:4], 16) / 255.0, int(h[4:6], 16) / 255.0, alpha)


def clear_scene():
    bpy.ops.wm.read_factory_settings(use_empty=False)
    for col in (bpy.data.objects, bpy.data.meshes, bpy.data.materials, bpy.data.lights, bpy.data.cameras):
        for item in list(col):
            col.remove(item, do_unlink=True)


def make_crystal_material(
    name: str,
    hex_color: str,
    roughness: float = 0.14,
    metallic: float = 0.08,
    coat: float = 0.65,
    emission_strength: float = 0.44,
    alpha: float = 1.0,
):
    mat = bpy.data.materials.new(name=name)
    mat.use_nodes = True
    mat.diffuse_color = hex_to_srgb_rgba(hex_color, alpha)
    bsdf = mat.node_tree.nodes.get("Principled BSDF")
    if bsdf:
        lin = hex_to_linear_rgba(hex_color, 1.0)
        bsdf.inputs["Base Color"].default_value = lin
        bsdf.inputs["Roughness"].default_value = roughness
        if "Metallic" in bsdf.inputs:
            bsdf.inputs["Metallic"].default_value = metallic
        if "Coat Weight" in bsdf.inputs:
            bsdf.inputs["Coat Weight"].default_value = coat
        if "Coat Roughness" in bsdf.inputs:
            bsdf.inputs["Coat Roughness"].default_value = 0.10
        if "Emission Color" in bsdf.inputs:
            bsdf.inputs["Emission Color"].default_value = lin
        if "Emission Strength" in bsdf.inputs:
            bsdf.inputs["Emission Strength"].default_value = emission_strength
        if "Alpha" in bsdf.inputs and alpha < 0.999:
            bsdf.inputs["Alpha"].default_value = alpha
    if alpha < 0.999 and hasattr(mat, "blend_method"):
        mat.blend_method = "BLEND"
    return mat


def set_shading(obj, smooth: bool):
    mesh = obj.data
    mesh.polygons.foreach_set("use_smooth", [smooth] * len(mesh.polygons))
    mesh.update()


def set_material_preview_mode():
    for screen in bpy.data.screens:
        for area in screen.areas:
            if area.type == "VIEW_3D":
                for space in area.spaces:
                    if space.type == "VIEW_3D":
                        space.shading.type = "MATERIAL"


def export_asset(slug: str):
    set_material_preview_mode()
    blend_path = os.path.join(BLEND_DIR, f"{slug}.blend")
    glb_path = os.path.join(GLB_DIR, f"{slug}.glb")
    bpy.ops.wm.save_as_mainfile(filepath=blend_path)
    bpy.ops.export_scene.gltf(
        filepath=glb_path,
        export_format="GLB",
        use_selection=False,
        export_materials="EXPORT",
        export_yup=True,
    )
    size_kb = os.path.getsize(glb_path) / 1024.0
    print(f"Exported {glb_path} ({size_kb:.1f} KB)")


def build_torus_knot():
    clear_scene()
    p_k, q_k = 2, 3
    major_r = 0.026
    wave_r = 0.011
    wave_z = 0.014
    tube_r = 0.0062
    seg_u, seg_v = 128, 18

    def curve(t: float) -> Vector:
        c = math.cos(q_k * t)
        s = math.sin(q_k * t)
        rad = major_r + wave_r * c
        # Blender Z-up -> exports to glTF Y-up
        return Vector((rad * math.cos(p_k * t), rad * math.sin(p_k * t), wave_z * s))

    bm = bmesh.new()
    rings = []
    for k in range(seg_u):
        t = (k / seg_u) * math.pi * 2.0
        dt = 0.002
        c0 = curve(t)
        tangent = (curve(t + dt) - curve(t - dt)).normalized()
        normal = Vector((-c0.x, -c0.y, -c0.z * 0.45))
        normal -= tangent * normal.dot(tangent)
        if normal.length < 1e-6:
            normal = Vector((0.0, 0.0, 1.0))
        normal.normalize()
        binormal = tangent.cross(normal).normalized()

        ring = []
        for j in range(seg_v):
            v = (j / seg_v) * math.pi * 2.0
            pt = c0 + (normal * math.cos(v) + binormal * math.sin(v)) * tube_r
            ring.append(bm.verts.new(pt))
        rings.append(ring)

    for k in range(seg_u):
        nk = (k + 1) % seg_u
        for j in range(seg_v):
            nj = (j + 1) % seg_v
            bm.faces.new((rings[k][j], rings[nk][j], rings[nk][nj], rings[k][nj]))

    bmesh.ops.recalc_face_normals(bm, faces=bm.faces)
    mesh = bpy.data.meshes.new("sculpture_knot")
    bm.to_mesh(mesh)
    bm.free()

    obj = bpy.data.objects.new("sculpture_knot", mesh)
    bpy.context.collection.objects.link(obj)
    set_shading(obj, smooth=True)
    obj.data.materials.append(
        make_crystal_material("Mat_PorcelainKnot", "#CBE4FF", roughness=0.14, metallic=0.10, coat=0.75, emission_strength=0.45)
    )
    export_asset("core_torus_knot")


def create_octahedron_obj(name: str, rx: float, ry: float, rz: float):
    bm = bmesh.new()
    v_top = bm.verts.new((0.0, 0.0, rz))
    v_bot = bm.verts.new((0.0, 0.0, -rz))
    v0 = bm.verts.new((rx, 0.0, 0.0))
    v1 = bm.verts.new((0.0, ry, 0.0))
    v2 = bm.verts.new((-rx, 0.0, 0.0))
    v3 = bm.verts.new((0.0, -ry, 0.0))
    for a, b in ((v0, v1), (v1, v2), (v2, v3), (v3, v0)):
        bm.faces.new((v_top, a, b))
        bm.faces.new((v_bot, b, a))
    bmesh.ops.recalc_face_normals(bm, faces=bm.faces)
    mesh = bpy.data.meshes.new(name)
    bm.to_mesh(mesh)
    bm.free()
    obj = bpy.data.objects.new(name, mesh)
    bpy.context.collection.objects.link(obj)
    set_shading(obj, smooth=False)
    return obj


def build_crystal_prism():
    clear_scene()
    mat_main = make_crystal_material("Mat_GlacierCrystal", "#C4E6FF", roughness=0.08, metallic=0.14, coat=0.90, emission_strength=0.46)
    mat_accent = make_crystal_material("Mat_CrystalAccent", "#6BB8FF", roughness=0.10, metallic=0.16, coat=0.85, emission_strength=0.55)
    mat_violet = make_crystal_material("Mat_CrystalViolet", "#A892FF", roughness=0.10, metallic=0.14, coat=0.85, emission_strength=0.50)

    main = create_octahedron_obj("crystal_main", 0.022, 0.022, 0.036)
    main.data.materials.append(mat_main)

    left = create_octahedron_obj("crystal_accent", 0.011, 0.011, 0.020)
    left.location = Vector((-0.019, -0.008, -0.009))
    left.rotation_euler = Euler((math.radians(14), math.radians(-22), math.radians(18)), "XYZ")
    left.data.materials.append(mat_accent)

    right = create_octahedron_obj("crystal_spire", 0.0095, 0.0095, 0.017)
    right.location = Vector((0.018, 0.007, 0.008))
    right.rotation_euler = Euler((math.radians(-16), math.radians(20), math.radians(-14)), "XYZ")
    right.data.materials.append(mat_violet)

    export_asset("core_crystal_prism")


def build_monolith_slab():
    clear_scene()
    bm = bmesh.new()
    bmesh.ops.create_cube(bm, size=1.0)
    for v in bm.verts:
        v.co.x *= 0.044
        v.co.y *= 0.024
        v.co.z *= 0.0056
    bmesh.ops.bevel(
        bm,
        geom=list(bm.edges),
        offset=0.0014,
        segments=2,
        affect="EDGES",
        clamp_overlap=True,
    )
    bmesh.ops.recalc_face_normals(bm, faces=bm.faces)
    mesh = bpy.data.meshes.new("monolith_slab")
    bm.to_mesh(mesh)
    bm.free()

    obj = bpy.data.objects.new("monolith_slab", mesh)
    bpy.context.collection.objects.link(obj)
    set_shading(obj, smooth=False)
    obj.data.materials.append(
        make_crystal_material("Mat_PorcelainSlab", "#E6F2FF", roughness=0.15, metallic=0.06, coat=0.65, emission_strength=0.44)
    )
    export_asset("monolith_slab")


def build_thought_shard():
    clear_scene()
    shard = create_octahedron_obj("thought_shard", 0.008, 0.008, 0.0115)
    shard.data.materials.append(
        make_crystal_material("Mat_ThoughtShard", "#7CC8FF", roughness=0.08, metallic=0.12, coat=0.85, emission_strength=0.62)
    )
    export_asset("thought_shard")


def build_ripple_base():
    clear_scene()
    rings = 26
    segs = 64
    max_rx = 0.168
    max_ry = 0.086

    bm = bmesh.new()
    grid = []
    for r in range(rings + 1):
        f = r / rings
        rad_x = 0.010 + f * (max_rx - 0.010)
        rad_y = 0.006 + f * (max_ry - 0.006)
        # Gentle concentric acoustic-wave ripples fading out smoothly
        wave_z = math.cos(f * math.pi * 6.0) * 0.0036 * (1.0 - f * 0.72) - (f * f) * 0.0065
        row = []
        for s in range(segs):
            th = (s / segs) * math.pi * 2.0
            row.append(bm.verts.new((math.cos(th) * rad_x, math.sin(th) * rad_y, wave_z)))
        grid.append(row)

    for r in range(rings):
        for s in range(segs):
            ns = (s + 1) % segs
            bm.faces.new((grid[r][s], grid[r + 1][s], grid[r + 1][ns], grid[r][ns]))

    bmesh.ops.recalc_face_normals(bm, faces=bm.faces)
    mesh = bpy.data.meshes.new("ripple_base_mesh")
    bm.to_mesh(mesh)
    bm.free()

    obj = bpy.data.objects.new("ripple_base", mesh)
    bpy.context.collection.objects.link(obj)
    set_shading(obj, smooth=True)
    obj.data.materials.append(
        make_crystal_material("Mat_CloudRipple", "#E2F0FF", roughness=0.14, metallic=0.08, coat=0.75, emission_strength=0.42, alpha=0.45)
    )
    export_asset("ripple_base")


if __name__ == "__main__":
    build_torus_knot()
    build_crystal_prism()
    build_monolith_slab()
    build_thought_shard()
    build_ripple_base()
    print("All 5 abstract Cloud Crystal sculpture GLBs generated.")
