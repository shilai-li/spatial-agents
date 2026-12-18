#!/usr/bin/env python3
"""
Generate 10 cute Grok-style squishy 3D bot models in Blender 5.x:
  - Individual .blend files: assets/blender/bots/bot_01_*.blend .. bot_10_*.blend
  - Individual .glb files:   app/src/main/assets/models/bots/bot_01_*.glb .. bot_10_*.glb
  - Optional preview renders in design/bot_previews/ (untracked) for instant QA.

Run with:
  blender -b --python scripts/generate_10_bots.py
"""

import math
import os
import bpy
import bmesh
from mathutils import Euler, Matrix, Vector

REPO_ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
BLEND_DIR = os.path.join(REPO_ROOT, "assets", "blender", "bots")
GLB_DIR = os.path.join(REPO_ROOT, "app", "src", "main", "assets", "models", "bots")
PREVIEW_DIR = os.path.join(REPO_ROOT, "design", "bot_previews")

os.makedirs(BLEND_DIR, exist_ok=True)
os.makedirs(GLB_DIR, exist_ok=True)
os.makedirs(PREVIEW_DIR, exist_ok=True)


def srgb_to_linear(c: float) -> float:
    if c <= 0.04045:
        return c / 12.92
    return ((c + 0.055) / 1.055) ** 2.4


def hex_to_linear_rgba(hex_str: str, alpha: float = 1.0):
    h = hex_str.lstrip("#")
    r = int(h[0:2], 16) / 255.0
    g = int(h[2:4], 16) / 255.0
    b = int(h[4:6], 16) / 255.0
    return (srgb_to_linear(r), srgb_to_linear(g), srgb_to_linear(b), alpha)


def hex_to_srgb_rgba(hex_str: str, alpha: float = 1.0):
    h = hex_str.lstrip("#")
    return (
        int(h[0:2], 16) / 255.0,
        int(h[2:4], 16) / 255.0,
        int(h[4:6], 16) / 255.0,
        alpha,
    )


def clear_scene():
    bpy.ops.wm.read_factory_settings(use_empty=False)
    for obj in list(bpy.data.objects):
        bpy.data.objects.remove(obj, do_unlink=True)
    for mesh in list(bpy.data.meshes):
        bpy.data.meshes.remove(mesh, do_unlink=True)
    for mat in list(bpy.data.materials):
        bpy.data.materials.remove(mat, do_unlink=True)
    for light in list(bpy.data.lights):
        bpy.data.lights.remove(light, do_unlink=True)
    for cam in list(bpy.data.cameras):
        bpy.data.cameras.remove(cam, do_unlink=True)
    for mb in list(bpy.data.metaballs):
        bpy.data.metaballs.remove(mb, do_unlink=True)


def make_vinyl_material(name: str, hex_color: str, roughness: float = 0.42, coat: float = 0.12):
    mat = bpy.data.materials.new(name=name)
    mat.use_nodes = True
    mat.diffuse_color = hex_to_srgb_rgba(hex_color, 1.0)
    bsdf = mat.node_tree.nodes.get("Principled BSDF")
    if bsdf:
        lin = hex_to_linear_rgba(hex_color, 1.0)
        bsdf.inputs["Base Color"].default_value = lin
        bsdf.inputs["Roughness"].default_value = roughness
        if "Metallic" in bsdf.inputs:
            bsdf.inputs["Metallic"].default_value = 0.0
        if "Specular IOR Level" in bsdf.inputs:
            bsdf.inputs["Specular IOR Level"].default_value = 0.32
        if "Coat Weight" in bsdf.inputs:
            bsdf.inputs["Coat Weight"].default_value = coat
        if "Coat Roughness" in bsdf.inputs:
            bsdf.inputs["Coat Roughness"].default_value = 0.22
        if "Emission Color" in bsdf.inputs:
            bsdf.inputs["Emission Color"].default_value = lin
        if "Emission Strength" in bsdf.inputs:
            # Soft vinyl self-illumination keeps colors vivid & bright in PICO SpatialView
            # while letting studio directional lights sculpt clean 3D shading and highlights.
            bsdf.inputs["Emission Strength"].default_value = 0.42
    return mat


