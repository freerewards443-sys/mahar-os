#!/usr/bin/env python3
"""
gen_cars.py - Velocity Rush detailed procedural 3D cars (Godot 4).

Generates assets/cars/<id>.glb for all 7 garage cars. Each GLB has named
nodes: Body (merged detailed geometry) + WheelFL/FR/RL/RR (own meshes,
origin at axle centre so Godot can spin + steer them) and named materials
(Paint / Glass / Chrome / Trim / Tyre / Rim / Headlight / Taillight / ...)
so the game can repaint Paint and brighten Taillight on braking.

Car convention: front = +Z, Y up, metres, ground at y=0.
Run: PYTHONPATH=$HOME/.local/lib/python3.12/site-packages python3 gen_cars.py
"""
import json, math, os, struct, sys

try:
    import pygltflib
except ImportError:
    sys.path.insert(0, os.path.expanduser("~/.local/lib/python3.12/site-packages"))
    import pygltflib
from pygltflib import (GLTF2, Scene, Node, Mesh, Primitive, Material,
                       PbrMetallicRoughness, Accessor, BufferView, Buffer)

HERE = os.path.dirname(os.path.abspath(__file__))
OUT = os.path.normpath(os.path.join(HERE, "..", "assets", "cars"))


def C(hexstr):
    h = hexstr.lstrip("#")
    out = []
    for i in (0, 2, 4):
        c = int(h[i:i + 2], 16) / 255.0
        out.append(c / 12.92 if c <= 0.04045 else ((c + 0.055) / 1.055) ** 2.4)
    return tuple(out)


# material name -> (colour, metallic, roughness, emissive or None)
def materials(paint_hex, stripe_hex):
    return {
        "Paint":     (C(paint_hex), 0.85, 0.24, None),
        "PaintDark": (tuple(v * 0.55 for v in C(paint_hex)), 0.85, 0.30, None),
        "Glass":     (C("0d2233"), 0.90, 0.07, None),
        "Chrome":    (C("d7dde3"), 0.65, 0.28, None),
        "Trim":      (C("15181c"), 0.35, 0.55, None),
        "Tyre":      (C("101214"), 0.00, 0.92, None),
        "Rim":       (C("c9ced6"), 0.55, 0.34, None),
        "RimDark":   (C("2b2f36"), 0.90, 0.30, None),
        "Headlight": (C("fff3c4"), 0.20, 0.15, (1.0, 0.90, 0.55)),
        "Taillight": (C("a30d18"), 0.20, 0.20, (0.85, 0.05, 0.08)),
        "Stripe":    (C(stripe_hex), 0.70, 0.28, None),
        "Plate":     (C("f2f4f6"), 0.10, 0.45, None),
        "LightRed":  (C("d61f1f"), 0.20, 0.20, (1.0, 0.08, 0.08)),
        "LightBlue": (C("1450d8"), 0.20, 0.20, (0.10, 0.30, 1.0)),
        "TaxiSign":  (C("ffd600"), 0.10, 0.35, (0.9, 0.75, 0.05)),
        "Interior":  (C("23262b"), 0.00, 0.85, None),
    }


def Ry(d):
    a = math.radians(d); c, s = math.cos(a), math.sin(a)
    return ((c, 0, s), (0, 1, 0), (-s, 0, c))


def Rx(d):
    a = math.radians(d); c, s = math.cos(a), math.sin(a)
    return ((1, 0, 0), (0, c, -s), (0, s, c))


def Rz(d):
    a = math.radians(d); c, s = math.cos(a), math.sin(a)
    return ((c, -s, 0), (s, c, 0), (0, 0, 1))


def mm(A, B):
    return tuple(tuple(sum(A[i][k] * B[k][j] for k in range(3))
                       for j in range(3)) for i in range(3))


def apply(R, p):
    return tuple(sum(R[i][k] * p[k] for k in range(3)) for i in range(3))


