#!/usr/bin/env python3
"""
Generate Batch A (bots 11-15) cute squishy 3D bot models in Blender 5.3.x:
  - Individual .blend files: assets/blender/bots/bot_11_*.blend .. bot_15_*.blend
  - Individual .glb files:   app/src/main/assets/models/bots/bot_11_*.glb .. bot_15_*.glb

Pure & simple design: ONLY the cute squishy body mesh (`pod_body`) and the two
separate glossy black eye objects (`blob_eye_left`, `blob_eye_right`) placed via
ray_cast onto the front (-Y in Blender, exports +Z in glTF Y-up) surface.
NO pod_status_ring, NO pod_beacon, NO upper/lower rings or bases.

Run with:
  /usr/bin/blender -b --python scripts/generate_bots_batch_a.py
Optional QA preview renders:
  /usr/bin/blender -b --python scripts/generate_bots_batch_a.py -- --preview-dir /path/to/previews
"""

import argparse
import math
import os
import sys
import bpy
import bmesh
from mathutils import Euler, Vector

REPO_ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
BLEND_DIR = os.path.join(REPO_ROOT, "assets", "blender", "bots")
GLB_DIR = os.path.join(REPO_ROOT, "app", "src", "main", "assets", "models", "bots")

os.makedirs(BLEND_DIR, exist_ok=True)
os.makedirs(GLB_DIR, exist_ok=True)


def parse_args():
    argv = sys.argv
    if "--" in argv:
        argv = argv[argv.index("--") + 1:]
    else:
        argv = []
    parser = argparse.ArgumentParser(description="Generate Spatial Agents bots batch A (11-15)")
    parser.add_argument("--preview-dir", type=str, default="", help="Optional directory to render PNG previews for QA")
    return parser.parse_args(argv)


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
    bpy.context.preferences.filepaths.save_version = 0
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


def make_vinyl_material(name: str, hex_color: str, roughness: float = 0.38, coat: float = 0.14):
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
            bsdf.inputs["Specular IOR Level"].default_value = 0.34
        if "Coat Weight" in bsdf.inputs:
            bsdf.inputs["Coat Weight"].default_value = coat
        if "Coat Roughness" in bsdf.inputs:
            bsdf.inputs["Coat Roughness"].default_value = 0.20
        if "Emission Color" in bsdf.inputs:
            bsdf.inputs["Emission Color"].default_value = lin
        if "Emission Strength" in bsdf.inputs:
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


def set_smooth(obj):
    mesh = obj.data
    mesh.polygons.foreach_set("use_smooth", [True] * len(mesh.polygons))
    mesh.update()


def center_and_normalize(obj, target_max_dim: float = None):
    """Center mesh vertices cleanly around bounding-box origin (0, 0, 0), optionally scaling to target_max_dim."""
    mesh = obj.data
    bpy.context.view_layer.update()
    xs = [v.co.x for v in mesh.vertices]
    ys = [v.co.y for v in mesh.vertices]
    zs = [v.co.z for v in mesh.vertices]
    cx = 0.5 * (min(xs) + max(xs))
    cy = 0.5 * (min(ys) + max(ys))
    cz = 0.5 * (min(zs) + max(zs))
    center = Vector((cx, cy, cz))

    scale = 1.0
    if target_max_dim is not None:
        max_dim = max(max(xs) - min(xs), max(ys) - min(ys), max(zs) - min(zs))
        if max_dim > 1e-6:
            scale = target_max_dim / max_dim

    for v in mesh.vertices:
        v.co = (v.co - center) * scale
    mesh.update()
    bpy.context.view_layer.update()
    return center, scale