def make_eye_material(name: str = "Mat_BlobEye"):
    mat = bpy.data.materials.new(name=name)
    mat.use_nodes = True
    mat.diffuse_color = (0.04, 0.045, 0.06, 1.0)
    bsdf = mat.node_tree.nodes.get("Principled BSDF")
    if bsdf:
        bsdf.inputs["Base Color"].default_value = (0.008, 0.009, 0.012, 1.0)
        bsdf.inputs["Roughness"].default_value = 0.12
        if "Coat Weight" in bsdf.inputs:
            bsdf.inputs["Coat Weight"].default_value = 0.45
    return mat


def make_emissive_material(name: str, hex_color: str, strength: float = 1.6):
    mat = bpy.data.materials.new(name=name)
    mat.use_nodes = True
    mat.diffuse_color = hex_to_srgb_rgba(hex_color, 1.0)
    bsdf = mat.node_tree.nodes.get("Principled BSDF")
    if bsdf:
        lin = hex_to_linear_rgba(hex_color, 1.0)
        bsdf.inputs["Base Color"].default_value = lin
        bsdf.inputs["Roughness"].default_value = 0.20
        if "Emission Color" in bsdf.inputs:
            bsdf.inputs["Emission Color"].default_value = lin
        if "Emission Strength" in bsdf.inputs:
            bsdf.inputs["Emission Strength"].default_value = strength
    return mat


def set_smooth(obj):
    mesh = obj.data
    mesh.polygons.foreach_set("use_smooth", [True] * len(mesh.polygons))
    mesh.update()


def create_puffy_contour_body(name: str, radius_fn, scale_xy: float = 0.072, thickness_y: float = 0.042,
                              seg_u: int = 80, seg_v: int = 28):
    """
    Build a smooth, manifold, puffy 3D pillow mesh facing -Y (front) in Blender coordinates.
    Contour lives in XZ plane; Y is front(-)/back(+) pillow thickness.
    """
    bm = bmesh.new()
    rings = []
    # Back center pole (+Y)
    back_pole = bm.verts.new((0.0, thickness_y, 0.0))
    front_pole = bm.verts.new((0.0, -thickness_y, 0.0))

    for j in range(1, seg_v):
        lat = (j / seg_v - 0.5) * math.pi  # -pi/2 (back +Y) .. 0 (rim) .. +pi/2 (front -Y)
        c = math.cos(lat)
        s = math.sin(lat)
        # Pillowy rounded cushion cross-section
        xz_scale = max(c, 0.0) ** 0.70
        y_val = -math.copysign(abs(s) ** 0.72, s) * thickness_y
        ring = []
        for i in range(seg_u):
            th = (i / seg_u) * math.pi * 2.0
            r = radius_fn(th) * scale_xy
            x = math.cos(th) * r * xz_scale
            z = math.sin(th) * r * xz_scale
            ring.append(bm.verts.new((x, y_val, z)))
        rings.append(ring)

    # Connect back pole to first ring
    first_ring = rings[0]
    for i in range(seg_u):
        ni = (i + 1) % seg_u
        bm.faces.new((back_pole, first_ring[ni], first_ring[i]))

    # Connect interior rings
    for r_idx in range(len(rings) - 1):
        r0 = rings[r_idx]
        r1 = rings[r_idx + 1]
        for i in range(seg_u):
            ni = (i + 1) % seg_u
            bm.faces.new((r0[i], r0[ni], r1[ni], r1[i]))

    # Connect last ring to front pole
    last_ring = rings[-1]
    for i in range(seg_u):
        ni = (i + 1) % seg_u
        bm.faces.new((last_ring[i], last_ring[ni], front_pole))

    bmesh.ops.recalc_face_normals(bm, faces=bm.faces)
    mesh = bpy.data.meshes.new(name)
    bm.to_mesh(mesh)
    bm.free()

    obj = bpy.data.objects.new(name, mesh)
    bpy.context.collection.objects.link(obj)
    set_smooth(obj)
    return obj


