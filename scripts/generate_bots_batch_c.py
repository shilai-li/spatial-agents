#!/usr/bin/env python3
"""
Generate Batch C (bots 21-25) cute squishy 3D bot models in Blender 5.3.1:
  - Individual .blend files: assets/blender/bots/bot_21_*.blend .. bot_25_*.blend
  - Individual .glb files:   app/src/main/assets/models/bots/bot_21_*.glb .. bot_25_*.glb

Pure and simple design: NO pod_status_ring, NO pod_beacon, NO rings or bases.
Only the cute squishy body mesh(es) and the two glossy black eye objects named
`blob_eye_left` and `blob_eye_right` raycast onto the front (-Y in Blender,
exports +Z in glTF Y-up) surface.

Run with:
  /usr/bin/blender -b --python scripts/generate_bots_batch_c.py
"""

import math
import os
import bpy
import bmesh
from mathutils import Euler, Quaternion, Vector

REPO_ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
BLEND_DIR = os.path.join(REPO_ROOT, "assets", "blender", "bots")
GLB_DIR = os.path.join(REPO_ROOT, "app", "src", "main", "assets", "models", "bots")

os.makedirs(BLEND_DIR, exist_ok=True)
os.makedirs(GLB_DIR, exist_ok=True)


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
            bsdf.inputs["Coat Roughness"].default_value = 0.22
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


def recenter_mesh_to_origin(obj):
    bpy.context.view_layer.update()
    bbox = [Vector(c) for c in obj.bound_box]
    center = sum(bbox, Vector((0.0, 0.0, 0.0))) / 8.0
    mesh = obj.data
    for v in mesh.vertices:
        v.co -= center
    mesh.update()
    bpy.context.view_layer.update()


def create_puffy_contour_body(
    name: str,
    radius_fn,
    scale_xy: float = 0.075,
    thickness_y: float = 0.044,
    aspect_x: float = 1.0,
    aspect_z: float = 1.0,
    seg_u: int = 96,
    seg_v: int = 30,
):
    """
    Build a smooth, manifold, puffy 3D pillow mesh facing -Y (front) in Blender coordinates.
    Contour lives in XZ plane; Y is front(-)/back(+) pillow thickness.
    """
    bm = bmesh.new()
    rings = []
    back_pole = bm.verts.new((0.0, thickness_y, 0.0))
    front_pole = bm.verts.new((0.0, -thickness_y, 0.0))

    for j in range(1, seg_v):
        lat = (j / seg_v - 0.5) * math.pi
        c = math.cos(lat)
        s = math.sin(lat)
        xz_scale = max(c, 0.0) ** 0.70
        y_val = -math.copysign(abs(s) ** 0.72, s) * thickness_y
        ring = []
        for i in range(seg_u):
            th = (i / seg_u) * math.pi * 2.0
            r = radius_fn(th) * scale_xy
            x = math.cos(th) * r * xz_scale * aspect_x
            z = math.sin(th) * r * xz_scale * aspect_z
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
    recenter_mesh_to_origin(obj)
    set_smooth(obj)
    return obj


def create_metaball_body(name: str, elements, resolution: float = 0.0024, threshold: float = 0.56):
    """
    Build a seamless, ultra-organic puffy 3D mesh from Blender metaballs.
    elements: list of (x, y, z, radius, scale_x, scale_y, scale_z[, rot_y_deg])
    """
    mb = bpy.data.metaballs.new(name + "_mb")
    mb.resolution = resolution
    mb.render_resolution = resolution
    mb.threshold = threshold

    for spec in elements:
        x, y, z, radius, sx, sy, sz = spec[:7]
        rot_y_deg = spec[7] if len(spec) > 7 else 0.0
        el = mb.elements.new(type="ELLIPSOID")
        el.co = (x, y, z)
        el.radius = radius
        el.size_x = sx
        el.size_y = sy
        el.size_z = sz
        if rot_y_deg != 0.0:
            q = Euler((0.0, math.radians(rot_y_deg), 0.0), "XYZ").to_quaternion()
            el.rotation = (q.w, q.x, q.y, q.z)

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

    recenter_mesh_to_origin(obj)

    mod = obj.modifiers.new("Smooth", "SMOOTH")
    mod.factor = 0.48
    mod.iterations = 5
    bpy.context.view_layer.objects.active = obj
    bpy.ops.object.modifier_apply(modifier="Smooth")
    recenter_mesh_to_origin(obj)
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


def create_arc_eye_mesh(name: str, arc_radius: float = 0.0110, tube_radius: float = 0.0040):
    """Cute curved ^ happy smiling eye arc facing -Y."""
    bm = bmesh.new()
    seg_u, seg_v = 20, 14
    rings = []
    for i in range(seg_u + 1):
        u = (i / seg_u) * math.pi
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


