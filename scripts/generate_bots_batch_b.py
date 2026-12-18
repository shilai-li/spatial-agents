#!/usr/bin/env python3
"""
Generate Batch B (bots 16-20) cute Grok-style squishy 3D bot models in Blender 5.3.1:
  - Individual .blend files: assets/blender/bots/bot_16_*.blend .. bot_20_*.blend
  - Individual .glb files:   app/src/main/assets/models/bots/bot_16_*.glb .. bot_20_*.glb
  - Preview renders in design/bot_previews/ for instant visual QA.

Pure & simple design: ONLY squishy body mesh(es) + two separate glossy black eye objects
named `blob_eye_left` and `blob_eye_right` placed via ray_cast onto the front (-Y in Blender,
exports +Z in glTF Y-up) surface. Zero rings, beacons, or bases.

Run with:
  /usr/bin/blender -b --python scripts/generate_bots_batch_b.py
"""

import math
import os
import bpy
import bmesh
from mathutils import Euler, Vector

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
            bsdf.inputs["Specular IOR Level"].default_value = 0.32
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


def recenter_meshes_together(objs):
    """Shift vertices of all mesh objects together so their combined bounding box is centered at (0,0,0)."""
    bpy.context.view_layer.update()
    mins = Vector((float("inf"), float("inf"), float("inf")))
    maxs = Vector((float("-inf"), float("-inf"), float("-inf")))
    for obj in objs:
        for corner in obj.bound_box:
            wc = obj.matrix_world @ Vector(corner)
            mins.x = min(mins.x, wc.x)
            mins.y = min(mins.y, wc.y)
            mins.z = min(mins.z, wc.z)
            maxs.x = max(maxs.x, wc.x)
            maxs.y = max(maxs.y, wc.y)
            maxs.z = max(maxs.z, wc.z)
    center = (mins + maxs) * 0.5
    for obj in objs:
        for v in obj.data.vertices:
            v.co -= center
        obj.data.update()
    bpy.context.view_layer.update()
    return maxs - mins


def create_puffy_contour_body(name: str, contour_fn, scale_xy: float = 0.072, thickness_y: float = 0.042,
                              seg_u: int = 96, seg_v: int = 30):
    """
    Build a smooth, manifold, puffy 3D pillow mesh facing -Y (front) in Blender coordinates.
    contour_fn(th) returns (cx, cz) in normalized contour coordinates.
    """
    bm = bmesh.new()
    rings = []
    back_pole = bm.verts.new((0.0, thickness_y, 0.0))
    front_pole = bm.verts.new((0.0, -thickness_y, 0.0))

    for j in range(1, seg_v):
        lat = (j / seg_v - 0.5) * math.pi  # -pi/2 (back +Y) .. 0 (rim) .. +pi/2 (front -Y)
        c = math.cos(lat)
        s = math.sin(lat)
        xz_scale = max(c, 0.0) ** 0.70
        y_val = -math.copysign(abs(s) ** 0.72, s) * thickness_y
        ring = []
        for i in range(seg_u):
            th = (i / seg_u) * math.pi * 2.0
            cx, cz = contour_fn(th)
            x = cx * scale_xy * xz_scale
            z = cz * scale_xy * xz_scale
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
    set_smooth(obj)
    return obj


def create_metaball_body(name: str, elements, resolution: float = 0.0026, threshold: float = 0.56,
                         smooth_iters: int = 4, recenter: bool = True):
    """
    Build a seamless, organic puffy 3D mesh from Blender metaballs.
    elements: list of (x, y, z, radius, sx, sy, sz) or (x, y, z, radius, sx, sy, sz, rot_y_deg)
    """
    mb = bpy.data.metaballs.new(name + "_mb")
    mb.resolution = resolution
    mb.render_resolution = resolution
    mb.threshold = threshold

    for item in elements:
        x, y, z, radius, sx, sy, sz = item[:7]
        rot_y_deg = item[7] if len(item) > 7 else 0.0
        el = mb.elements.new(type="ELLIPSOID")
        el.co = (x, y, z)
        el.radius = radius
        el.size_x = sx
        el.size_y = sy
        el.size_z = sz
        if rot_y_deg != 0.0:
            el.rotation = Euler((0.0, math.radians(rot_y_deg), 0.0), "XYZ").to_quaternion()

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

    if recenter:
        recenter_meshes_together([obj])

    if smooth_iters > 0:
        mod = obj.modifiers.new("Smooth", "SMOOTH")
        mod.factor = 0.45
        mod.iterations = smooth_iters
        bpy.context.view_layer.objects.active = obj
        bpy.ops.object.modifier_apply(modifier="Smooth")
    set_smooth(obj)
    return obj