def create_metaball_body(name: str, elements, resolution: float = 0.0032, threshold: float = 0.6):
    """
    Build a seamless, ultra-organic puffy 3D mesh from Blender metaballs (ideal for Cloud, Bean, Moon!).
    elements: list of (x, y, z, radius, scale_x, scale_y, scale_z)
    """
    mb = bpy.data.metaballs.new(name + "_mb")
    mb.resolution = resolution
    mb.render_resolution = resolution
    mb.threshold = threshold

    for (x, y, z, radius, sx, sy, sz) in elements:
        el = mb.elements.new(type="ELLIPSOID")
        el.co = (x, y, z)
        el.radius = radius
        el.size_x = sx
        el.size_y = sy
        el.size_z = sz

    mb_obj = bpy.data.objects.new(name + "_mb_obj", mb)
    bpy.context.collection.objects.link(mb_obj)

    bpy.context.view_layer.update()
    depsgraph = bpy.context.evaluated_depsgraph_get()
    eval_obj = mb_obj.evaluated_get(depsgraph)
    mesh = bpy.data.meshes.new_from_object(eval_obj)
    mesh.name = name

    bpy.data.objects.remove(mb_obj, do_unlink=True)
    bpy.data.metaballs.remove(mb, do_unlink=True)

    obj = bpy.data.objects.new(name, mesh)
    bpy.context.collection.objects.link(obj)

    # Center geometry cleanly around bounding-box center
    bpy.context.view_layer.update()
    bbox = [Vector(c) for c in obj.bound_box]
    center = sum(bbox, Vector((0, 0, 0))) / 8.0
    for v in mesh.vertices:
        v.co -= center
    mesh.update()

    # Smooth modifier for ultra-plush vinyl finish
    mod = obj.modifiers.new("Smooth", "SMOOTH")
    mod.factor = 0.45
    mod.iterations = 4
    bpy.context.view_layer.objects.active = obj
    bpy.ops.object.modifier_apply(modifier="Smooth")
    set_smooth(obj)
    return obj


def create_sphere_body(name: str, rx: float, ry: float, rz: float):
    bm = bmesh.new()
    bmesh.ops.create_uvsphere(bm, u_segments=48, v_segments=32, radius=1.0)
    for v in bm.verts:
        v.co.x *= rx
        v.co.y *= ry
        v.co.z *= rz
    bmesh.ops.recalc_face_normals(bm, faces=bm.faces)
    mesh = bpy.data.meshes.new(name)
    bm.to_mesh(mesh)
    bm.free()
    obj = bpy.data.objects.new(name, mesh)
    bpy.context.collection.objects.link(obj)
    set_smooth(obj)
    return obj


def create_pill_eye_mesh(name: str, radius: float = 0.0085, half_h: float = 0.0085, depth_scale: float = 0.65):
    bm = bmesh.new()
    seg_u, seg_v = 24, 16
    rings = []
    top_pole = bm.verts.new((0.0, 0.0, half_h + radius))
    bot_pole = bm.verts.new((0.0, 0.0, -(half_h + radius)))

    for j in range(1, seg_v):
        t = j / seg_v
        phi = t * math.pi
        cz = math.cos(phi)
        sz = math.sin(phi)
        z_off = half_h if t < 0.5 else -half_h
        ring = []
        for i in range(seg_u):
            th = (i / seg_u) * math.pi * 2.0
            x = sz * math.cos(th) * radius
            y = sz * math.sin(th) * radius * depth_scale
            z = cz * radius + z_off
            ring.append(bm.verts.new((x, y, z)))
        rings.append(ring)

    for i in range(seg_u):
        ni = (i + 1) % seg_u
        bm.faces.new((top_pole, rings[0][i], rings[0][ni]))
    for r_idx in range(len(rings) - 1):
        r0, r1 = rings[r_idx], rings[r_idx + 1]
        for i in range(seg_u):
            ni = (i + 1) % seg_u
            bm.faces.new((r0[i], r1[i], r1[ni], r0[ni]))
    for i in range(seg_u):
        ni = (i + 1) % seg_u
        bm.faces.new((rings[-1][i], bot_pole, rings[-1][ni]))

    bmesh.ops.recalc_face_normals(bm, faces=bm.faces)
    mesh = bpy.data.meshes.new(name)
    bm.to_mesh(mesh)
    bm.free()
    obj = bpy.data.objects.new(name, mesh)
    bpy.context.collection.objects.link(obj)
    set_smooth(obj)
    return obj