def place_eyes_on_surface(
    body_obj,
    eye_style: str,
    eye_dx: float,
    eye_z: float,
    eye_scale: float = 1.0,
    eye_tilt_deg: float = 0.0,
    eye_mat=None,
    eye_center_x: float = 0.0,
):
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
            raise RuntimeError(f"Eye ray_cast missed body for {body_obj.name} at x={ex}, z={ez}")

        eye_name = "blob_eye_left" if idx == 0 else "blob_eye_right"
        if eye_style == "happy":
            eye = create_arc_eye_mesh(eye_name, arc_radius=0.0108 * eye_scale, tube_radius=0.0040 * eye_scale)
            embed = 0.0007
        elif eye_style == "sleepy":
            eye = create_pill_eye_mesh(eye_name, radius=0.0046 * eye_scale, half_h=0.0068 * eye_scale, depth_scale=0.68)
            embed = 0.0009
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
    cam_obj.location = (0.045, -0.40, 0.045)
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
                        space.region_3d.view_distance = 0.38
                        space.region_3d.view_rotation = direction.to_track_quat("-Z", "Y")


# ─── Batch C (Bots 21-25) Cute Squishy Bot Definitions ───
def build_bot_21_magenta_butterfly():
    """Soft puffy rounded magenta 2-wing butterfly cushion (#E879F9), happy ^ ^ eyes."""
    def r_butterfly(th):
        ax = abs(math.cos(th))
        s = math.sin(th)
        side_ang = math.atan2(s, ax)  # -pi/2 (bottom cleft) .. +pi/2 (top cleft)
        # Full plump rounded upper wings + cozy smaller lower wings
        upper_wing = 0.56 * math.exp(-((side_ang - 0.52) / 0.56) ** 2)
        lower_wing = 0.36 * math.exp(-((side_ang + 0.72) / 0.48) ** 2)
        # Gentle soft waist between upper and lower wings
        waist_dip = -0.10 * math.exp(-((side_ang + 0.14) / 0.24) ** 2)
        base = 0.52 + 0.04 * math.cos(side_ang)
        return base + upper_wing + lower_wing + waist_dip

    body = create_puffy_contour_body(
        "pod_body",
        r_butterfly,
        scale_xy=0.074,
        thickness_y=0.044,
        aspect_x=1.02,
        aspect_z=1.04,
    )
    return body, "happy", 0.0185, -0.004, 1.02, 0.0


def build_bot_22_gold_crown():
    """Chubby rounded golden-amber 3-peak soft crown puff (#FBBF24), vertical pill eyes."""
    def r_crown(th):
        # Angle from top (+Z = 0, bottom = +/-pi)
        a = ((th - math.pi / 2.0 + math.pi) % (2.0 * math.pi)) - math.pi
        abs_a = abs(a)

        # Base rounded cushion
        base = 0.74
        # Center peak at a = 0
        mid_peak = 0.34 * math.exp(-((abs_a) / 0.24) ** 2)
        # Left & right crown peaks at a = +/-0.72 rad (~41 deg)
        side_peaks = 0.38 * math.exp(-((abs_a - 0.72) / 0.28) ** 2)
        # Soft scalloped valleys between center and side peaks
        valleys = -0.10 * math.exp(-((abs_a - 0.36) / 0.14) ** 2)
        # Smooth plump rounded bottom corners (convex plush pillow base, no bottom notch)
        bottom_corners = 0.14 * math.exp(-((abs_a - 2.34) / 0.48) ** 2)
        bottom_plump = 0.04 * math.exp(-((math.pi - abs_a) / 0.50) ** 2)
        return base + mid_peak + side_peaks + valleys + bottom_corners + bottom_plump

    body = create_puffy_contour_body(
        "pod_body",
        r_crown,
        scale_xy=0.074,
        thickness_y=0.045,
        aspect_x=1.12,
        aspect_z=0.98,
    )
    return body, "pill", 0.0190, -0.012, 1.04, 0.0


def build_bot_23_ice_penguin():
    """Smooth pear-shaped glacier-ice pebble with soft flipper nubs (#67E8F9), vertical pill eyes."""
    elements = [
        # Plump rounded pear tummy
        ( 0.000,  0.000, -0.024, 0.072, 1.06, 0.94, 0.96,   0.0),
        # Smooth cozy mid-chest blend
        ( 0.000,  0.000,  0.008, 0.064, 0.96, 0.92, 1.00,   0.0),
        # Fuller cute round head dome so eyes sit comfortably with wide margins
        ( 0.000,  0.000,  0.036, 0.055, 0.96, 0.92, 0.96,   0.0),
        # Cute short soft flipper nubs tucked gently against the pear sides
        (-0.056, -0.002, -0.010, 0.027, 0.78, 0.64, 1.28,  22.0),
        ( 0.056, -0.002, -0.010, 0.027, 0.78, 0.64, 1.28, -22.0),
    ]
    body = create_metaball_body("pod_body", elements, resolution=0.0024, threshold=0.52)
    return body, "pill", 0.0170, 0.012, 1.02, 0.0