class Builder:
    """Merged flat-shaded geometry, one bucket per material name."""

    def __init__(self):
        self.buckets = {}

    def poly(self, pts, mat):
        if len(pts) < 3:
            return
        ax, ay, az = (pts[1][i] - pts[0][i] for i in range(3))
        bx, by, bz = (pts[2][i] - pts[0][i] for i in range(3))
        nx, ny, nz = ay * bz - az * by, az * bx - ax * bz, ax * by - ay * bx
        ln = math.sqrt(nx * nx + ny * ny + nz * nz)
        if ln < 1e-9:
            return
        n = (nx / ln, ny / ln, nz / ln)
        pos, nor, idx = self.buckets.setdefault(mat, ([], [], []))
        base = len(pos) // 3
        for p in pts:
            pos.extend(p); nor.extend(n)
        for i in range(1, len(pts) - 1):
            idx.extend((base, base + i, base + i + 1))

    def box(self, centre, size, mat, pitch=0.0, yaw=0.0, roll=0.0):
        cx, cy, cz = centre
        sx, sy, sz = (s / 2.0 for s in size)
        corners = [(-sx, -sy, -sz), (sx, -sy, -sz), (sx, sy, -sz), (-sx, sy, -sz),
                   (-sx, -sy, sz), (sx, -sy, sz), (sx, sy, sz), (-sx, sy, sz)]
        rot = mm(Ry(yaw), mm(Rx(pitch), Rz(roll)))
        corners = [(cx + x, cy + y, cz + z)
                   for x, y, z in (apply(rot, p) for p in corners)]
        for f in ((4, 5, 6, 7), (1, 0, 3, 2), (5, 1, 2, 6),
                  (0, 4, 7, 3), (7, 6, 2, 3), (0, 1, 5, 4)):
            self.poly([corners[i] for i in f], mat)

    def cyl(self, centre, r, height, mat, seg=18, pitch=0.0, yaw=0.0, roll=0.0,
            r_top=None, cap=True):
        """Cylinder along local +Y then rotated."""
        rot = mm(Ry(yaw), mm(Rx(pitch), Rz(roll)))
        rt = r if r_top is None else r_top
        rings = []
        for rr, y in ((r, -height / 2), (rt, height / 2)):
            ring = []
            for i in range(seg):
                a = 2 * math.pi * i / seg
                p = apply(rot, (rr * math.cos(a), y, rr * math.sin(a)))
                ring.append((centre[0] + p[0], centre[1] + p[1], centre[2] + p[2]))
            rings.append(ring)
        bot, top = rings
        for i in range(seg):
            j = (i + 1) % seg
            self.poly([bot[i], bot[j], top[j], top[i]], mat)
        if cap:
            self.poly(list(reversed(top)), mat)
            self.poly(bot, mat)

    def loft(self, sections, mat):
        """Sculpted body: sections = [(z, half_width, y_bot, y_top, top_frac)].
        Octagonal cross-sections lofted front-to-back = tapered, bevelled
        panels instead of a plain box."""
        rings = []
        for z, hw, yb, yt, tf in sections:
            cham = min(0.16, (yt - yb) * 0.35)
            pts = [(-hw, yb + cham * 0.7, z), (-hw, yt - cham, z),
                   (-hw * tf, yt, z), (hw * tf, yt, z),
                   (hw, yt - cham, z), (hw, yb + cham * 0.7, z),
                   (hw * 0.80, yb, z), (-hw * 0.80, yb, z)]
            rings.append(pts)
        for a, b in zip(rings, rings[1:]):
            for i in range(8):
                j = (i + 1) % 8
                self.poly([a[i], a[j], b[j], b[i]], mat)
        self.poly(list(reversed(rings[0])), mat)
        self.poly(rings[-1], mat)