def create_arc_eye_mesh(name: str, arc_radius: float = 0.0115, tube_radius: float = 0.0042):
    """Cute curved ^ happy smiling eye arc facing -Y."""
    bm = bmesh.new()
    seg_u, seg_v = 20, 14
    rings = []
    for i in range(seg_u + 1):
        u = (i / seg_u) * math.pi  # 0..pi arch in XZ
        cu, su = math.cos(u), math.sin(u)
        center = Vector((arc_radius * cu, 0.0, arc_radius * su))
        radial = Vector((cu, 0.0, su))
        fwd = Vector((0.0, 1.0, 0.0))
        ring = []
        for j in range(seg_v):
            v = (j / seg_v) * math.pi * 2.0
            pt = center + radial * (tube_radius * math.cos(v)) + fwd * (tube_radius * 0.72 * math.sin(v))
            ring.append(bm.verts.new(pt))
        rings.append(ring)

    for i in range(seg_u):
        r0, r1 = rings[i], rings[i + 1]
        for j in range(seg_v):
            nj = (j + 1) % seg_v
            bm.faces.new((r0[j], r1[j], r1[nj], r0[nj]))

    # Rounded hemispherical end caps
    cap_start = bm.verts.new((arc_radius, 0.0, -tube_radius * 0.5))
    cap_end = bm.verts.new((-arc_radius, 0.0, -tube_radius * 0.5))
    for j in range(seg_v):
        nj = (j + 1) % seg_v
        bm.faces.new((cap_start, rings[0][nj], rings[0][j]))
        bm.faces.new((cap_end, rings[-1][j], rings[-1][nj]))

    bmesh.ops.recalc_face_normals(bm, faces=bm.faces)
    mesh = bpy.data.meshes.new(name)
    bm.to_mesh(mesh)
    bm.free()
    obj = bpy.data.objects.new(name, mesh)
    bpy.context.collection.objects.link(obj)
    set_smooth(obj)
    return obj


def create_torus_obj(name: str, major_r: float, minor_r: float, seg_u: int = 56, seg_v: int = 16):
    bm = bmesh.new()
    rings = []
    for i in range(seg_u):
        u = (i / seg_u) * math.pi * 2.0
        cu, su = math.cos(u), math.sin(u)
        ring = []
        for j in range(seg_v):
            v = (j / seg_v) * math.pi * 2.0
            cv, sv = math.cos(v), math.sin(v)
            x = (major_r + minor_r * cv) * cu
            y = (major_r + minor_r * cv) * su
            z = minor_r * sv
            ring.append(bm.verts.new((x, y, z)))
        rings.append(ring)

    for i in range(seg_u):
        ni = (i + 1) % seg_u
        for j in range(seg_v):
            nj = (j + 1) % seg_v
            bm.faces.new((rings[i][j], rings[ni][j], rings[ni][nj], rings[i][nj]))

    bmesh.ops.recalc_face_normals(bm, faces=bm.faces)
    mesh = bpy.data.meshes.new(name)
    bm.to_mesh(mesh)
    bm.free()
    obj = bpy.data.objects.new(name, mesh)
    bpy.context.collection.objects.link(obj)
    set_smooth(obj)
    return obj