def create_horizontal_capsule_body(name: str, half_len: float = 0.025, rx_cap: float = 0.047,
                                   ry: float = 0.044, rz: float = 0.048,
                                   seg_u: int = 56, seg_cap: int = 16, seg_mid: int = 10):
    """Build a chubby horizontal marshmallow capsule oriented along X, facing -Y."""
    bm = bmesh.new()
    rings = []

    left_pole = bm.verts.new((-(half_len + rx_cap), 0.0, 0.0))
    right_pole = bm.verts.new((half_len + rx_cap, 0.0, 0.0))

    # Build profile samples along X from left cap -> soft marshmallow barrel -> right cap
    profile = []
    # Left cap (excluding pole): phi from 1..seg_cap-1 mapped over (0, pi/2)
    for k in range(1, seg_cap):
        phi = (k / seg_cap) * (math.pi * 0.5)
        x = -half_len - rx_cap * math.cos(phi)
        r_scale = math.sin(phi)
        profile.append((x, r_scale))

    # Center barrel (clean C1-smooth transition from left cap to right cap, zero ripple)
    for k in range(seg_mid + 1):
        u = k / seg_mid  # 0..1
        x = -half_len + 2.0 * half_len * u
        profile.append((x, 1.0))

    # Right cap (excluding pole): phi from 1..seg_cap-1 mapped over (0, pi/2)
    for k in range(1, seg_cap):
        phi = (k / seg_cap) * (math.pi * 0.5)
        x = half_len + rx_cap * math.sin(phi)
        r_scale = math.cos(phi)
        profile.append((x, r_scale))

    for x, r_scale in profile:
        ring = []
        for i in range(seg_u):
            th = (i / seg_u) * math.pi * 2.0
            y = math.cos(th) * ry * r_scale
            z = math.sin(th) * rz * r_scale
            ring.append(bm.verts.new((x, y, z)))
        rings.append(ring)

    first_ring = rings[0]
    for i in range(seg_u):
        ni = (i + 1) % seg_u
        bm.faces.new((left_pole, first_ring[ni], first_ring[i]))

    for r_idx in range(len(rings) - 1):
        r0 = rings[r_idx]
        r1 = rings[r_idx + 1]
        for i in range(seg_u):
            ni = (i + 1) % seg_u
            bm.faces.new((r0[i], r0[ni], r1[ni], r1[i]))

    last_ring = rings[-1]
    for i in range(seg_u):
        ni = (i + 1) % seg_u
        bm.faces.new((last_ring[i], last_ring[ni], right_pole))

    bmesh.ops.recalc_face_normals(bm, faces=bm.faces)
    mesh = bpy.data.meshes.new(name)
    bm.to_mesh(mesh)
    bm.free()

    obj = bpy.data.objects.new(name, mesh)
    bpy.context.collection.objects.link(obj)
    set_smooth(obj)
    return obj