# ---------------------------------------------------------------- car specs
# L length, W width, belt = body top height, cab_h cabin height above belt,
# cab_z cabin centre, cab_len, wheel_r, ground clearance via body y_bot
CARS = [
    dict(id="hatch", paint="e03131", stripe="ffffff", L=4.15, W=1.82, belt=0.86,
         cab_h=0.52, cab_z=-0.28, cab_len=2.05, wheel_r=0.33, kind="hatch"),
    dict(id="sedan", paint="1971c2", stripe="d7dde3", L=4.70, W=1.86, belt=0.88,
         cab_h=0.50, cab_z=-0.22, cab_len=2.20, wheel_r=0.34, kind="sedan"),
    dict(id="taxi", paint="ffd43b", stripe="15181c", L=4.70, W=1.86, belt=0.88,
         cab_h=0.52, cab_z=-0.22, cab_len=2.20, wheel_r=0.34, kind="taxi"),
    dict(id="police", paint="f4f6f8", stripe="1450d8", L=4.75, W=1.90, belt=0.88,
         cab_h=0.50, cab_z=-0.22, cab_len=2.20, wheel_r=0.35, kind="police"),
    dict(id="suv", paint="21262b", stripe="ffd600", L=4.80, W=1.98, belt=1.08,
         cab_h=0.62, cab_z=-0.30, cab_len=2.75, wheel_r=0.40, kind="suv"),
    dict(id="gt", paint="7048e8", stripe="ffffff", L=4.72, W=1.92, belt=0.84,
         cab_h=0.46, cab_z=-0.34, cab_len=2.00, wheel_r=0.35, kind="gt"),
    dict(id="racer", paint="f76707", stripe="15181c", L=4.85, W=2.02, belt=0.78,
         cab_h=0.44, cab_z=-0.38, cab_len=1.90, wheel_r=0.36, kind="racer"),
]


def build_wheel(r, width, sport):
    b = Builder()
    # tyre (axis X: cylinder +Y rotated roll 90)
    b.cyl((0, 0, 0), r, width, "Tyre", seg=26, roll=90)
    # sidewall rings + rim barrel both faces
    for sx in (-1, 1):
        x = sx * (width / 2 - 0.012)
        b.cyl((x, 0, 0), r * 0.62, 0.03, "RimDark", seg=22, roll=90)
        b.cyl((x + sx * 0.012, 0, 0), r * 0.30, 0.035, "Rim", seg=16, roll=90)
        # 5 spokes
        for k in range(5):
            a = math.radians(k * 72)
            cy, cz = math.sin(a) * r * 0.42, math.cos(a) * r * 0.42
            b.box((x + sx * 0.016, cy, cz), (0.035, r * 0.62, r * 0.20),
                  "Rim" if not sport else "Chrome", pitch=-math.degrees(a))
        # hub cap
        b.cyl((x + sx * 0.03, 0, 0), r * 0.13, 0.04, "Trim", seg=12, roll=90)
    return b