def place_eyes_on_surface(body_obj, eye_style: str, eye_dx: float, eye_z: float,
                          eye_scale: float = 1.0, eye_tilt_deg: float = 0.0,
                          eye_mat=None, eye_center_x: float = 0.0):
    """
    Raycast onto body_obj from -Y so both eyes hug the exact front surface cleanly
    with matching surface normal orientation!
    """
    bpy.context.view_layer.update()
    created = []
    for idx, side in enumerate((-1.0, 1.0)):
        ex = eye_center_x + side * eye_dx
        ez = eye_z
        hit, loc, normal, _ = body_obj.ray_cast(Vector((ex, -0.35, ez)), Vector((0.0, 1.0, 0.0)))
        if not hit:
            # Fallback to bounding front
            loc = Vector((ex, -body_obj.dimensions.y * 0.48, ez))
            normal = Vector((0.0, -1.0, 0.0))

        eye_name = "blob_eye_left" if idx == 0 else "blob_eye_right"
        if eye_style == "happy":
            eye = create_arc_eye_mesh(eye_name, arc_radius=0.0110 * eye_scale, tube_radius=0.0040 * eye_scale)
            embed = 0.0005
        elif eye_style == "sleepy":
            eye = create_pill_eye_mesh(eye_name, radius=0.0046 * eye_scale, half_h=0.0068 * eye_scale, depth_scale=0.68)
            eye.rotation_euler = Euler((0.0, math.radians(90.0 + side * 8.0), 0.0), "XYZ")
            embed = 0.0008
        else:
            # Iconic vertical black rounded pill eye | |
            eye = create_pill_eye_mesh(eye_name, radius=0.0076 * eye_scale, half_h=0.0082 * eye_scale, depth_scale=0.65)
            embed = 0.0012

        # Orient subtly along front surface normal + playful tilt
        out_n = normal.normalized()
        if out_n.y > 0:
            out_n = -out_n
        rot_quat = Vector((0.0, -1.0, 0.0)).rotation_difference(out_n)
        eye.location = loc + out_n * embed

        if eye_style == "sleepy":
            tilt_q = Euler((0.0, math.radians(90.0 + side * 8.0 + eye_tilt_deg), 0.0), "XYZ").to_quaternion()
        else:
            tilt_q = Euler((0.0, math.radians(eye_tilt_deg), 0.0), "XYZ").to_quaternion()
        eye.rotation_mode = "QUATERNION"
        eye.rotation_quaternion = rot_quat @ tilt_q

        if eye_mat:
            eye.data.materials.append(eye_mat)
        created.append(eye)
    return created


def add_subtle_status_ring(ring_z: float, status_hex: str, ring_r: float = 0.056):
    mat = make_emissive_material("Mat_StatusRing", status_hex, strength=1.4)
    ring = create_torus_obj("pod_status_ring", major_r=ring_r, minor_r=0.0028)
    ring.location = (0.0, 0.0, ring_z)
    ring.data.materials.append(mat)

    beacon = create_sphere_body("pod_beacon", 0.0068, 0.0068, 0.0068)
    beacon.location = (ring_r, 0.0, ring_z)
    beacon.data.materials.append(mat)
    return [ring, beacon]