def create_pebble_body(name: str, rx: float = 0.068, ry: float = 0.056, rz: float = 0.057):
    """Smooth plump river-pebble / mochi drop slightly fuller near the base."""
    bm = bmesh.new()
    bmesh.ops.create_uvsphere(bm, u_segments=56, v_segments=36, radius=1.0)
    for v in bm.verts:
        z_norm = v.co.z  # -1..+1
        # Soft bottom fullness, gentle crown taper (organic pebble silhouette)
        belly = 1.0 - 0.08 * z_norm - 0.03 * (z_norm * z_norm)
        v.co.x *= rx * belly
        v.co.y *= ry * (0.97 - 0.04 * z_norm)
        # Slightly softer flat-ish cozy base
        z_scale = rz * (0.94 if z_norm < 0 else 1.04)
        v.co.z *= z_scale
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
    with matching surface normal orientation.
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
        elif eye_style == "sleepy":
            eye = create_pill_eye_mesh(eye_name, radius=0.0046 * eye_scale, half_h=0.0068 * eye_scale, depth_scale=0.68)
            embed = 0.0008
        else:
            eye = create_pill_eye_mesh(eye_name, radius=0.0076 * eye_scale, half_h=0.0082 * eye_scale, depth_scale=0.65)
            embed = 0.0012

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
    cam_obj.location = (0.055, -0.40, 0.045)
    direction = Vector((0.0, 0.0, 0.0)) - cam_obj.location
    cam_obj.rotation_euler = direction.to_track_quat("-Z", "Y").to_euler()
    bpy.context.collection.objects.link(cam_obj)
    bpy.context.scene.camera = cam_obj

    # Configure Blender UI 3D Viewport to Material Preview so colors show IMMEDIATELY on open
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
                        space.region_3d.view_distance = 0.38
                        space.region_3d.view_rotation = direction.to_track_quat("-Z", "Y")


# ─── Batch B (Bots 16–20) Definitions ───

def build_bot_16_rose_tulip(body_mat):
    """Soft rounded rose-pink 3-petal tulip puff (#FB7185), vertical pill eyes."""
    def contour_tulip(th):
        # Signed angle from top (+Z): 0 at top, +-pi/2 at sides, +-pi at bottom
        d = math.atan2(math.cos(th), math.sin(th))
        ad = abs(d)
        # Plump rounded chalice/cup base with soft lower cheeks
        cup = 0.84 + 0.09 * math.exp(-((ad - 1.55) ** 2) / 0.55)
        # Center tulip petal at d = 0
        center_petal = 0.25 * math.exp(-(d ** 2) / 0.070)
        # Two rounded side tulip petals at |d| = 0.78
        side_petals = 0.22 * math.exp(-((ad - 0.78) ** 2) / 0.105)
        # Soft rounded scallop valleys separating the 3 petals
        notches = -0.14 * math.exp(-((ad - 0.41) ** 2) / 0.024)
        r = cup + center_petal + side_petals + notches
        return math.cos(th) * r, math.sin(th) * r

    body = create_puffy_contour_body("pod_body", contour_tulip, scale_xy=0.070, thickness_y=0.043)
    recenter_meshes_together([body])
    body.data.materials.append(body_mat)
    return body, [], "pill", 0.0170, -0.008, 1.05, 0.0


def build_bot_17_teal_diamond(body_mat):
    """Squishy rounded-corner aqua-teal kite/lozenge (#2DD4BF), tilted pill eyes."""
    def contour_kite(th):
        # Smooth L^p superellipse diamond (p = 1.34 -> extra squishy rounded corners, clear kite/lozenge)
        p = 1.34
        a = 0.85
        b = 1.04
        c = math.cos(th)
        s = math.sin(th)
        denom = (abs(c) / a) ** p + (abs(s) / b) ** p
        r = denom ** (-1.0 / p)
        x = c * r
        # Subtle kite fullness: lift side corners slightly above vertical center
        z = s * r + 0.065 * (c * c)
        return x, z

    body = create_puffy_contour_body("pod_body", contour_kite, scale_xy=0.072, thickness_y=0.043)
    recenter_meshes_together([body])
    body.data.materials.append(body_mat)
    return body, [], "pill", 0.0160, 0.004, 1.04, -14.0