def build_car(spec):
    L, W, belt = spec["L"], spec["W"], spec["belt"]
    hw = W / 2
    kind = spec["kind"]
    sport = kind in ("hatch", "gt", "racer")
    b = Builder()
    hl = L / 2
    nose_y = belt - (0.30 if kind == "racer" else 0.22)
    # ---- main body loft (rear -> front)
    b.loft([
        (-hl,        hw * 0.90, 0.30, belt - 0.06, 0.86),
        (-hl + 0.35, hw * 0.99, 0.20, belt,        0.88),
        (-L * 0.18,  hw,        0.17, belt,        0.90),
        (L * 0.16,   hw,        0.17, belt - 0.02, 0.90),
        (hl - 0.62,  hw * 0.97, 0.19, nose_y + 0.13, 0.86),
        (hl - 0.14,  hw * 0.90, 0.24, nose_y,      0.80),
        (hl,         hw * 0.78, 0.34, nose_y - 0.10, 0.72),
    ], "Paint")
    # lower body shadow band + side skirts
    for sx in (-1, 1):
        b.box((sx * (hw - 0.015), 0.30, 0), (0.05, 0.22, L * 0.72), "PaintDark")
        b.box((sx * (hw + 0.005), 0.17, 0), (0.06, 0.10, L * 0.66), "Trim")
    # ---- cabin: glass loft + painted roof + pillars
    cz, cl, ch = spec["cab_z"], spec["cab_len"], spec["cab_h"]
    chw = hw * (0.86 if kind == "suv" else 0.80)
    roof_y = belt + ch
    b.loft([
        (cz - cl / 2,        chw * 0.88, belt - 0.06, belt + ch * 0.42, 0.80),
        (cz - cl / 2 + 0.42, chw,        belt - 0.06, roof_y - 0.05,   0.86),
        (cz + cl * 0.18,     chw,        belt - 0.06, roof_y - 0.02,   0.88),
        (cz + cl / 2 - 0.30, chw * 0.94, belt - 0.06, belt + ch * 0.52, 0.82),
        (cz + cl / 2,        chw * 0.82, belt - 0.06, belt + 0.10,     0.78),
    ], "Glass")
    # roof panel (paint) following cabin top
    b.box((0, roof_y + 0.015, cz - cl * 0.06),
          (chw * 1.72, 0.07, cl * 0.72), "Paint", pitch=1.5)
    # chrome window surround strip at beltline
    for sx in (-1, 1):
        b.box((sx * (chw + 0.012), belt + 0.035, cz),
              (0.035, 0.05, cl * 0.92), "Chrome")
    # ---- hood sculpt lines + stripes
    if sport or kind == "police":
        for sx in (-1, 1):
            b.box((sx * 0.21, nose_y + 0.115, hl - 0.78),
                  (0.24, 0.018, 1.35), "Stripe", pitch=-7)
            b.box((sx * 0.21, roof_y + 0.06, cz - cl * 0.06),
                  (0.30, 0.025, cl * 0.70), "Stripe")
    # ---- front: grille, headlights, bumper, splitter, plate
    b.box((0, 0.52, hl - 0.015), (W * 0.52, 0.20, 0.07), "Trim")
    for i in range(5):  # grille slats
        b.box((0, 0.45 + i * 0.04, hl + 0.025), (W * 0.48, 0.018, 0.02), "Chrome")
    for sx in (-1, 1):
        b.box((sx * hw * 0.66, nose_y - 0.10, hl - 0.10),
              (0.52, 0.15, 0.30), "Trim", pitch=-8, yaw=sx * -10)
        b.box((sx * hw * 0.66, nose_y - 0.085, hl - 0.045),
              (0.46, 0.10, 0.16), "Headlight", pitch=-8, yaw=sx * -10)
        b.cyl((sx * hw * 0.66, 0.34, hl - 0.02), 0.075, 0.05, "Headlight",
              seg=14, pitch=90)  # fog lamp
    b.box((0, 0.30, hl - 0.06), (W * 0.94, 0.20, 0.22), "PaintDark")
    b.box((0, 0.20, hl + 0.02), (W * (1.0 if kind == "racer" else 0.86),
          0.07, 0.30), "Trim")  # splitter / lower lip
    b.box((0, 0.42, hl + 0.03), (0.52, 0.15, 0.03), "Plate")
    # ---- rear: light bar, bumper, diffuser, exhausts, plate
    b.box((0, belt - 0.17, -hl + 0.01), (W * 0.82, 0.14, 0.07), "Trim")
    b.box((0, belt - 0.17, -hl - 0.015), (W * 0.78, 0.09, 0.05), "Taillight")
    b.box((0, 0.34, -hl + 0.03), (W * 0.95, 0.26, 0.20), "PaintDark")
    b.box((0, 0.55, -hl - 0.02), (0.54, 0.16, 0.03), "Plate")
    exh = [-0.62, -0.42, 0.42, 0.62] if kind in ("gt", "racer") else [0.55]
    for ex in exh:
        b.cyl((ex * hw, 0.24, -hl - 0.06), 0.055, 0.22, "Chrome",
              seg=12, pitch=90)
        b.cyl((ex * hw, 0.24, -hl - 0.16), 0.042, 0.03, "Trim",
              seg=12, pitch=90)
    if kind == "racer":  # diffuser fins
        for i in range(-2, 3):
            b.box((i * 0.24, 0.20, -hl - 0.04), (0.035, 0.20, 0.34), "Trim")
    # ---- sides: door lines, handles, mirrors, arch trims, indicators
    wb = L * 0.60
    for sx in (-1, 1):
        for dz in (-0.15, 0.95 if kind != "hatch" else 0.75):
            b.box((sx * (hw + 0.006), belt - 0.28, cz + dz - 0.4),
                  (0.02, 0.52, 0.025), "PaintDark")  # door shut line
        for dz in (0.55, -0.55):
            if kind == "hatch" and dz < 0:
                continue
            b.box((sx * (hw + 0.02), belt - 0.16, cz + dz),
                  (0.04, 0.045, 0.24), "Chrome")  # handle
        # mirror on stalk
        b.box((sx * (hw + 0.07), belt + 0.10, cz + cl / 2 - 0.42),
              (0.16, 0.04, 0.05), "Trim")
        b.box((sx * (hw + 0.16), belt + 0.17, cz + cl / 2 - 0.42),
              (0.07, 0.17, 0.26), "Paint")
        b.box((sx * (hw + 0.20), belt + 0.17, cz + cl / 2 - 0.42),
              (0.02, 0.13, 0.21), "Glass")
        b.box((sx * (hw + 0.01), belt - 0.24, hl - 0.85),
              (0.03, 0.07, 0.20), "TaxiSign")  # side indicator
        for wz in (wb / 2, -wb / 2):  # dark wheel-arch discs
            b.cyl((sx * (hw - 0.04), spec["wheel_r"], wz), spec["wheel_r"] + 0.10,
                  0.10, "Trim", seg=22, roll=90)
    # ---- kind extras
    if kind == "hatch":  # roof spoiler
        b.box((0, roof_y + 0.10, cz - cl / 2 - 0.05), (W * 0.78, 0.05, 0.34),
              "Trim", pitch=10)
    if kind in ("gt", "racer"):  # rear wing
        wy = belt + (0.42 if kind == "racer" else 0.30)
        for sx in (-1, 1):
            b.box((sx * hw * 0.62, (belt + wy) / 2, -hl + 0.28),
                  (0.06, wy - belt + 0.1, 0.30), "Trim", pitch=-8)
            b.box((sx * hw * 0.98, wy + 0.02, -hl + 0.22),
                  (0.04, 0.24, 0.52), "Trim")  # endplate
        b.box((0, wy + 0.06, -hl + 0.22), (W * 1.0, 0.05, 0.46),
              "Trim" if kind == "racer" else "Paint", pitch=9)
    if kind == "taxi":
        b.box((0, roof_y + 0.16, cz), (0.72, 0.20, 0.34), "TaxiSign")
        b.box((0, roof_y + 0.16, cz), (0.76, 0.07, 0.38), "Trim")
        for sx in (-1, 1):  # checker stripe
            for i in range(9):
                if i % 2 == 0:
                    b.box((sx * (hw + 0.008), 0.52, -1.55 + i * 0.38),
                          (0.025, 0.17, 0.34), "Trim")
    if kind == "police":
        b.box((0, roof_y + 0.13, cz), (1.15, 0.10, 0.42), "Trim")
        b.box((-0.30, roof_y + 0.22, cz), (0.52, 0.13, 0.36), "LightRed")
        b.box((0.30, roof_y + 0.22, cz), (0.52, 0.13, 0.36), "LightBlue")
        for sx in (-1, 1):  # blue side band + door shield
            b.box((sx * (hw + 0.008), 0.55, -0.1), (0.025, 0.30, L * 0.78), "Stripe")
            b.cyl((sx * (hw + 0.02), belt - 0.30, cz + 0.25), 0.17, 0.03,
                  "TaxiSign", seg=18, roll=90)
        b.box((0, 0.42, hl + 0.06), (W * 0.80, 0.16, 0.10), "Trim")  # push bar
    if kind == "suv":
        for sx in (-1, 1):  # roof rails + running boards
            b.box((sx * chw * 0.78, roof_y + 0.10, cz - 0.1),
                  (0.07, 0.07, cl * 0.86), "Chrome")
            b.box((sx * (hw + 0.06), 0.24, 0), (0.16, 0.06, L * 0.52), "Trim")
        b.box((0, belt + 0.28, -hl + 0.02), (W * 0.70, 0.34, 0.06), "Glass")
    if kind == "sedan":  # chrome trunk strip
        b.box((0, belt - 0.05, -hl - 0.01), (W * 0.72, 0.05, 0.04), "Chrome")
    # antenna fin
    b.box((0, roof_y + 0.09, cz - cl * 0.38), (0.05, 0.13, 0.30), "Paint",
          pitch=-14)
    wheels = {}
    r = spec["wheel_r"]
    for name, sx, wz in (("WheelFL", -1, wb / 2), ("WheelFR", 1, wb / 2),
                         ("WheelRL", -1, -wb / 2), ("WheelRR", 1, -wb / 2)):
        wheels[name] = (build_wheel(r, 0.27 if kind != "suv" else 0.31, sport),
                        (sx * (hw - 0.13), r, wz))
    return b, wheels