def add_studio_rig(bot_color_hex: str):
    # Clean dark-neutral studio backdrop & soft 3-point lights for Blender Material Preview / Render
    world = bpy.data.worlds.get("World") or bpy.data.worlds.new("World")
    bpy.context.scene.world = world
    world.use_nodes = True
    bg = world.node_tree.nodes.get("Background")
    if bg:
        bg.inputs[0].default_value = (0.045, 0.055, 0.078, 1.0)
        bg.inputs[1].default_value = 0.85

    def add_area_light(name, loc, rot_deg, energy, size, color=(1.0, 1.0, 1.0)):
        ldata = bpy.data.lights.new(name=name, type="AREA")
        ldata.energy = energy
        ldata.size = size
        ldata.color = color
        lobj = bpy.data.objects.new(name=name, object_data=ldata)
        lobj.location = loc
        lobj.rotation_euler = Euler(tuple(math.radians(a) for a in rot_deg), "XYZ")
        bpy.context.collection.objects.link(lobj)

    add_area_light("KeyLight", (0.28, -0.44, 0.34), (58, 0, 34), 7.5, 0.42, (1.0, 0.99, 0.98))
    add_area_light("FillLight", (-0.36, -0.28, 0.16), (72, 0, -52), 4.2, 0.48, (0.90, 0.95, 1.0))
    add_area_light("RimLight", (0.0, 0.36, 0.28), (-55, 0, 180), 6.0, 0.38, (0.95, 0.98, 1.0))

    cam_data = bpy.data.cameras.new("PreviewCamera")
    cam_data.lens = 58.0
    cam_obj = bpy.data.objects.new("PreviewCamera", cam_data)
    cam_obj.location = (0.055, -0.42, 0.055)
    direction = Vector((0.0, 0.0, -0.005)) - cam_obj.location
    cam_obj.rotation_euler = direction.to_track_quat("-Z", "Y").to_euler()
    bpy.context.collection.objects.link(cam_obj)
    bpy.context.scene.camera = cam_obj

    # Configure Blender UI 3D Viewport to Material Preview so colors show IMMEDIATELY on open!
    for screen in bpy.data.screens:
        for area in screen.areas:
            if area.type == "VIEW_3D":
                for space in area.spaces:
                    if space.type == "VIEW_3D":
                        space.shading.type = "MATERIAL"
                        space.shading.use_scene_lights = False
                        space.shading.use_scene_world = False
                        space.region_3d.view_perspective = "PERSP"
                        space.region_3d.view_location = Vector((0.0, 0.0, -0.005))
                        space.region_3d.view_distance = 0.40
                        space.region_3d.view_rotation = direction.to_track_quat("-Z", "Y")


# ─── 10 Distinct Cute Grok-Style Bot Definitions ───
def build_bot_01_pink_orb():
    body = create_sphere_body("pod_body", 0.072, 0.068, 0.070)
    return body, "pill", 0.0175, 0.011, 1.12, -16.0, -0.088


def build_bot_02_blue_cloud():
    # Crisp fluffy 6-puff scalloped cloud matching the Grok reference!
    def r_cloud(th):
        # 6 puffy cloud scallops around a slightly wider horizontal cloud oval
        oval = 1.0 / math.sqrt((math.cos(th) / 1.15) ** 2 + (math.sin(th) / 0.88) ** 2)
        puffs = 0.13 * abs(math.cos(3.0 * (th - 0.18)))
        return oval * (0.88 + puffs)
    body = create_puffy_contour_body("pod_body", r_cloud, scale_xy=0.072, thickness_y=0.044)
    return body, "pill", 0.0175, 0.002, 1.04, 4.0, -0.082


def build_bot_03_violet_star():
    def r_star(th):
        return 0.78 + 0.21 * math.cos(4.0 * (th - math.pi / 4.0))
    body = create_puffy_contour_body("pod_body", r_star, scale_xy=0.079, thickness_y=0.039)
    return body, "happy", 0.0175, 0.002, 1.05, 8.0, -0.086


def build_bot_04_orange_tri():
    def r_tri(th):
        a = th - math.pi / 2.0
        n = 3.0
        sector = ((a % (2.0 * math.pi / n)) + (2.0 * math.pi / n)) % (2.0 * math.pi / n) - math.pi / n
        sharp = 0.62 / max(0.48, math.cos(sector))
        # Extra chubby rounded corners like the orange triangle in the Grok reference!
        return 0.82 / (((0.82 / sharp) ** 2.6 + 0.38) ** (1.0 / 2.6)) * 1.18
    body = create_puffy_contour_body("pod_body", r_tri, scale_xy=0.076, thickness_y=0.040)
    return body, "pill", 0.0145, -0.012, 0.96, -4.0, -0.084


def build_bot_05_silver_drop():
    def r_drop(th):
        s = math.sin(th)
        top_peak = (max(s, 0.0) ** 3.3) * 0.28
        waist = max(s, 0.0) * (1.0 - abs(s)) * 0.20
        return 0.78 + top_peak - waist
    body = create_puffy_contour_body("pod_body", r_drop, scale_xy=0.076, thickness_y=0.048)
    return body, "sleepy", 0.0150, 0.002, 1.05, 0.0, -0.084