def build_bot_24_crimson_apple():
    """Plump dimpled candy-apple red cushion (#F43F5E), happy ^ ^ eyes."""
    def r_apple(th):
        s = math.sin(th)
        c = math.cos(th)
        # Soft juicy apple top dimple (gentle, not a deep V)
        top_dimple = 0.19 * (max(s, 0.0) ** 10.0)
        shoulders = 0.13 * math.exp(-((abs(c) - 0.52) ** 2) / 0.16) * max(s + 0.30, 0.0)
        cheeks = 0.04 * math.exp(-((s - 0.10) / 0.48) ** 2)
        bottom_taper = -0.04 * max(-s, 0.0)
        bottom_dimple = 0.07 * (max(-s, 0.0) ** 10.0)
        return 0.85 + shoulders + cheeks + bottom_taper - top_dimple - bottom_dimple

    body = create_puffy_contour_body(
        "pod_body",
        r_apple,
        scale_xy=0.076,
        thickness_y=0.052,
        aspect_x=0.99,
        aspect_z=1.06,
    )
    return body, "happy", 0.0185, -0.003, 1.06, 0.0


def build_bot_25_plum_owl():
    """Soft rounded plum-purple cushion with gentle ear tufts (#A855F7), sleepy - - eyes."""
    def r_owl(th):
        # Angle from top (+Z = 0, bottom = +/-pi)
        a = ((th - math.pi / 2.0 + math.pi) % (2.0 * math.pi)) - math.pi
        abs_a = abs(a)
        s = math.sin(th)

        base = 0.85
        # Cozy rounded owl belly
        belly = 0.06 * math.exp(-((s + 0.22) / 0.58) ** 2)
        # Two gentle rounded ear tufts peeking softly at upper corners
        ear_tufts = 0.22 * math.exp(-((abs_a - 0.62) / 0.23) ** 2)
        # Soft gentle brow curve between the tufts
        brow = -0.05 * math.exp(-(abs_a / 0.30) ** 2)
        return base + belly + ear_tufts + brow

    body = create_puffy_contour_body(
        "pod_body",
        r_owl,
        scale_xy=0.075,
        thickness_y=0.048,
        aspect_x=1.01,
        aspect_z=1.02,
    )
    return body, "sleepy", 0.0195, 0.008, 1.12, 0.0


BOT_SPECS = [
    ("bot_21_magenta_butterfly", "Magenta Butterfly", "#E879F9", build_bot_21_magenta_butterfly),
    ("bot_22_gold_crown",        "Gold Crown",        "#FBBF24", build_bot_22_gold_crown),
    ("bot_23_ice_penguin",       "Ice Penguin",       "#67E8F9", build_bot_23_ice_penguin),
    ("bot_24_crimson_apple",     "Crimson Apple",     "#F43F5E", build_bot_24_crimson_apple),
    ("bot_25_plum_owl",          "Plum Owl",          "#A855F7", build_bot_25_plum_owl),
]


def generate_all():
    bpy.context.preferences.filepaths.save_version = 0
    results = []
    for slug, label, body_hex, builder in BOT_SPECS:
        clear_scene()
        body_mat = make_vinyl_material(f"Mat_{slug}", body_hex, roughness=0.38, coat=0.14)
        eye_mat = make_eye_material()

        body, eye_style, eye_dx, eye_z, eye_scale, eye_tilt = builder()
        body.data.materials.append(body_mat)

        eyes = place_eyes_on_surface(
            body_obj=body,
            eye_style=eye_style,
            eye_dx=eye_dx,
            eye_z=eye_z,
            eye_scale=eye_scale,
            eye_tilt_deg=eye_tilt,
            eye_mat=eye_mat,
        )

        export_objs = [body] + eyes

        # Export clean GLB (mesh objects only — no camera/lights, no rings/beacons)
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

        bpy.context.view_layer.update()
        dims = body.dimensions
        tri_count = sum(len(o.data.polygons) for o in export_objs if o.type == "MESH")
        glb_kb = os.path.getsize(glb_path) / 1024.0
        blend_kb = os.path.getsize(blend_path) / 1024.0
        results.append((slug, label, tri_count, dims, glb_kb, blend_kb, blend_path, glb_path))
        print(
            f"OK {slug:24s} | {label:18s} | dims=({dims.x:.3f}, {dims.y:.3f}, {dims.z:.3f}) m "
            f"| polys={tri_count:5d} | glb={glb_kb:6.1f} KB | blend={blend_kb:6.1f} KB"
        )

    print(f"\nGenerated {len(results)} Batch C bots successfully!")


if __name__ == "__main__":
    generate_all()