def create_metaball_body(name: str, elements, resolution: float = 0.0024, threshold: float = 0.56,
                         smooth_iters: int = 4, target_max_dim: float = None):
    """
    Build a seamless, ultra-organic puffy 3D mesh from Blender metaballs.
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

    mod = obj.modifiers.new("Smooth", "SMOOTH")
    mod.factor = 0.45
    mod.iterations = smooth_iters
    bpy.context.view_layer.objects.active = obj
    bpy.ops.object.modifier_apply(modifier="Smooth")

    center_and_normalize(obj, target_max_dim=target_max_dim)
    set_smooth(obj)
    return obj


def create_puffy_contour_body(name: str, radius_fn, scale_xy: float = 0.072, thickness_y: float = 0.042,
                              belly_boost: float = 0.0, seg_u: int = 96, seg_v: int = 32,
                              target_max_dim: float = None):
    """
    Build a smooth, manifold, puffy 3D pillow mesh facing -Y (front) in Blender coordinates.
    Contour lives in XZ plane; Y is front(-)/back(+) pillow thickness.
    """
    bm = bmesh.new()
    rings = []
    pole_y = thickness_y + belly_boost
    back_pole = bm.verts.new((0.0, pole_y, 0.0))
    front_pole = bm.verts.new((0.0, -pole_y, 0.0))

    for j in range(1, seg_v):
        lat = (j / seg_v - 0.5) * math.pi  # -pi/2 (back +Y) .. 0 (rim) .. +pi/2 (front -Y)
        c = math.cos(lat)
        s = math.sin(lat)
        xz_scale = max(c, 0.0) ** 0.70
        # Optional extra plumpness near the center belly (abs(s) near 1)
        local_thick = thickness_y + belly_boost * (abs(s) ** 1.6)
        y_val = -math.copysign(abs(s) ** 0.72, s) * local_thick
        ring = []
        for i in range(seg_u):
            th = (i / seg_u) * math.pi * 2.0
            r = radius_fn(th) * scale_xy
            x = math.cos(th) * r * xz_scale
            z = math.sin(th) * r * xz_scale
            ring.append(bm.verts.new((x, y_val, z)))
        rings.append(ring)

    first_ring = rings[0]
    for i in range(seg_u):
        ni = (i + 1) % seg_u
        bm.faces.new((back_pole, first_ring[ni], first_ring[i]))

    for r_idx in range(len(rings) - 1):
        r0 = rings[r_idx]
        r1 = rings[r_idx + 1]
        for i in range(seg_u):
            ni = (i + 1) % seg_u
            bm.faces.new((r0[i], r0[ni], r1[ni], r1[i]))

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
    center_and_normalize(obj, target_max_dim=target_max_dim)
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
            raise RuntimeError(f"Eye ray_cast missed body {body_obj.name} at x={ex:.4f}, z={ez:.4f}")

        eye_name = "blob_eye_left" if idx == 0 else "blob_eye_right"
        if eye_style == "happy":
            eye = create_arc_eye_mesh(eye_name, arc_radius=0.0110 * eye_scale, tube_radius=0.0040 * eye_scale)
            embed = 0.0005
        else:
            eye = create_pill_eye_mesh(eye_name, radius=0.0076 * eye_scale, half_h=0.0082 * eye_scale, depth_scale=0.65)
            embed = 0.0012

        out_n = normal.normalized()
        if out_n.y > 0:
            out_n = -out_n
        rot_quat = Vector((0.0, -1.0, 0.0)).rotation_difference(out_n)
        eye.location = loc + out_n * embed

        tilt_q = Euler((0.0, math.radians(eye_tilt_deg), 0.0), "XYZ").to_quaternion()
        eye.rotation_mode = "QUATERNION"
        eye.rotation_quaternion = rot_quat @ tilt_q

        if eye_mat:
            eye.data.materials.append(eye_mat)
        created.append(eye)
    return created


def add_studio_rig():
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
    direction = Vector((0.0, 0.0, 0.0)) - cam_obj.location
    cam_obj.rotation_euler = direction.to_track_quat("-Z", "Y").to_euler()
    bpy.context.collection.objects.link(cam_obj)
    bpy.context.scene.camera = cam_obj

    for screen in bpy.data.screens:
        for area in screen.areas:
            if area.type == "VIEW_3D":
                for space in area.spaces:
                    if space.type == "VIEW_3D":
                        space.shading.type = "MATERIAL"
                        space.shading.use_scene_lights = False
                        space.shading.use_scene_world = False
                        space.region_3d.view_perspective = "PERSP"
                        space.region_3d.view_location = Vector((0.0, 0.0, 0.0))
                        space.region_3d.view_distance = 0.40
                        space.region_3d.view_rotation = direction.to_track_quat("-Z", "Y")


# ─── Batch A (Bots 11-15) Builders ───

def build_bot_11_peach_dumpling():
    """
    Plump warm-peach mochi dumpling / pinched bao bun (#FF9E7D), happy ^ ^ eyes.
    Squat chubby mochi cheeks tapering up into a softly pleated pinched top knot.
    """
    bm = bmesh.new()
    seg_u, seg_v = 96, 52
    rings = []

    def profile_rz(t: float):
        # t in [0, 1]: 0 = bottom center, 1 = top pinched nub tip
        # Broad soft bottom, full chubby lower belly, gentle waist pinch at t~0.83, cute top tuft
        if t <= 0.80:
            u = t / 0.80  # 0..1 along main dumpling body
            # Smooth plump bun dome with flattened cushy base
            ang = u * math.pi * 0.92
            r_base = math.sin(ang) ** 0.78
            # Extra lower-belly plumpness around u=0.38
            belly = 1.0 + 0.14 * math.exp(-((u - 0.36) ** 2) / 0.07)
            r = 0.064 * r_base * belly
            # Softly flattened bottom rising smoothly to crown
            z = -0.044 + 0.092 * (0.5 - 0.5 * math.cos(u * math.pi)) ** 0.88
            # Pinch gently near u -> 1.0
            pinch = 1.0 - 0.32 * (max(0.0, (u - 0.72) / 0.28) ** 2.0)
            r *= pinch
        else:
            # Cute rounded pinched dumpling top knot (t in 0.80..1.0)
            w = (t - 0.80) / 0.20  # 0..1
            r_neck = 0.064 * (math.sin(math.pi * 0.92) ** 0.78) * (1.0 - 0.32)
            # Flare slightly into a cute little rounded bun tuft then close smoothly at top
            flare = 1.0 + 0.28 * math.sin(w * math.pi * 0.85)
            close = math.cos(w * math.pi * 0.5) ** 0.75
            r = r_neck * flare * close
            z = 0.048 + 0.020 * (math.sin(w * math.pi * 0.5) ** 0.92)
        return r, z

    bot_pole = bm.verts.new((0.0, 0.0, -0.044))
    top_pole = bm.verts.new((0.0, 0.0, 0.068))

    for j in range(1, seg_v):
        t = j / seg_v
        r_base, z_base = profile_rz(t)
        # Subtle 7-pleat bao gathers on upper shoulder & top knot (zero on front face cheeks!)
        pleat_env = math.exp(-((t - 0.72) ** 2) / 0.028)
        knot_env = math.exp(-((t - 0.87) ** 2) / 0.008)
        ring = []
        for i in range(seg_u):
            th = (i / seg_u) * math.pi * 2.0
            # Gentle swirling bao pleats
            swirl = th + 0.45 * t
            pleat = math.cos(7.0 * swirl)
            r = r_base * (1.0 + 0.055 * pleat_env * pleat + 0.065 * knot_env * pleat)
            z = z_base + 0.0018 * pleat_env * pleat
            x = math.cos(th) * r * 1.03
            y = math.sin(th) * r * 0.93
            ring.append(bm.verts.new((x, y, z)))
        rings.append(ring)

    for i in range(seg_u):
        ni = (i + 1) % seg_u
        bm.faces.new((bot_pole, rings[0][ni], rings[0][i]))
    for r_idx in range(len(rings) - 1):
        r0, r1 = rings[r_idx], rings[r_idx + 1]
        for i in range(seg_u):
            ni = (i + 1) % seg_u
            bm.faces.new((r0[i], r0[ni], r1[ni], r1[i]))
    for i in range(seg_u):
        ni = (i + 1) % seg_u
        bm.faces.new((rings[-1][i], rings[-1][ni], top_pole))

    bmesh.ops.recalc_face_normals(bm, faces=bm.faces)
    mesh = bpy.data.meshes.new("pod_body")
    bm.to_mesh(mesh)
    bm.free()

    body = bpy.data.objects.new("pod_body", mesh)
    bpy.context.collection.objects.link(body)
    center_and_normalize(body, target_max_dim=0.140)
    set_smooth(body)
    return body, "happy", 0.0195, -0.012, 0.96, 0.0, 0.0


def build_bot_12_lime_clover():
    """
    Chubby 3-leaf lucky lime-green clover (#4ADE80), vertical pill eyes.
    Three plump, pillowy rounded clover leaves at 90/210/330 deg + neat tiny curved stem nub.
    """
    elements = []
    # Plump, thick central cushion where the eyes rest cleanly
    elements.append((0.0, 0.0, 0.002, 0.038, 1.04, 1.28, 1.04))

    # 3 lush plump clover leaves (each leaf has soft twin heart-lobes + thick pillowy Y depth)
    for deg in (90.0, 210.0, 330.0):
        ang = math.radians(deg)
        ca, sa = math.cos(ang), math.sin(ang)
        for t_sign in (-1.0, 1.0):
            r_out = 0.041
            t_off = t_sign * 0.0135
            lx = ca * r_out - sa * t_off
            lz = sa * r_out + ca * t_off
            elements.append((lx, 0.0, lz, 0.0335, 1.00, 1.18, 1.00))
        # Inner leaf fullness
        elements.append((ca * 0.023, 0.0, sa * 0.023, 0.031, 0.98, 1.22, 0.98))

    # Neat tiny curved stem descending cleanly from the center-bottom cleft
    stem_pts = [
        (0.000, 0.0, -0.030, 0.0135),
        (0.002, 0.0, -0.043, 0.0115),
        (0.006, 0.0, -0.055, 0.0105),
        (0.013, 0.0, -0.063, 0.0100),
    ]
    for sx, sy, sz, sr in stem_pts:
        elements.append((sx, sy, sz, sr, 1.0, 1.12, 1.0))

    body = create_metaball_body(
        "pod_body",
        elements,
        resolution=0.0022,
        threshold=0.56,
        smooth_iters=4,
        target_max_dim=0.144,
    )
    return body, "pill", 0.0155, 0.005, 1.00, 0.0, 0.0


def build_bot_13_berry_ghost():
    """
    Adorable scalloped-hem lavender-berry ghostie (#C084FC), vertical pill eyes.
    Smooth plump dome head flowing into a cute 6-scallop ruffled ghostie skirt with soft closed underside.
    """
    bm = bmesh.new()
    seg_u, seg_v = 96, 56
    rings = []

    top_pole = bm.verts.new((0.0, 0.0, 0.068))
    bot_pole = bm.verts.new((0.0, 0.0, -0.049))

    for j in range(1, seg_v):
        t = j / seg_v  # 0 = top pole, 1 = bottom tucked pole
        ring = []
        for i in range(seg_u):
            th = (i / seg_u) * math.pi * 2.0
            scallop = math.cos(6.0 * (th + math.pi / 2.0))

            if t <= 0.42:
                u = t / 0.42
                ang = u * (math.pi * 0.5)
                r = 0.056 * (math.sin(ang) ** 0.86)
                z = 0.014 + 0.054 * math.cos(ang)
            elif t <= 0.78:
                u = (t - 0.42) / 0.36
                wave_env = u ** 1.55
                r = 0.056 + 0.009 * (u ** 1.15) + 0.0055 * wave_env * scallop
                z = 0.014 - 0.068 * u - 0.0105 * wave_env * scallop
            else:
                # Extra plush rounded hem rolling smoothly into closed underside
                u = (t - 0.78) / 0.22
                r_edge = 0.065 + 0.0055 * scallop
                # Slight outward round lip near u=0.18 before tucking in cleanly
                lip = 1.0 + 0.03 * math.sin(u * math.pi)
                r = r_edge * lip * (math.cos(u * math.pi * 0.5) ** 0.84)
                z_edge = -0.054 - 0.0105 * scallop
                # Smoothly dip around the rounded hem lip so scallops look plump & pillowy
                z_lip = -0.0065 * math.sin(u * math.pi)
                z = z_edge * ((1.0 - u) ** 1.15) + (-0.049) * (1.0 - (1.0 - u) ** 1.15) + z_lip

            x = math.cos(th) * r * 1.02
            y = math.sin(th) * r * 0.94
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
    mesh = bpy.data.meshes.new("pod_body")
    bm.to_mesh(mesh)
    bm.free()

    body = bpy.data.objects.new("pod_body", mesh)
    bpy.context.collection.objects.link(body)
    center_and_normalize(body, target_max_dim=0.142)
    set_smooth(body)
    return body, "pill", 0.0165, 0.014, 1.04, 0.0, 0.0


def build_bot_14_lemon_starfish():
    """
    Soft 5-arm plump lemon-yellow starfish (#FDE047), happy ^ ^ eyes.
    Distinct chubby rounded 5-arm starfish silhouette with cozy domed pillow belly.
    """
    def r_starfish(th):
        wave = 0.5 * (1.0 + math.cos(5.0 * (th - math.pi / 2.0)))
        return 0.59 + 0.41 * (wave ** 1.35)

    body = create_puffy_contour_body(
        "pod_body",
        r_starfish,
        scale_xy=0.076,
        thickness_y=0.038,
        belly_boost=0.010,
        seg_u=110,
        seg_v=32,
        target_max_dim=0.146,
    )
    return body, "happy", 0.0175, -0.005, 0.94, 0.0, 0.0


def build_bot_15_sky_whale():
    """
    Chubby rounded sky-blue baby whale-pebble with tiny cute tail nub (#38BDF8), pill eyes.
    Extra-plump rounded pebble whale body facing -Y, tiny stubby side flipper nubs, and
    a compact adorable dual-fluke tail nub peeking out cleanly at the back-right.
    """
    elements = [
        # Extra chubby rounded whale-pebble head & domed body (facing -Y)
        (-0.008, -0.010,  0.005, 0.062, 1.06, 1.12, 1.06),
        # Soft kawaii lower cheeks / plush flat-rounded whale belly
        (-0.008, -0.014, -0.012, 0.052, 1.12, 1.08, 0.80),
        # Compact rear pebble taper curving slightly right-back
        ( 0.012,  0.022, -0.002, 0.044, 0.96, 1.04, 0.92),
        ( 0.029,  0.036,  0.004, 0.028, 0.94, 0.94, 0.86),
        ( 0.040,  0.042,  0.012, 0.020, 0.94, 0.90, 0.86),
        # Tiny cute dual tail fluke nubs peeking out behind/beside right
        ( 0.048,  0.044,  0.024, 0.0175, 1.14, 0.68, 1.04),
        ( 0.054,  0.039,  0.006, 0.0165, 1.14, 0.68, 0.95),
        # Tiny tucked stubby side flipper nubs
        (-0.058, -0.004, -0.022, 0.0185, 1.05, 0.85, 0.65),
        ( 0.042, -0.004, -0.022, 0.0185, 1.05, 0.85, 0.65),
    ]
    body = create_metaball_body(
        "pod_body",
        elements,
        resolution=0.0022,
        threshold=0.56,
        smooth_iters=4,
        target_max_dim=0.146,
    )

    # Align eye_center_x to the whale's plump front forehead center (lowest-Y vertices)
    front_verts = sorted(body.data.vertices, key=lambda v: v.co.y)[:30]
    forehead_cx = sum(v.co.x for v in front_verts) / len(front_verts)
    return body, "pill", 0.0215, -0.006, 0.90, 0.0, forehead_cx


BOT_SPECS = [
    ("bot_11_peach_dumpling", "Peach Dumpling", "#FF9E7D", build_bot_11_peach_dumpling),
    ("bot_12_lime_clover",    "Lime Clover",    "#4ADE80", build_bot_12_lime_clover),
    ("bot_13_berry_ghost",    "Berry Ghostie",  "#C084FC", build_bot_13_berry_ghost),
    ("bot_14_lemon_starfish", "Lemon Starfish", "#FDE047", build_bot_14_lemon_starfish),
    ("bot_15_sky_whale",      "Sky Whale",      "#38BDF8", build_bot_15_sky_whale),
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


def generate_all(preview_dir: str = ""):
    if preview_dir:
        os.makedirs(preview_dir, exist_ok=True)

    results = []
    for slug, label, body_hex, builder in BOT_SPECS:
        clear_scene()
        body_mat = make_vinyl_material(f"Mat_{slug}", body_hex, roughness=0.38, coat=0.14)
        eye_mat = make_eye_material()

        body, eye_style, eye_dx, eye_z, eye_scale, eye_tilt, eye_cx = builder()
        body.data.materials.append(body_mat)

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

        # Pure and simple: ONLY body + left/right eye meshes (NO rings/beacons/bases)
        export_objs = [body] + eyes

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

        add_studio_rig()
        blend_path = os.path.join(BLEND_DIR, f"{slug}.blend")
        bpy.ops.wm.save_as_mainfile(filepath=blend_path)

        if preview_dir:
            png_path = os.path.join(preview_dir, f"{slug}.png")
            try:
                render_preview(png_path)
            except Exception as exc:
                print(f"[warn] preview render failed for {slug}: {exc}")

        dims = body.dimensions
        poly_count = sum(len(o.data.polygons) for o in export_objs if o.type == "MESH")
        glb_bytes = os.path.getsize(glb_path)
        blend_bytes = os.path.getsize(blend_path)
        results.append((slug, label, poly_count, dims, glb_bytes, blend_bytes, glb_path, blend_path))
        print(
            f"OK {slug:22s} | {label:15s} | dims=({dims.x:.3f}, {dims.y:.3f}, {dims.z:.3f})m "
            f"| polys={poly_count:5d} | glb={glb_bytes / 1024.0:6.1f} KB | blend={blend_bytes / 1024.0:6.1f} KB"
        )

    print(f"\nGenerated {len(results)} Batch A bots successfully!")


if __name__ == "__main__":
    args = parse_args()
    generate_all(preview_dir=args.preview_dir)