def build_bot_06_mint_heart():
    # Chubby kawaii puffy 3D heart pillow (smooth parametric contour!)
    def r_heart(th):
        # Smooth plump heart silhouette pointing down (-Z = -pi/2)
        s = math.sin(th)
        c = math.cos(th)
        top_cleft = 0.34 * (max(s, 0.0) ** 6.0)
        upper_lobes = 0.24 * math.exp(-((abs(c) - 0.62) ** 2) / 0.14) * max(s + 0.35, 0.0)
        bottom_point = 0.14 * (max(-s, 0.0) ** 2.2)
        return 0.78 + upper_lobes + bottom_point - top_cleft
    body = create_puffy_contour_body("pod_body", r_heart, scale_xy=0.082, thickness_y=0.043)
    return body, "happy", 0.0170, 0.004, 1.04, 0.0, -0.088


def build_bot_07_sunny_flower():
    def r_flower(th):
        return 0.80 + 0.17 * math.cos(5.0 * (th - math.pi / 2.0))
    body = create_puffy_contour_body("pod_body", r_flower, scale_xy=0.079, thickness_y=0.039)
    return body, "pill", 0.0165, 0.004, 1.02, 0.0, -0.088


def build_bot_08_coral_bean():
    # Plump squishy jelly-bean pillow (wider & chubbier!)
    elements = [
        (-0.024, 0.0,  0.020, 0.056, 1.05, 0.86, 1.02),
        ( 0.004, 0.0, -0.002, 0.058, 1.08, 0.88, 1.04),
        ( 0.026, 0.0, -0.022, 0.054, 1.06, 0.86, 1.02),
    ]
    body = create_metaball_body("pod_body", elements, resolution=0.0030, threshold=0.55)
    return body, "pill", 0.0170, 0.006, 1.04, -12.0, -0.086


def build_bot_09_cyan_hexagon():
    def r_hex(th):
        n = 6.0
        a = th - math.pi / 6.0
        sector = ((a % (2.0 * math.pi / n)) + (2.0 * math.pi / n)) % (2.0 * math.pi / n) - math.pi / n
        sharp = 0.84 / max(0.75, math.cos(sector))
        return 0.92 / (((0.92 / sharp) ** 4.0 + 0.14) ** (1.0 / 4.0)) * 1.02
    body = create_puffy_contour_body("pod_body", r_hex, scale_xy=0.078, thickness_y=0.042)
    return body, "pill", 0.0170, 0.004, 1.02, 0.0, -0.088


def build_bot_10_indigo_moon():
    # Smooth plump chubby crescent moon pillow (higher metaball density + lower threshold = silky smooth curve!)
    elements = []
    for k in range(11):
        u = (k / 10.0 - 0.5) * 2.0  # -1..+1
        ang = math.pi + u * 1.18
        rx = 0.044 * math.cos(ang) + 0.016
        rz = 0.054 * math.sin(ang)
        taper = 1.0 - 0.36 * (u * u)
        elements.append((rx, 0.0, rz, 0.042 * taper, 0.96, 0.86, 0.96))
    body = create_metaball_body("pod_body", elements, resolution=0.0026, threshold=0.55)
    return body, "sleepy", 0.0082, 0.002, 0.84, 0.0, -0.088


BOT_SPECS = [
    ("bot_01_pink_orb",      "Pink Orb",          "#FF1478", "#10B981", build_bot_01_pink_orb),
    ("bot_02_blue_cloud",    "Blue Cloud",        "#1688FF", "#38BDF8", build_bot_02_blue_cloud),
    ("bot_03_violet_star",   "Violet Clover Star","#9B70FF", "#A78BFA", build_bot_03_violet_star),
    ("bot_04_orange_tri",    "Orange Triangle",   "#FF780A", "#FBBF24", build_bot_04_orange_tri),
    ("bot_05_silver_drop",   "Silver Teardrop",   "#858B94", "#94A3B8", build_bot_05_silver_drop),
    ("bot_06_mint_heart",    "Mint Puffy Heart",  "#1AD99A", "#34D399", build_bot_06_mint_heart),
    ("bot_07_sunny_flower",  "Sunny Daisy",       "#FFC414", "#FBBF24", build_bot_07_sunny_flower),
    ("bot_08_coral_bean",    "Coral Bean",        "#FF5C58", "#FB7185", build_bot_08_coral_bean),
    ("bot_09_cyan_hexagon",  "Cyan Gem Cushion",  "#00C8E8", "#38BDF8", build_bot_09_cyan_hexagon),
    ("bot_10_indigo_moon",   "Indigo Crescent",   "#5B6BFF", "#818CF8", build_bot_10_indigo_moon),
]