def write_glb(path, spec, body, wheels):
    mats = materials(spec["paint"], spec["stripe"])
    blob = bytearray()
    views, accessors, gltf_mats, meshes, nodes = [], [], [], [], []
    mat_index = {}

    def add_view(data, target):
        while len(blob) % 4:
            blob.append(0)
        off = len(blob); blob.extend(data)
        views.append(BufferView(buffer=0, byteOffset=off,
                                byteLength=len(data), target=target))
        return len(views) - 1

    def mat_idx(name):
        if name not in mat_index:
            colour, metallic, rough, emissive = mats[name]
            gltf_mats.append(Material(
                name=name,
                pbrMetallicRoughness=PbrMetallicRoughness(
                    baseColorFactor=[colour[0], colour[1], colour[2], 1.0],
                    metallicFactor=metallic, roughnessFactor=rough),
                emissiveFactor=list(emissive) if emissive else None,
                doubleSided=True))
            mat_index[name] = len(gltf_mats) - 1
        return mat_index[name]

    def add_mesh(builder, mesh_name):
        prims = []
        for mat in sorted(builder.buckets):
            pos, nor, idx = builder.buckets[mat]
            if not idx:
                continue
            pv = add_view(struct.pack("<%df" % len(pos), *pos), 34962)
            nv = add_view(struct.pack("<%df" % len(nor), *nor), 34962)
            iv = add_view(struct.pack("<%dI" % len(idx), *idx), 34963)
            xs, ys, zs = pos[0::3], pos[1::3], pos[2::3]
            accessors.append(Accessor(bufferView=pv, componentType=5126,
                                      count=len(pos) // 3, type="VEC3",
                                      min=[min(xs), min(ys), min(zs)],
                                      max=[max(xs), max(ys), max(zs)]))
            pa = len(accessors) - 1
            accessors.append(Accessor(bufferView=nv, componentType=5126,
                                      count=len(nor) // 3, type="VEC3"))
            na = len(accessors) - 1
            accessors.append(Accessor(bufferView=iv, componentType=5125,
                                      count=len(idx), type="SCALAR"))
            ia = len(accessors) - 1
            prims.append(Primitive(attributes={"POSITION": pa, "NORMAL": na},
                                   indices=ia, material=mat_idx(mat)))
        meshes.append(Mesh(name=mesh_name, primitives=prims))
        return len(meshes) - 1

    nodes.append(Node(name="Body", mesh=add_mesh(body, "Body")))
    for wname, (wb_, wpos) in wheels.items():
        nodes.append(Node(name=wname, mesh=add_mesh(wb_, wname),
                          translation=list(wpos)))
    root = Node(name="Car_" + spec["id"], children=list(range(len(nodes))))
    nodes.append(root)
    gltf = GLTF2(scene=0, scenes=[Scene(nodes=[len(nodes) - 1])], nodes=nodes,
                 meshes=meshes, materials=gltf_mats, accessors=accessors,
                 bufferViews=views, buffers=[Buffer(byteLength=len(blob))])
    gltf.set_binary_blob(bytes(blob))
    gltf.save_binary(path)


def main():
    os.makedirs(OUT, exist_ok=True)
    report = []
    for spec in CARS:
        body, wheels = build_car(spec)
        path = os.path.join(OUT, spec["id"] + ".glb")
        write_glb(path, spec, body, wheels)
        g = GLTF2().load_binary(path)
        tris = sum(g.accessors[p.indices].count // 3
                   for m in g.meshes for p in m.primitives)
        names = [n.name for n in g.nodes]
        assert "Body" in names and "WheelFL" in names and "WheelRR" in names
        assert any(m.name == "Paint" for m in g.materials)
        assert any(m.name == "Taillight" for m in g.materials)
        report.append({"id": spec["id"], "bytes": os.path.getsize(path),
                       "triangles": tris, "nodes": names,
                       "materials": [m.name for m in g.materials]})
    print(json.dumps(report, indent=1))


if __name__ == "__main__":
    main()