def build_bot_18_apricot_cat(body_mat):
    """Minimalist round apricot mochi orb with two soft rounded cat-ear nubs (#FB923C), happy ^ ^ eyes."""
    # Main chubby round mochi orb + two short, wide-based, soft rounded cat-ear nubs (~0.132 m)
    s = 1.12
    elements = [
        # (x, y, z, radius, sx, sy, sz, rot_y_deg)
        (0.0,       0.0, -0.006 * s, 0.088 * s, 1.07, 0.94, 0.96,   0.0),
        (-0.040 * s, 0.0,  0.041 * s, 0.036 * s, 0.92, 0.78, 0.98, -18.0),
        ( 0.040 * s, 0.0,  0.041 * s, 0.036 * s, 0.92, 0.78, 0.98,  18.0),
    ]
    body = create_metaball_body("pod_body", elements, resolution=0.0024, threshold=0.58, smooth_iters=4, recenter=True)
    body.data.materials.append(body_mat)
    return body, [], "happy", 0.0195, -0.010, 1.02, 0.0


def build_bot_19_periwinkle_pill(body_mat):
    """Chubby horizontal marshmallow capsule in periwinkle (#818CF8), sleepy - - eyes."""
    body = create_horizontal_capsule_body(
        "pod_body",
        half_len=0.025,
        rx_cap=0.047,
        ry=0.044,
        rz=0.049,
    )
    recenter_meshes_together([body])
    body.data.materials.append(body_mat)
    return body, [], "sleepy", 0.0210, 0.002, 1.10, 0.0


def create_sprout_mesh(name: str, base_z: float = 0.050):
    """Build a crisp, silky-smooth chubby vinyl sprout (short stem + two V-fanned teardrop leaves)."""
    bm = bmesh.new()

    def add_transformed_part(build_fn, rot_euler, offset):
        sub = bmesh.new()
        build_fn(sub)
        rot_m = Euler(rot_euler, "XYZ").to_matrix().to_4x4()
        for v in sub.verts:
            v.co = (rot_m @ v.co) + Vector(offset)
        vert_map = [bm.verts.new(v.co) for v in sub.verts]
        for f in sub.faces:
            bm.faces.new([vert_map[v.index] for v in f.verts])
        sub.free()

    # 1. Short chubby rounded stem rooted inside pebble crown
    def build_stem(sub):
        bmesh.ops.create_uvsphere(sub, u_segments=24, v_segments=16, radius=1.0)
        for v in sub.verts:
            v.co.x *= 0.0044
            v.co.y *= 0.0044
            v.co.z *= 0.0135

    add_transformed_part(build_stem, (0.0, 0.0, 0.0), (0.0, 0.0, base_z + 0.009))

    # 2. Chubby rounded teardrop leaf (elongated along +Z, wider mid-upper, gently tapered base)
    def make_leaf_builder(length: float, width: float, thick: float):
        def build_leaf(sub):
            bmesh.ops.create_uvsphere(sub, u_segments=28, v_segments=18, radius=1.0)
            for v in sub.verts:
                # Shift so bottom of leaf starts at z = 0 and tip is at z = length
                t = (v.co.z + 1.0) * 0.5  # 0 (stem base) .. 1 (rounded leaf tip)
                # Teardrop profile: snug at base, plump in middle-upper, soft rounded tip
                profile = 0.68 + 0.38 * math.sin(t * math.pi * 0.85)
                v.co.x *= width * profile
                v.co.y *= thick * profile
                v.co.z = t * length
        return build_leaf

    # Left cute leaf fanned outward (-46 deg around Y -> leans toward -X)
    add_transformed_part(
        make_leaf_builder(length=0.026, width=0.0095, thick=0.0062),
        (0.0, math.radians(-46.0), math.radians(8.0)),
        (-0.001, 0.0, base_z + 0.015),
    )
    # Right cute leaf fanned outward (+42 deg around Y -> leans toward +X, slightly taller)
    add_transformed_part(
        make_leaf_builder(length=0.029, width=0.0102, thick=0.0065),
        (0.0, math.radians(42.0), math.radians(-8.0)),
        (0.001, 0.0, base_z + 0.016),
    )

    bmesh.ops.recalc_face_normals(bm, faces=bm.faces)
    mesh = bpy.data.meshes.new(name)
    bm.to_mesh(mesh)
    bm.free()

    obj = bpy.data.objects.new(name, mesh)
    bpy.context.collection.objects.link(obj)
    set_smooth(obj)
    return obj