def render_preview(out_png: str):
    scene = bpy.context.scene
    scene.render.engine = "BLENDER_EEVEE"
    scene.render.resolution_x = 480
    scene.render.resolution_y = 480
    scene.render.resolution_percentage = 100
    scene.render.film_transparent = False
    scene.render.image_settings.file_format = "PNG"
    scene.render.filepath = out_png
    bpy.ops.render.render(write_still=True)


def generate_all():
    results = []
    for slug, label, body_hex, ring_hex, builder in BOT_SPECS:
        clear_scene()
        body_mat = make_vinyl_material(f"Mat_{slug}", body_hex)
        eye_mat = make_eye_material()

        body, eye_style, eye_dx, eye_z, eye_scale, eye_tilt, ring_z = builder()
        body.data.materials.append(body_mat)

        eye_cx = -0.009 if slug == "bot_10_indigo_moon" else 0.0
        eyes = place_eyes_on_surface(
            body_obj=body,
            eye_style=eye_style,
            eye_dx=eye_dx,
            eye_z=eye_z,
            eye_scale=eye_scale,
            eye_tilt_deg=eye_tilt,
            eye_mat=eye_mat,
            eye_center_x=eye_cx,
        )
        ring_objs = add_subtle_status_ring(ring_z=ring_z, status_hex=ring_hex)

        # For Bot 10 (Indigo Crescent), add a cute floating golden mini-star orb in the crescent cove!
        extra_objs = []
        if slug == "bot_10_indigo_moon":
            star_mat = make_emissive_material("Mat_MoonCharm", "#FFD84D", strength=1.2)
            charm = create_sphere_body("pod_core_orb", 0.011, 0.011, 0.011)
            charm.location = (0.036, -0.008, 0.002)
            charm.data.materials.append(star_mat)
            extra_objs.append(charm)

        export_objs = [body] + eyes + ring_objs + extra_objs

        # Export clean GLB (mesh objects only — no camera/lights)
        bpy.ops.object.select_all(action="DESELECT")
        for o in export_objs:
            o.select_set(True)
        glb_path = os.path.join(GLB_DIR, f"{slug}.glb")
        bpy.ops.export_scene.gltf(
            filepath=glb_path,
            export_format="GLB",
            use_selection=True,
            export_apply=True,
            export_yup=True,
        )

        # Add studio lighting, camera & Material Preview viewport shading, then save .blend
        add_studio_rig(body_hex)
        blend_path = os.path.join(BLEND_DIR, f"{slug}.blend")
        bpy.ops.wm.save_as_mainfile(filepath=blend_path)

        # Render quick Eevee preview PNG for QA contact sheet
        png_path = os.path.join(PREVIEW_DIR, f"{slug}.png")
        try:
            render_preview(png_path)
        except Exception as exc:
            print(f"[warn] preview render failed for {slug}: {exc}")

        tri_count = sum(len(o.data.polygons) for o in export_objs if o.type == "MESH")
        glb_kb = os.path.getsize(glb_path) / 1024.0
        results.append((slug, label, tri_count, glb_kb, blend_path, glb_path))
        print(f"OK {slug:22s} | {label:18s} | polys={tri_count:5d} | glb={glb_kb:6.1f} KB")

    print(f"\nGenerated {len(results)} bots successfully!")


if __name__ == "__main__":
    generate_all()