def build_bot_20_emerald_sprout(body_mat):
    """Plump emerald pebble with a tiny cute rounded leaf/sprout nub on top (#10B981), vertical pill eyes."""
    body = create_pebble_body("pod_body", rx=0.067, ry=0.056, rz=0.056)
    body.data.materials.append(body_mat)

    sprout_mat = make_vinyl_material("Mat_bot_20_sprout", "#34D399", roughness=0.38, coat=0.14)
    sprout = create_sprout_mesh("pod_sprout", base_z=0.049)
    sprout.data.materials.append(sprout_mat)

    # Center pebble + sprout together cleanly at origin (0, 0, 0)
    recenter_meshes_together([body, sprout])
    return body, [sprout], "pill", 0.0170, -0.012, 1.05, 0.0


BOT_SPECS = [
    ("bot_16_rose_tulip",      "Rose Tulip Puff",      "#FB7185", build_bot_16_rose_tulip),
    ("bot_17_teal_diamond",    "Teal Kite Lozenge",    "#2DD4BF", build_bot_17_teal_diamond),
    ("bot_18_apricot_cat",     "Apricot Mochi Cat",    "#FB923C", build_bot_18_apricot_cat),
    ("bot_19_periwinkle_pill", "Periwinkle Capsule",   "#818CF8", build_bot_19_periwinkle_pill),
    ("bot_20_emerald_sprout",  "Emerald Sprout Pebble","#10B981", build_bot_20_emerald_sprout),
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
    for slug, label, body_hex, builder in BOT_SPECS:
        clear_scene()
        body_mat = make_vinyl_material(f"Mat_{slug}", body_hex, roughness=0.38, coat=0.14)
        eye_mat = make_eye_material()

        body, extra_objs, eye_style, eye_dx, eye_z, eye_scale, eye_tilt = builder(body_mat)
        eyes = place_eyes_on_surface(
            body_obj=body,
            eye_style=eye_style,
            eye_dx=eye_dx,
            eye_z=eye_z,
            eye_scale=eye_scale,
            eye_tilt_deg=eye_tilt,
            eye_mat=eye_mat,
        )

        export_objs = [body] + extra_objs + eyes

        # Compute combined bounds for logging
        bpy.context.view_layer.update()
        mins = Vector((float("inf"), float("inf"), float("inf")))
        maxs = Vector((float("-inf"), float("-inf"), float("-inf")))
        for o in export_objs:
            for c in o.bound_box:
                wc = o.matrix_world @ Vector(c)
                mins.x, mins.y, mins.z = min(mins.x, wc.x), min(mins.y, wc.y), min(mins.z, wc.z)
                maxs.x, maxs.y, maxs.z = max(maxs.x, wc.x), max(maxs.y, wc.y), max(maxs.z, wc.z)
        dims = maxs - mins
        ctr = (mins + maxs) * 0.5

        # Export clean GLB (mesh objects only — no camera/lights, zero rings/beacons)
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
        add_studio_rig()
        blend_path = os.path.join(BLEND_DIR, f"{slug}.blend")
        bpy.ops.wm.save_as_mainfile(filepath=blend_path)

        # Render quick Eevee preview PNG for visual QA
        png_path = os.path.join(PREVIEW_DIR, f"{slug}.png")
        try:
            render_preview(png_path)
        except Exception as exc:
            print(f"[warn] preview render failed for {slug}: {exc}")

        tri_count = sum(len(o.data.polygons) for o in export_objs if o.type == "MESH")
        glb_kb = os.path.getsize(glb_path) / 1024.0
        blend_kb = os.path.getsize(blend_path) / 1024.0
        results.append((slug, label, tri_count, glb_kb, blend_kb, dims, ctr))
        print(
            f"OK {slug:24s} | polys={tri_count:5d} | glb={glb_kb:6.1f} KB | blend={blend_kb:6.1f} KB | "
            f"dims=({dims.x:.3f},{dims.y:.3f},{dims.z:.3f}) | ctr=({ctr.x:+.3f},{ctr.y:+.3f},{ctr.z:+.3f})"
        )

    print(f"\nGenerated {len(results)} Batch B bots successfully!")


if __name__ == "__main__":
    generate_all()
