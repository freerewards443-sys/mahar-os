#!/usr/bin/env python3
"""
gen_city_track.py - Velocity Rush 3D (Mahar Games) city + race circuit.

ONE single model: assets/city_track.glb (whole city + closed-loop circuit)
plus assets/track.json (waypoints / checkpoints / grid / collisions) and a
top-down layout preview at tools/track_preview.png.

Run:  PYTHONPATH=$HOME/.local/lib/python3.12/site-packages \
          python3 gen_city_track.py

Pipeline adapted from Panic Parcel tools/gen_city.py (merged-geometry
Builder, one bucket per colour, sRGB->linear C() conversion, deep saturated
v3.2 palette, pygltflib GLB writer). Panic Parcel files are not touched.

COORDINATE CONVENTIONS
  Y-up, metres, right-handed (glTF standard). City centred on origin.
  +X = east, +Z = south, -Z = north. City bounds |x|,|z| <= 200.
  Car forward = +Z local. yaw_deg: heading = (sin(yaw), 0, cos(yaw))
  (0 = south, 90 = east, 180 = north, 270 = west). Building fronts use the
  same convention (front = local +Z).
  Circuit: closed Catmull-Rom loop, start/finish on the south straight
  heading east, then north up the east side (chicane), west along the north,
  south down the west side (hairpin) back to the start. Waypoints are
  ordered in race direction, ~5 m apart, last connects back to first
  (first point NOT duplicated at the end).
Geometry: flat-shaded boxes/prisms/cylinders/cones/spheres + road ribbons,
one merged mesh per material colour, no textures. Deterministic (seeded RNG).
"""
import json, math, os, random, struct, sys

try:
    import pygltflib
except ImportError:
    sys.path.insert(0, os.path.expanduser("~/.local/lib/python3.12/site-packages"))
    import pygltflib
from pygltflib import (GLTF2, Scene, Node, Mesh, Primitive, Material,
                       PbrMetallicRoughness, Accessor, BufferView, Buffer)

RNG = random.Random(20261219)
HERE = os.path.dirname(os.path.abspath(__file__))
ASSETS = os.path.normpath(os.path.join(HERE, "..", "assets"))
BOUNDS = 200
TRACK_WIDTH = 15.0
HALF_W = TRACK_WIDTH / 2.0          # 7.5
KERB_OUT = HALF_W + 0.9             # kerbs 7.5 .. 8.4 from centreline

# Circuit control points (x, z), race direction. Start/finish = first point,
# on the south straight heading east. Adjusted from the design sketch so the
# spline's tightest corner radius stays >= ~20 m (chicane/hairpin included)
# and the start heading is due east; lap ~1085 m.
CONTROL = [(-100, 126), (-30, 128), (60, 128), (135, 105), (159, 42),
           (138, -5), (157, -60), (138, -122), (70, -142), (0, -122),
           (-58, -148), (-130, -128), (-160, -65), (-134, -12),
           (-158, 45), (-155, 88), (-146, 112), (-128, 122)]

# ---------------------------------------------------------------- colours
def C(hexstr):
    # glTF baseColorFactor is LINEAR; convert authored sRGB hex to linear
    # or Godot renders everything washed-out bright.
    h = hexstr.lstrip("#")
    out = []
    for i in (0, 2, 4):
        c = int(h[i:i+2], 16) / 255.0
        out.append(c / 12.92 if c <= 0.04045 else ((c + 0.055) / 1.055) ** 2.4)
    return tuple(out)

# Deep saturated palette (Panic Parcel v3.2 pass).
GRASS      = C("2e9e4f"); GRASS_D = C("1f7a3a"); GRASS_L = C("45b95e")
OUTER      = C("27854a"); ASPHALT = C("22262e"); SIDEWALK = C("a8adb5")
WHITE      = C("ffffff"); YELLOW  = C("ffcf1f"); CREAM    = C("ffe9bd")
GLASS      = C("14486b"); GLASS_L = C("5fc3e8"); DOOR_D   = C("5a3418")
TRUNK      = C("5f3a1e"); LEAF    = C("1e8a3c"); LEAF_L   = C("35b558")
LEAF_D     = C("14662a"); HEDGE   = C("1c7a34"); LAMP     = C("ffd76a")
METAL      = C("6c757d"); METAL_D = C("343a40"); BRICK    = C("a34a32")
ORANGE     = C("f76707"); ORANGE_D= C("d9480f"); TEAL     = C("099268")
MOSQUE_GR  = C("12805c"); GOLD    = C("f59f00"); RED      = C("d61f1f")
PATH_C     = C("d9c49a"); SAND    = C("e9d194"); GRAVEL   = C("cbb27f")
TYRE       = C("1b1e24"); PURPLE  = C("7048e8"); PINK     = C("e64980")
BLUE       = C("1971c2"); SKY     = C("4dabf7")
WALLS = [C(x) for x in ("ffb35c","ff7b7b","7ed957","4cc9f0","5b8cff","f15bb5",
                        "fee440","ff9e6d","52d273","ff8fab","4ecdc4","ffd166",
                        "6a8eae","f4a261","e76f51","9b5de5")]
ROOFS = [C(x) for x in ("c92a2a","155a9c","d9480f","1e7a34","5f3dc4",
                        "08707e","b81d5c","e67700","4a2f9e","8f123f")]
DOORS = [C(x) for x in ("6b4226","1971c2","c92a2a","2b8a3e","7048e8","e8590c")]
CARS  = [C(x) for x in ("e03131","1971c2","ffd43b","f8f9fa","212529","2f9e44",
                        "fd7e14","7048e8","0ca678","e64980","4dabf7","adb5bd")]
EMISSIVE = {LAMP: (1.0, 0.85, 0.45)}

# ---------------------------------------------------------------- builder
class Builder:
    """Merged flat-shaded geometry, one bucket per material colour."""
    def __init__(self):
        self.buckets = {}   # colour -> [positions, normals, indices]

    def _bucket(self, colour):
        return self.buckets.setdefault(colour, ([], [], []))

    def poly(self, pts, colour):
        """Add a convex polygon (CCW seen from outside), fan-triangulated."""
        if len(pts) < 3:
            return
        ax, ay, az = (pts[1][i] - pts[0][i] for i in range(3))
        bx, by, bz = (pts[2][i] - pts[0][i] for i in range(3))
        nx, ny, nz = ay*bz - az*by, az*bx - ax*bz, ax*by - ay*bx
        ln = math.sqrt(nx*nx + ny*ny + nz*nz)
        if ln < 1e-9:
            return
        n = (nx/ln, ny/ln, nz/ln)
        pos, nor, idx = self._bucket(colour)
        base = len(pos) // 3
        for p in pts:
            pos.extend(p); nor.extend(n)
        for i in range(1, len(pts) - 1):
            idx.extend((base, base + i, base + i + 1))

    def box(self, centre, size, colour, rot=None):
        cx, cy, cz = centre; sx, sy, sz = (s / 2.0 for s in size)
        corners = [(-sx,-sy,-sz),(sx,-sy,-sz),(sx,sy,-sz),(-sx,sy,-sz),
                   (-sx,-sy, sz),(sx,-sy, sz),(sx,sy, sz),(-sx,sy, sz)]
        if rot:
            corners = [apply(rot, p) for p in corners]
        corners = [(cx+x, cy+y, cz+z) for x, y, z in corners]
        for f in ((4,5,6,7),(1,0,3,2),(5,1,2,6),(0,4,7,3),(7,6,2,3),(0,1,5,4)):
            self.poly([corners[i] for i in f], colour)

    def cyl(self, centre, r_bot, r_top, height, colour, seg=10, rot=None,
            cap_top=True, cap_bot=False):
        """Cylinder along local +Y, centre = middle of the shaft."""
        rings = []
        for r, y in ((r_bot, -height/2), (r_top, height/2)):
            ring = []
            for i in range(seg):
                a = 2 * math.pi * i / seg
                p = (r * math.cos(a), y, r * math.sin(a))
                if rot: p = apply(rot, p)
                ring.append((centre[0]+p[0], centre[1]+p[1], centre[2]+p[2]))
            rings.append(ring)
        bot, top = rings
        for i in range(seg):
            j = (i + 1) % seg
            self.poly([bot[i], bot[j], top[j], top[i]], colour)
        if cap_top and r_top > 0.01:
            self.poly(list(reversed(top)), colour)
        if cap_bot and r_bot > 0.01:
            self.poly(bot, colour)

    def cone(self, centre, r, height, colour, seg=10):
        self.cyl(centre, r, 0.001, height, colour, seg=seg)

    def sphere(self, centre, r, colour, seg=9, rings=6, squash=1.0,
               hemisphere=False):
        lat_max = math.pi/2 if hemisphere else math.pi
        rows = []
        for ri in range(rings + 1):
            phi = lat_max * ri / rings          # 0 = top pole
            y = r * math.cos(phi) * squash
            rr = r * math.sin(phi)
            row = []
            for i in range(seg):
                a = 2 * math.pi * i / seg
                row.append((centre[0] + rr*math.cos(a), centre[1] + y,
                            centre[2] + rr*math.sin(a)))
            rows.append(row)
        for ri in range(rings):
            for i in range(seg):
                j = (i + 1) % seg
                quad = [rows[ri][i], rows[ri][j], rows[ri+1][j], rows[ri+1][i]]
                pts = []
                for p in quad:
                    if not pts or math.dist(p, pts[-1]) > 1e-6:
                        pts.append(p)
                if len(pts) > 2 and math.dist(pts[0], pts[-1]) < 1e-6:
                    pts.pop()
                self.poly(list(reversed(pts)), colour)
        if hemisphere:  # flat underside disc
            self.poly(rows[-1], colour)

B = Builder()

# ---------------------------------------------------------------- rotation
def Ry(deg):
    a = math.radians(deg); c, s = math.cos(a), math.sin(a)
    return ((c,0,s),(0,1,0),(-s,0,c))
def Rx(deg):
    a = math.radians(deg); c, s = math.cos(a), math.sin(a)
    return ((1,0,0),(0,c,-s),(0,s,c))
def Rz(deg):
    a = math.radians(deg); c, s = math.cos(a), math.sin(a)
    return ((c,-s,0),(s,c,0),(0,0,1))
def mm(A, Bm):
    return tuple(tuple(sum(A[i][k]*Bm[k][j] for k in range(3))
                       for j in range(3)) for i in range(3))
def apply(R, p):
    return tuple(sum(R[i][k]*p[k] for k in range(3)) for i in range(3))

def place(origin, yaw_deg, local):
    """World position of a local offset (front = +Z local) at yaw."""
    p = apply(Ry(yaw_deg), local)
    return (origin[0]+p[0], origin[1]+p[1], origin[2]+p[2])

def lbox(origin, yaw, local_centre, size, colour, pitch=0.0, roll=0.0):
    """Box in a local frame (front +Z, origin at ground centre)."""
    rot = Ry(yaw)
    if pitch: rot = mm(rot, Rx(pitch))
    if roll:  rot = mm(rot, Rz(roll))
    B.box(place(origin, yaw, local_centre), size, colour, rot)

def lcyl(origin, yaw, local_centre, r_bot, r_top, height, colour, seg=10,
         pitch=0.0, roll=0.0):
    rot = Ry(yaw)
    if pitch: rot = mm(rot, Rx(pitch))
    if roll:  rot = mm(rot, Rz(roll))
    B.cyl(place(origin, yaw, local_centre), r_bot, r_top, height, colour,
          seg=seg, rot=rot)

def yaw_of(dx, dz):
    """yaw_deg whose heading (sin,0,cos) points along (dx,dz)."""
    return math.degrees(math.atan2(dx, dz)) % 360.0

def gable_roof(origin, yaw, w, d, eave_y, h, colour):
    hw, hd = w/2, d/2
    A=(-hw,eave_y,-hd); Bb=(hw,eave_y,-hd); Cc=(hw,eave_y,hd); D=(-hw,eave_y,hd)
    R1=(-hw,eave_y+h,0); R2=(hw,eave_y+h,0)
    for face in ((D,Cc,R2,R1),(Bb,A,R1,R2),(Cc,Bb,R2),(A,D,R1)):
        B.poly([place(origin, yaw, p) for p in face], colour)

def pyramid_roof(origin, yaw, w, d, eave_y, h, colour):
    hw, hd = w/2, d/2
    cs = [(-hw,eave_y,-hd),(hw,eave_y,-hd),(hw,eave_y,hd),(-hw,eave_y,hd)]
    apex = (0, eave_y+h, 0)
    for i in range(4):
        B.poly([place(origin, yaw, cs[i]), place(origin, yaw, cs[(i+1)%4]),
                place(origin, yaw, apex)], colour)

def wall_window(origin, yaw, side, along, y, w, h, hw, hd,
                glass=GLASS_L, frame=WHITE):
    """Framed window on one wall of a building in its local frame."""
    if side in ("front", "back"):
        s = 1 if side == "front" else -1
        lbox(origin, yaw, (along, y, s*(hd+0.03)), (w+0.18, h+0.18, 0.10), frame)
        lbox(origin, yaw, (along, y, s*(hd+0.07)), (w, h, 0.10), glass)
        lbox(origin, yaw, (along, y, s*(hd+0.10)), (0.07, h, 0.06), frame)
    else:
        s = 1 if side == "right" else -1
        lbox(origin, yaw, (s*(hw+0.03), y, along), (0.10, h+0.18, w+0.18), frame)
        lbox(origin, yaw, (s*(hw+0.07), y, along), (0.10, h, w), glass)
        lbox(origin, yaw, (s*(hw+0.10), y, along), (0.06, h, 0.07), frame)

# ---------------------------------------------------------------- collisions
COLLISIONS = []        # [x, z, radius] -> track.json
COLLISION_KINDS = []   # parallel, for validation only

def add_collision(x, z, r, kind):
    COLLISIONS.append([round(float(x), 2), round(float(z), 2), round(float(r), 2)])
    COLLISION_KINDS.append(kind)

def footprint_collisions(origin, yaw, w, d, kind):
    """Cover a rotated rectangular footprint with a grid of circles."""
    nx = max(1, round(w / 7.0)); nz = max(1, round(d / 7.0))
    r = max(w / nx, d / nz) / 2.0 * 1.08
    for i in range(nx):
        for j in range(nz):
            lx = -w/2 + w*(i+0.5)/nx
            lz = -d/2 + d*(j+0.5)/nz
            p = place(origin, yaw, (lx, 0, lz))
            add_collision(p[0], p[2], r, kind)

BUILDING_RECTS = []    # (x, z, yaw, hw, hd) for prop rejection sampling
BUILDING_FOOTPRINTS = []  # (x, z, yaw, w, d, kind) for preview
BUILDING_COUNT = 0

def point_in_rects(x, z, margin=0.0):
    for (bx, bz, yaw, hw, hd) in BUILDING_RECTS:
        dx, dz = x-bx, z-bz
        if dx*dx + dz*dz > (hw+hd+margin+2)**2:
            continue
        lx, _, lz = apply(Ry(-yaw), (dx, 0, dz))
        if abs(lx) <= hw+margin and abs(lz) <= hd+margin:
            return True
    return False

# ---------------------------------------------------------------- circuit
def catmull_rom(p0, p1, p2, p3, t):
    t2, t3 = t*t, t*t*t
    return tuple(0.5*((2*p1[i]) + (-p0[i]+p2[i])*t
                      + (2*p0[i]-5*p1[i]+4*p2[i]-p3[i])*t2
                      + (-p0[i]+3*p1[i]-3*p2[i]+p3[i])*t3) for i in range(2))

def build_centerline():
    """Dense closed spline, resampled at uniform arc length.
    Returns (dense, lap_length): dense spacing ~2.5 m, dense[0] = start,
    waypoints are dense[::2] (~5 m)."""
    dense_raw = []
    n = len(CONTROL)
    for i in range(n):
        for k in range(400):
            dense_raw.append(catmull_rom(CONTROL[i-1], CONTROL[i],
                                         CONTROL[(i+1) % n],
                                         CONTROL[(i+2) % n], k/400.0))
    lap = sum(math.dist(dense_raw[i], dense_raw[(i+1) % len(dense_raw)])
              for i in range(len(dense_raw)))
    m = 2 * round(lap / 5.0)          # even: waypoints = every 2nd sample
    spacing = lap / m
    dense, ti, cum = [], 0, 0.0
    targets = [i * spacing for i in range(m)]
    seq = dense_raw + [dense_raw[0]]
    for a, b in zip(seq, seq[1:]):
        seg = math.dist(a, b)
        while ti < m and cum + seg >= targets[ti]:
            t = (targets[ti] - cum) / seg if seg > 0 else 0.0
            dense.append((a[0] + (b[0]-a[0])*t, a[1] + (b[1]-a[1])*t))
            ti += 1
        cum += seg
    assert len(dense) == m, (len(dense), m)
    return dense, lap

DENSE, LAP = build_centerline()
M = len(DENSE)
DS = LAP / M                        # dense spacing (~2.5 m)
WAYPOINTS = DENSE[::2]
N_WP = len(WAYPOINTS)

def tangent_at(i):
    a, b = DENSE[(i-1) % M], DENSE[(i+1) % M]
    dx, dz = b[0]-a[0], b[1]-a[1]
    ln = math.hypot(dx, dz) or 1.0
    return (dx/ln, dz/ln)

TANGENTS = [tangent_at(i) for i in range(M)]
# perp = tangent rotated +90 deg about Y: (hz, -hx). One side of the road;
# the other side is -perp. (Heading east, perp points north.)
PERPS = [(t[1], -t[0]) for t in TANGENTS]

def curvature(i):
    """(radius_m, outside_sign): outside = outside_sign * perp.
    Radius from the circumcircle through samples i-3, i, i+3."""
    a, b, c = DENSE[(i-3) % M], DENSE[i], DENSE[(i+3) % M]
    A, Bc, Cc = math.dist(b, c), math.dist(a, c), math.dist(a, b)
    area2 = abs((b[0]-a[0])*(c[1]-a[1]) - (b[1]-a[1])*(c[0]-a[0]))
    radius = A*Bc*Cc/(2.0*area2) if area2 > 1e-6 else 9999.0
    # centre of curvature is on +perp side when cross_y(a->b, b->c) > 0
    v1 = (b[0]-a[0], b[1]-a[1]); v2 = (c[0]-b[0], c[1]-b[1])
    cross_y = v1[1]*v2[0] - v1[0]*v2[1]
    outside_sign = -1.0 if cross_y > 0 else 1.0
    return radius, outside_sign

CURV = [curvature(i) for i in range(M)]
MIN_RADIUS = min(r for r, _ in CURV)

def sample_at_arc(s):
    """(point, tangent, perp) at arc length s from start (wraps)."""
    f = (s % LAP) / DS
    i = int(math.floor(f)) % M
    t = f - math.floor(f)
    a, b = DENSE[i], DENSE[(i+1) % M]
    p = (a[0] + (b[0]-a[0])*t, a[1] + (b[1]-a[1])*t)
    tan = TANGENTS[i]
    return p, tan, (tan[1], -tan[0])

def dist_to_track(x, z):
    """Distance to centreline polyline + nearest point. Exact segment scan
    over dense samples (fast enough for the rejection sampling below)."""
    best, best_p = 1e18, None
    for i in range(M):
        ax, az = DENSE[i]; bx, bz = DENSE[(i+1) % M]
        vx, vz = bx-ax, bz-az
        vv = vx*vx + vz*vz
        t = 0.0 if vv == 0 else max(0.0, min(1.0,
                                             ((x-ax)*vx + (z-az)*vz) / vv))
        px, pz = ax + vx*t, az + vz*t
        d2 = (x-px)**2 + (z-pz)**2
        if d2 < best:
            best, best_p = d2, (px, pz)
    return math.sqrt(best), best_p

def offset_point(i, off):
    p, q = DENSE[i], PERPS[i]
    return (p[0] + q[0]*off, p[1] + q[1]*off)

# ---------------------------------------------------------------- road mesh
def strip_segment(i, off_lo, off_hi, y_top, y_bot, colour, sides=True):
    """One dense segment of a ribbon strip between two centreline offsets.
    off_lo < off_hi (signed offsets along perp). Top face + side skirts."""
    j = (i + 1) % M
    hi_i, lo_i = offset_point(i, off_hi), offset_point(i, off_lo)
    hi_j, lo_j = offset_point(j, off_hi), offset_point(j, off_lo)
    B.poly([(hi_i[0], y_top, hi_i[1]), (lo_i[0], y_top, lo_i[1]),
            (lo_j[0], y_top, lo_j[1]), (hi_j[0], y_top, hi_j[1])], colour)
    if sides and y_top - y_bot > 0.005:
        # hi edge skirt (outward = +perp)
        B.poly([(hi_i[0], y_top, hi_i[1]), (hi_j[0], y_top, hi_j[1]),
                (hi_j[0], y_bot, hi_j[1]), (hi_i[0], y_bot, hi_i[1])], colour)
        # lo edge skirt (outward = -perp)
        B.poly([(lo_i[0], y_top, lo_i[1]), (lo_i[0], y_bot, lo_i[1]),
                (lo_j[0], y_bot, lo_j[1]), (lo_j[0], y_top, lo_j[1])], colour)

def flat_quad_local(origin, yaw, x0, x1, z0, z1, y, colour):
    """Horizontal quad in a local frame (x across, z along), CCW from above."""
    pts = [place(origin, yaw, (x0, y, z0)), place(origin, yaw, (x0, y, z1)),
           place(origin, yaw, (x1, y, z1)), place(origin, yaw, (x1, y, z0))]
    B.poly(pts, colour)

def build_ground():
    # outer apron (turbines / mountains sit on this) + foundation skirt:
    # thick slabs so no underside is ever visible at the edges.
    B.box((0, -1.66, 0), (760, 3.08, 760), OUTER)          # top y = -0.12
    B.box((0, -1.5, 0), (2*BOUNDS, 3.0, 2*BOUNDS), GRASS)  # top y = 0
    # varied lawn patches (kept clear of the circuit)
    rng = random.Random(777)
    placed, tries = 0, 0
    while placed < 46 and tries < 400:
        tries += 1
        x, z = rng.uniform(-188, 188), rng.uniform(-188, 188)
        if dist_to_track(x, z)[0] < 30:
            continue
        s = rng.uniform(16, 30)
        B.box((x, 0.012 + (placed % 7)*0.002, z), (s, 0.024, s*rng.uniform(0.7, 1.0)),
              GRASS_L if placed % 2 else GRASS_D, Ry(rng.uniform(0, 45)))
        placed += 1

def build_road():
    for i in range(M):
        # gravel run-off outside corners (under barriers / tyre stacks)
        radius, outside = CURV[i]
        if radius < 58:
            if outside > 0:
                strip_segment(i, KERB_OUT, KERB_OUT+2.8, 0.035, 0.0, GRAVEL,
                              sides=False)
            else:
                strip_segment(i, -KERB_OUT-2.8, -KERB_OUT, 0.035, 0.0, GRAVEL,
                              sides=False)
        # asphalt ribbon
        strip_segment(i, -HALF_W, HALF_W, 0.06, 0.0, ASPHALT)
        # red/white kerbs, alternating every ~5 m, slightly raised
        kerb_c = RED if (i // 2) % 2 == 0 else WHITE
        strip_segment(i, HALF_W, KERB_OUT, 0.16, 0.02, kerb_c)
        strip_segment(i, -KERB_OUT, -HALF_W, 0.16, 0.02, kerb_c)
        # white edge lines
        strip_segment(i, HALF_W-0.65, HALF_W-0.38, 0.085, 0.085, WHITE,
                      sides=False)
        strip_segment(i, -HALF_W+0.38, -HALF_W+0.65, 0.085, 0.085, WHITE,
                      sides=False)
        # yellow centre dashes (~2.5 m dash, ~5 m gap)
        if (i * DS) % 7.5 < DS:
            strip_segment(i, -0.18, 0.18, 0.085, 0.085, YELLOW, sides=False)

def build_start_finish(grid):
    """Checker strip at waypoint 0, gantry arch, grid slot markings."""
    start = WAYPOINTS[0]
    tan = TANGENTS[0]
    yaw = yaw_of(tan[0], tan[1])
    origin = (start[0], 0.0, start[1])
    # checker strip across the full road width (10 x 2 chequers of 1.5 m)
    for col in range(10):
        for row in range(2):
            x0 = -HALF_W + col*1.5
            z0 = -1.5 + row*1.5
            flat_quad_local(origin, yaw, x0, x0+1.5, z0, z0+1.5, 0.10,
                            WHITE if (col+row) % 2 == 0 else TYRE)
    # gantry: two colourful posts + beam + banner panel + flags
    for s in (-1, 1):
        lbox(origin, yaw, (s*9.8, 3.75, 0), (0.85, 7.5, 0.85),
             TEAL if s < 0 else ORANGE)
        lbox(origin, yaw, (s*9.8, 0.5, 0), (1.5, 1.0, 1.5), METAL_D)
        p = place(origin, yaw, (s*9.8, 0, 0))
        add_collision(p[0], p[2], 0.75, "gantry")
    lbox(origin, yaw, (0, 7.3, 0), (21.2, 1.5, 0.95), RED)
    lbox(origin, yaw, (0, 7.3, -0.55), (17.5, 1.15, 0.14), WHITE)  # banner
    for k in range(9):   # chequer band on the banner, facing approaching cars
        lbox(origin, yaw, (-7.6 + k*1.9, 7.3, -0.65), (1.7, 0.95, 0.06),
             TYRE if k % 2 == 0 else YELLOW)
    flag_cols = [RED, YELLOW, TEAL, PINK, SKY, MOSQUE_GR, ORANGE]
    for k in range(7):
        lbox(origin, yaw, (-8.4 + k*2.8, 8.55, 0), (1.5, 0.85, 0.08),
             flag_cols[k])
        lbox(origin, yaw, (-9.15 + k*2.8, 8.35, 0), (0.09, 1.25, 0.09), METAL_D)
    # grid slot markings (white outline boxes flat on the asphalt)
    for (gx, gz, gyaw) in grid:
        o = (gx, 0.0, gz)
        for s in (-1, 1):
            flat_quad_local(o, gyaw, s*1.35-0.11, s*1.35+0.11, -2.6, 2.6,
                            0.09, WHITE)
        flat_quad_local(o, gyaw, -1.46, 1.46, -2.71, -2.49, 0.09, WHITE)

def build_checkpoint_posts(checkpoints):
    cols = [YELLOW, TEAL, PINK, SKY, ORANGE, PURPLE, MOSQUE_GR, RED]
    for ci, wp_idx in enumerate(checkpoints):
        if wp_idx == 0:
            continue          # start gantry already marks checkpoint 0
        i = wp_idx * 2        # dense index of this waypoint
        p, q, tan = DENSE[i], PERPS[i], TANGENTS[i]
        yaw = yaw_of(tan[0], tan[1])
        for s in (-1, 1):
            x, z = p[0] + q[0]*s*8.9, p[1] + q[1]*s*8.9
            B.cyl((x, 2.5, z), 0.16, 0.13, 5.0, cols[ci % len(cols)], seg=8)
            B.sphere((x, 5.25, z), 0.42, cols[ci % len(cols)], seg=8, rings=5)
            # flag pointing outward, away from the road
            o = (x, 0.0, z)
            lbox(o, yaw, (s*0.85, 4.55, 0), (1.7, 0.8, 0.08),
                 cols[ci % len(cols)])
            add_collision(x, z, 0.45, "checkpoint")

def build_barriers_and_tyres():
    """Concrete barriers (red/white) + tyre stacks outside corners."""
    tyre_positions = []
    last_tyre_arc = -100.0
    for i in range(M):
        radius, outside = CURV[i]
        if radius >= 58:
            continue
        p, q, tan = DENSE[i], PERPS[i], TANGENTS[i]
        yaw = yaw_of(tan[0], tan[1])
        # barrier segment just outside the kerb
        bx, bz = p[0] + q[0]*outside*9.6, p[1] + q[1]*outside*9.6
        col = RED if (i // 2) % 2 == 0 else WHITE
        lbox((bx, 0.0, bz), yaw, (0, 0.48, 0), (0.6, 0.95, DS+0.15), col)
        lbox((bx, 0.0, bz), yaw, (0, 1.02, 0), (0.68, 0.16, DS+0.15), METAL_D)
        if i % 2 == 0:
            add_collision(bx, bz, 1.45, "barrier")
        # tyre stack behind the barrier every ~15 m in tighter corners
        arc = i * DS
        if radius < 46 and arc - last_tyre_arc >= 15.0 and arc > 30:
            last_tyre_arc = arc
            tx, tz = p[0] + q[0]*outside*11.7, p[1] + q[1]*outside*11.7
            band = RED if len(tyre_positions) % 2 == 0 else WHITE
            for k in range(3):
                B.cyl((tx, 0.28 + k*0.56, tz), 0.88, 0.88, 0.54, TYRE, seg=12)
                B.cyl((tx, 0.28 + k*0.56, tz), 0.90, 0.90, 0.18,
                      band if k % 2 == 0 else WHITE, seg=12)
            add_collision(tx, tz, 1.05, "tyre")
            tyre_positions.append((tx, tz))
    return tyre_positions

# ---------------------------------------------------------------- buildings
def register_building(x, z, yaw, w, d, kind):
    global BUILDING_COUNT
    BUILDING_COUNT += 1
    BUILDING_RECTS.append((x, z, yaw, w/2, d/2))
    BUILDING_FOOTPRINTS.append((x, z, yaw, w, d, kind))
    footprint_collisions((x, 0.0, z), yaw, w, d, kind)

def build_house(rng, x, z, yaw):
    w, d = rng.uniform(11, 14), rng.uniform(9.5, 12)
    floors = 2 if rng.random() < 0.45 else 1
    wall_h = rng.uniform(5.4, 6.6) if floors == 2 else rng.uniform(3.2, 4.2)
    hw, hd = w/2, d/2
    wall, roof_c = rng.choice(WALLS), rng.choice(ROOFS)
    door_c, glass = rng.choice(DOORS), GLASS if rng.random() < 0.5 else GLASS_L
    origin = (x, 0.0, z)
    lbox(origin, yaw, (0, 0.03, 0), (w+4.5, 0.06, d+5.5),
         GRASS_L if rng.random() < 0.5 else GRASS)
    lbox(origin, yaw, (0, 0.25, 0), (w+0.3, 0.5, d+0.3), CREAM)
    lbox(origin, yaw, (0, wall_h/2+0.2, 0), (w, wall_h, d), wall)
    if floors == 2:
        lbox(origin, yaw, (0, wall_h/2+0.2, 0), (w+0.24, 0.28, d+0.24), WHITE)
    top = wall_h + 0.2
    style = rng.random()
    if style < 0.55:
        gable_roof(origin, yaw, w+0.9, d+0.9, top, rng.uniform(1.8, 2.6), roof_c)
        if rng.random() < 0.5:
            lbox(origin, yaw, (hw-1.2, top+1.6, 0), (0.7, 1.6, 0.7), BRICK)
    elif style < 0.78:
        pyramid_roof(origin, yaw, w+0.9, d+0.9, top, rng.uniform(2.0, 2.8), roof_c)
    else:
        lbox(origin, yaw, (0, top+0.15, 0), (w+0.5, 0.3, d+0.5), roof_c)
        for sx, sz, sx_, sz_ in ((0,hd+0.1,w+0.5,0.25),(0,-hd-0.1,w+0.5,0.25),
                                  (hw+0.1,0,0.25,d+0.5),(-hw-0.1,0,0.25,d+0.5)):
            lbox(origin, yaw, (sx, top+0.55, sz), (sx_, 0.55, sz_), wall)
        if rng.random() < 0.6:
            lcyl(origin, yaw, (-hw+1.4, top+0.95, -hd+1.4), 0.85, 0.85, 1.3,
                 TYRE, seg=10)
    door_x = rng.choice([-w*0.22, 0.0, w*0.22])
    lbox(origin, yaw, (door_x, 1.35, hd+0.04), (1.5, 2.7, 0.12), WHITE)
    lbox(origin, yaw, (door_x, 1.3, hd+0.10), (1.15, 2.5, 0.12), door_c)
    lbox(origin, yaw, (door_x, 0.055, hd+2.2), (1.7, 0.05, 4.4), PATH_C)
    if rng.random() < 0.6:      # porch
        pw = min(w*0.8, 6.5)
        lbox(origin, yaw, (door_x, 3.05, hd+1.05), (pw, 0.22, 2.3), roof_c)
        for cx in (-pw/2+0.35, pw/2-0.35):
            lcyl(origin, yaw, (door_x+cx, 1.5, hd+1.95), 0.14, 0.14, 3.0,
                 WHITE, seg=8)
    for fl in range(floors):
        wy = 1.9 + fl*(wall_h/2)
        for wx in (-hw+1.6, hw-1.6):
            if fl == 0 and abs(wx-door_x) < 1.6:
                continue
            wall_window(origin, yaw, "front", wx, wy, 1.3, 1.4, hw, hd, glass)
        for wx in (-hw+1.8, hw-1.8):
            wall_window(origin, yaw, "back", wx, wy, 1.2, 1.3, hw, hd, glass)
        for side in ("left", "right"):
            for wz in (-hd+1.7, hd-1.7):
                if rng.random() < 0.8:
                    wall_window(origin, yaw, side, wz, wy, 1.1, 1.3, hw, hd, glass)
    if rng.random() < 0.55:     # front hedge with gap at the path
        seg_w = (w+4.4)/2 - 1.3
        for s in (-1, 1):
            lbox(origin, yaw, (door_x + s*(1.3+seg_w/2), 0.55, hd+4.6),
                 (seg_w, 1.1, 0.7), HEDGE)
    register_building(x, z, yaw, w, d, "house")
    return "house"

def window_grid(origin, yaw, w, d, h, rng, floors, glass_choices=(GLASS, GLASS_L)):
    hw, hd = w/2, d/2
    cols_f = max(2, int(w // 3.2)); cols_s = max(2, int(d // 3.2))
    for fl in range(floors):
        wy = 2.0 + fl*((h-3.2)/max(1, floors-1)) if floors > 1 else h/2
        if wy > h-1.0:
            break
        for side, cols, span in (("front", cols_f, w), ("back", cols_f, w),
                                 ("left", cols_s, d), ("right", cols_s, d)):
            for ci in range(cols):
                along = -span/2 + span*(ci+0.5)/cols
                if side == "front" and fl == 0 and abs(along) < 1.8:
                    continue    # entrance
                g = glass_choices[(fl+ci) % len(glass_choices)]
                if side in ("front", "back"):
                    s = 1 if side == "front" else -1
                    lbox(origin, yaw, (along, wy, s*(hd+0.05)),
                         (1.5, 1.7, 0.12), g)
                else:
                    s = 1 if side == "right" else -1
                    lbox(origin, yaw, (s*(hw+0.05), wy, along),
                         (0.12, 1.7, 1.5), g)

def build_tower(rng, x, z, yaw, apartment=False):
    if apartment:
        w, d = rng.uniform(14, 17), rng.uniform(11, 14)
        h = rng.uniform(9, 15); floors = max(3, round(h/3.1))
    else:
        w, d = rng.uniform(13, 17), rng.uniform(13, 17)
        h = rng.uniform(16, 34); floors = max(5, round(h/3.2))
    hw, hd = w/2, d/2
    wall = rng.choice(WALLS); accent = rng.choice(ROOFS)
    origin = (x, 0.0, z)
    lbox(origin, yaw, (0, 0.03, 0), (w+4.0, 0.06, d+4.0), SIDEWALK)
    lbox(origin, yaw, (0, 0.35, 0), (w+0.4, 0.7, d+0.4), CREAM)
    lbox(origin, yaw, (0, h/2+0.3, 0), (w, h, d), wall)
    # vertical accent stripes on the front corners
    for s in (-1, 1):
        lbox(origin, yaw, (s*(hw-0.45), h/2+0.3, hd+0.06), (0.9, h, 0.14), accent)
    for fl in range(1, floors):     # floor bands
        by = 0.3 + fl*(h/floors)
        lbox(origin, yaw, (0, by, 0), (w+0.22, 0.24, d+0.22), WHITE)
    window_grid(origin, yaw, w, d, h+0.3, rng, floors)
    # entrance canopy + door
    lbox(origin, yaw, (0, 1.45, hd+0.08), (2.6, 2.9, 0.16), GLASS)
    lbox(origin, yaw, (0, 3.15, hd+1.1), (5.2, 0.22, 2.4), accent)
    for cx in (-2.3, 2.3):
        lcyl(origin, yaw, (cx, 1.55, hd+2.0), 0.13, 0.13, 3.1, METAL_D, seg=8)
    # roof: slab + parapet + plant box / antenna / tank
    lbox(origin, yaw, (0, h+0.5, 0), (w+0.6, 0.4, d+0.6), accent)
    lbox(origin, yaw, (rng.uniform(-hw+2.5, hw-2.5), h+1.3,
                       rng.uniform(-hd+2.5, hd-2.5)), (3.2, 1.4, 2.6), METAL)
    if apartment:
        for fl in range(1, floors):     # front balconies
            by = 0.3 + fl*(h/floors) + 0.15
            for bx in (-w/4, w/4):
                lbox(origin, yaw, (bx, by, hd+0.75), (3.4, 0.16, 1.5), CREAM)
                lbox(origin, yaw, (bx, by+0.55, hd+1.45), (3.4, 0.1, 0.1), METAL_D)
    else:
        lcyl(origin, yaw, (hw-1.8, h+2.6, -hd+1.8), 0.07, 0.04, 4.2,
             METAL_D, seg=6)
        B.sphere(place(origin, yaw, (hw-1.8, h+4.8, -hd+1.8)), 0.3, RED,
                 seg=8, rings=5)
        if rng.random() < 0.5:
            lcyl(origin, yaw, (-hw+1.7, h+1.35, hd-1.7), 1.0, 1.0, 1.5,
                 TYRE, seg=10)
    kind = "apartment" if apartment else "tower"
    register_building(x, z, yaw, w, d, kind)
    return kind

def build_shop(rng, x, z, yaw):
    w, d, h = rng.uniform(14, 18), rng.uniform(10, 13), rng.uniform(4.2, 5.6)
    hw, hd = w/2, d/2
    colour = rng.choice([ORANGE, BLUE, TEAL, PINK, MOSQUE_GR, PURPLE, RED])
    origin = (x, 0.0, z)
    lbox(origin, yaw, (0, 0.03, 0), (w+4.0, 0.06, d+6.0), SIDEWALK)
    lbox(origin, yaw, (0, h/2, 0), (w, h, d), CREAM)
    lbox(origin, yaw, (0, h+0.18, 0), (w+0.5, 0.36, d+0.5), colour)
    # sign panel (blank, for a Godot Label3D) + coloured stripe
    lbox(origin, yaw, (0, h-0.6, hd+0.22), (w-1.0, 1.25, 0.28), WHITE)
    lbox(origin, yaw, (0, h-0.6, hd+0.38), (w-1.0, 0.3, 0.06), colour)
    # glass shopfront + door
    lbox(origin, yaw, (-w*0.16, 1.5, hd+0.06), (w*0.58, 3.0, 0.12), GLASS)
    for k in range(4):
        lbox(origin, yaw, (-w*0.16 - w*0.29 + k*w*0.58/3, 1.5, hd+0.13),
             (0.12, 3.0, 0.06), WHITE)
    lbox(origin, yaw, (w*0.34, 1.4, hd+0.08), (1.5, 2.8, 0.14), colour)
    # striped awning sloping toward the street
    lbox(origin, yaw, (0, 3.25, hd+1.0), (w-0.6, 0.12, 2.2), colour, pitch=18)
    n_stripe = int(w // 1.8)
    for k in range(n_stripe):
        if k % 2 == 0:
            lbox(origin, yaw, (-w/2+0.9+k*1.8, 3.29, hd+1.0),
                 (0.9, 0.13, 2.2), WHITE, pitch=18)
    # crates / barrels out front
    if rng.random() < 0.6:
        p = place(origin, yaw, (-hw+1.0, 0.45, hd+1.7))
        B.box(p, (0.95, 0.95, 0.95), C("d9a05b"), Ry(yaw+12))
    else:
        p = place(origin, yaw, (hw-0.9, 0.5, hd+1.6))
        B.cyl(p, 0.44, 0.44, 1.0, colour, seg=10)
    # upper windows on sides/back
    for side in ("left", "right"):
        wall_window(origin, yaw, side, 0, h-1.6, 1.4, 1.3, hw, hd, GLASS_L)
    for wx in (-hw+2.2, 0, hw-2.2):
        wall_window(origin, yaw, "back", wx, h-1.6, 1.3, 1.3, hw, hd, GLASS_L)
    register_building(x, z, yaw, w, d, "shop")
    return "shop"

def build_mosque():
    """Central mosque: green dome, 4 corner domes, 2 minarets, plaza."""
    origin, yaw = (0.0, 0.0, 0.0), 0.0     # front faces south (+Z)
    w, d, h = 24.0, 20.0, 7.0
    hw, hd = w/2, d/2
    B.box((0, 0.025, 2), (46, 0.05, 40), SAND)               # plaza
    B.box((0, 0.045, 16), (6, 0.04, 14), PATH_C)             # approach path
    lbox(origin, yaw, (0, 0.3, 0), (w+1.4, 0.6, d+1.4), SAND)
    lbox(origin, yaw, (0, h/2+0.3, 0), (w, h, d), CREAM)
    lbox(origin, yaw, (0, h+0.55, 0), (w+0.8, 0.5, d+0.8), WHITE)
    lbox(origin, yaw, (0, h-0.35, hd+0.1), (w-2, 0.55, 0.18), MOSQUE_GR)
    # central dome on a drum + gold finial (crescent-ish: ball + spike)
    lcyl(origin, yaw, (0, h+1.35, 0), 6.4, 6.4, 1.2, WHITE, seg=16)
    dome_c = (0.0, h+1.95, 0.0)
    B.sphere(dome_c, 6.4, MOSQUE_GR, seg=16, rings=8, squash=0.92,
             hemisphere=True)
    B.cyl((0, dome_c[1]+6.35, 0), 0.08, 0.05, 1.9, GOLD, seg=6)
    B.sphere((0, dome_c[1]+7.15, 0), 0.42, GOLD, seg=8, rings=5)
    B.cyl((0, dome_c[1]+7.85, 0), 0.16, 0.001, 0.9, GOLD, seg=6)
    for cx in (-hw+2.2, hw-2.2):
        for cz in (-hd+2.2, hd-2.2):
            B.sphere((cx, h+0.8, cz), 2.0, MOSQUE_GR, seg=10, rings=5,
                     squash=0.9, hemisphere=True)
            B.sphere((cx, h+2.85, cz), 0.26, GOLD, seg=8, rings=5)
    for wx in (-8.5, -5.0, 5.0, 8.5):
        wall_window(origin, yaw, "front", wx, 3.6, 1.7, 3.8, hw, hd, TEAL, WHITE)
    for side in ("left", "right"):
        for wz in (-6.0, 0.0, 6.0):
            wall_window(origin, yaw, side, wz, 3.6, 1.6, 3.6, hw, hd, TEAL, WHITE)
    for wx in (-7.5, -2.5, 2.5, 7.5):
        wall_window(origin, yaw, "back", wx, 3.6, 1.6, 3.6, hw, hd, TEAL, WHITE)
    lbox(origin, yaw, (0, 2.1, hd+0.1), (3.0, 4.2, 0.18), DOOR_D)
    lbox(origin, yaw, (0, 4.6, hd+0.12), (3.8, 0.8, 0.2), MOSQUE_GR)
    for i in range(3):
        lbox(origin, yaw, (0, 0.42-0.14*i, hd+0.6+0.36*i),
             (4.2, 0.42-0.14*i, 0.75), SAND)
    # two minarets flanking the front
    for mx in (-14.5, 14.5):
        mz = hd + 2.5
        B.cyl((mx, 1.1, mz), 1.7, 1.7, 2.2, SAND, seg=10)
        B.cyl((mx, 8.6, mz), 1.15, 0.88, 13.0, CREAM, seg=10)
        B.cyl((mx, 13.9, mz), 1.7, 1.7, 0.55, WHITE, seg=10)    # balcony
        B.cyl((mx, 15.7, mz), 0.82, 0.72, 3.1, CREAM, seg=10)
        B.cone((mx, 18.9, mz), 1.4, 3.4, MOSQUE_GR, seg=10)
        B.sphere((mx, 20.95, mz), 0.34, GOLD, seg=8, rings=5)
        B.box((mx, 10.2, mz), (0.55, 1.8, 2.5), TEAL)           # slit window
        add_collision(mx, mz, 1.8, "mosque")
    register_building(0.0, 0.0, yaw, w, d, "mosque")
    return "mosque"

def build_grandstand_and_pits():
    """Grandstand south of the start straight + pit garages on the infield."""
    # grandstand at (-62, 158), facing north (-Z) toward the start straight
    origin, yaw = (-62.0, 0.0, 158.0), 180.0
    w, d = 38.0, 13.0
    lbox(origin, yaw, (0, 0.03, 0), (w+5, 0.06, d+5), SIDEWALK)
    seat_cols = [RED, YELLOW, TEAL, SKY, PINK, ORANGE]
    for row in range(6):
        ry = 0.9 + row*0.95
        rz = d/2 - 1.6 - row*1.85        # local +Z toward track: low front rows, high back rows
        lbox(origin, yaw, (0, ry/2, rz), (w, ry, 1.85), CREAM)
        for k in range(16):
            lbox(origin, yaw, (-w/2+1.4+k*(w-2.8)/15, ry+0.28, rz),
                 (1.7, 0.55, 0.9), seat_cols[(k+row) % len(seat_cols)])
    for sx in (-w/2+1, 0, w/2-1):        # roof posts (back) + canopy
        lcyl(origin, yaw, (sx, 5.4, -d/2+1.2), 0.22, 0.22, 10.8, METAL_D, seg=8)
    lbox(origin, yaw, (0, 10.9, 1.5), (w+2.5, 0.35, d+3.5), TEAL, pitch=7)
    lbox(origin, yaw, (0, 11.35, 1.5), (w+2.5, 0.18, 2.2), WHITE, pitch=7)
    register_building(-62.0, 158.0, yaw, w, d, "grandstand")
    # pit garages infield of the start straight at (-58, 103), facing south
    origin, yaw = (-58.0, 0.0, 103.0), 0.0
    w, d, h = 46.0, 10.0, 5.2
    lbox(origin, yaw, (0, 0.03, 4.0), (w+6, 0.06, d+10), SIDEWALK)
    lbox(origin, yaw, (0, h/2, 0), (w, h, d), WHITE)
    lbox(origin, yaw, (0, h+0.25, 0), (w+0.8, 0.5, d+0.8), RED)
    lbox(origin, yaw, (0, h-0.75, d/2+0.15), (w-2, 1.0, 0.25), TEAL)
    bay_cols = [RED, BLUE, YELLOW, TEAL, PINK, PURPLE, ORANGE, MOSQUE_GR]
    for k in range(8):
        bx = -w/2 + w*(k+0.5)/8
        lbox(origin, yaw, (bx, 1.9, d/2+0.08), (4.4, 3.8, 0.16), METAL)
        for s in range(4):
            lbox(origin, yaw, (bx, 0.65+s*0.85, d/2+0.17), (4.4, 0.13, 0.06),
                 METAL_D)
        lbox(origin, yaw, (bx, 4.15, d/2+0.1), (4.7, 0.4, 0.2), bay_cols[k])
    register_building(-58.0, 103.0, yaw, w, d, "pits")

# reserved zones (x, z, radius): mosque plaza, grandstand, pits
RESERVED = [(0.0, 0.0, 31.0), (-62.0, 158.0, 27.0), (-58.0, 103.0, 31.0)]

def build_city():
    """Buildings on ~27 m grid lots, rejected within 24 m of centreline."""
    rng = random.Random(20261219)
    kinds = {}
    lots = [-175.5 + 27.0*i for i in range(14)]
    for gx in lots:
        for gz in lots:
            x = gx + rng.uniform(-2.5, 2.5)
            z = gz + rng.uniform(-2.5, 2.5)
            d_track, near = dist_to_track(x, z)
            if d_track < 24.0:
                continue                      # never on / near the road
            if any(math.dist((x, z), (rx, rz)) < rr for rx, rz, rr in RESERVED):
                continue
            if rng.random() < 0.10:
                continue                      # park lot (trees fill it later)
            yaw = yaw_of(near[0]-x, near[1]-z)   # front faces the circuit
            d_origin = math.hypot(x, z)
            r = rng.random()
            if d_track < 44 and r < 0.42:
                kind = build_shop(rng, x, z, yaw)
            elif d_origin < 82 and r < 0.52:
                kind = build_tower(rng, x, z, yaw)
            elif r < 0.20:
                kind = build_tower(rng, x, z, yaw)
            elif r < 0.42:
                kind = build_tower(rng, x, z, yaw, apartment=True)
            elif r < 0.56:
                kind = build_shop(rng, x, z, yaw)
            else:
                kind = build_house(rng, x, z, yaw)
            kinds[kind] = kinds.get(kind, 0) + 1
    kinds["mosque"] = 1
    build_mosque()
    build_grandstand_and_pits()
    kinds["grandstand"] = 1; kinds["pits"] = 1
    return kinds

# ---------------------------------------------------------------- props
def tree(x, z, rng, palm=False, scale=1.0):
    if palm:
        lean = rng.uniform(-0.14, 0.14)
        px, pz = x, z
        for i in range(4):
            B.cyl((px, 0.8+i*1.35, pz), 0.24-0.03*i, 0.21-0.03*i, 1.5,
                  TRUNK, seg=7)
            px += lean; pz += lean*0.6
        top = (px, 6.1, pz)
        for i in range(7):
            a = math.radians(i*51.4 + rng.uniform(-8, 8))
            frond_c = (top[0] + math.sin(a)*1.55, top[1]+0.25,
                       top[2] + math.cos(a)*1.55)
            B.box(frond_c, (0.55, 0.09, 3.3), LEAF if i % 2 else LEAF_D,
                  mm(Ry(math.degrees(a)), Rx(24)))
        B.sphere(top, 0.42, C("8a5a2b"), seg=7, rings=5)
        return
    h = rng.uniform(1.6, 2.4) * scale
    B.cyl((x, h/2, z), 0.22*scale, 0.15*scale, h, TRUNK, seg=7)
    greens = [LEAF, LEAF_L, LEAF_D]
    if rng.random() < 0.32:      # pine: stacked cones
        for i in range(3):
            B.cone((x, h + 0.9 + i*1.05, z), (1.75-0.45*i)*scale, 2.1,
                   greens[i % 3], seg=9)
    else:                        # round canopy: 2-3 spheres
        B.sphere((x, h+1.55*scale, z), rng.uniform(1.5, 1.95)*scale,
                 rng.choice(greens), seg=9, rings=6, squash=0.92)
        B.sphere((x+rng.uniform(-0.9, 0.9), h+2.35*scale,
                  z+rng.uniform(-0.9, 0.9)), rng.uniform(0.95, 1.3)*scale,
                 rng.choice(greens), seg=8, rings=5, squash=0.92)
        if rng.random() < 0.5:
            B.sphere((x+rng.uniform(-1.1, 1.1), h+1.0*scale,
                      z+rng.uniform(-1.1, 1.1)), 0.85*scale,
                     rng.choice(greens), seg=8, rings=5)

def street_lamp(x, z, facing):
    B.cyl((x, 2.9, z), 0.11, 0.08, 5.8, METAL_D, seg=7)
    lbox((x, 0, z), facing, (0, 5.85, 0.95), (0.12, 0.12, 2.0), METAL_D)
    head = place((x, 0, z), facing, (0, 5.72, 1.85))
    B.box(head, (0.55, 0.22, 0.95), LAMP, Ry(facing))
    add_collision(x, z, 0.45, "streetlight")

def parked_car(x, z, facing, colour):
    origin = (x, 0.0, z)
    lbox(origin, facing, (0, 0.035, 0), (3.4, 0.07, 6.2), ASPHALT)  # pad
    w, ln = 1.85, 4.3
    lbox(origin, facing, (0, 0.68, 0), (w, 0.72, ln), colour)
    lbox(origin, facing, (0, 1.28, -0.25), (w-0.28, 0.62, ln*0.52), GLASS)
    lbox(origin, facing, (0, 1.62, -0.25), (w-0.2, 0.12, ln*0.56), colour)
    lbox(origin, facing, (0, 0.48, ln/2+0.03), (w-0.2, 0.3, 0.1), METAL_D)
    for sx in (-0.6, 0.6):
        lbox(origin, facing, (sx, 0.78, ln/2+0.04), (0.42, 0.24, 0.08), LAMP)
        lbox(origin, facing, (sx, 0.78, -ln/2-0.04), (0.42, 0.24, 0.08), RED)
    for sx in (-1, 1):
        for szz in (-(ln/2-0.95), ln/2-0.95):
            lcyl(origin, facing, (sx*(w/2-0.05), 0.42, szz),
                 0.36, 0.36, 0.3, TYRE, seg=10, roll=90)
    add_collision(x, z, 2.1, "parked_car")

def billboard(x, z, facing, colour):
    origin = (x, 0.0, z)
    for sx in (-3.6, 3.6):
        lcyl(origin, facing, (sx, 2.6, 0), 0.2, 0.2, 5.2, METAL_D, seg=8)
        p = place(origin, facing, (sx, 0, 0))
        add_collision(p[0], p[2], 0.55, "billboard")
    lbox(origin, facing, (0, 7.1, 0), (11.0, 4.2, 0.3), colour)
    lbox(origin, facing, (0, 7.1, 0.2), (10.1, 3.4, 0.1), WHITE)
    lbox(origin, facing, (0, 5.85, 0.27), (10.1, 0.75, 0.08), colour)
    lbox(origin, facing, (-2.6, 7.65, 0.27), (4.2, 1.5, 0.08), colour)
    B.sphere(place(origin, facing, (3.3, 7.7, 0.3)), 0.95, YELLOW,
             seg=10, rings=6, squash=1.0)

def bench(x, z, facing):
    origin = (x, 0.0, z)
    lbox(origin, facing, (0, 0.48, 0), (2.0, 0.12, 0.55), TRUNK)
    lbox(origin, facing, (0, 0.92, -0.28), (2.0, 0.5, 0.1), TRUNK, pitch=-12)
    for sx in (-0.85, 0.85):
        lbox(origin, facing, (sx, 0.24, 0), (0.12, 0.48, 0.5), METAL_D)

def wind_turbine(x, z, yaw):
    B.cyl((x, 13.9, z), 0.9, 0.45, 28, WHITE, seg=9)   # base on apron y=-0.1
    hub = place((x, 0, z), yaw, (0, 28.3, 1.2))
    B.sphere(hub, 0.85, WHITE, seg=8, rings=5)
    for i in range(3):
        ang = i*120 + 25
        blade_c = place((x, 0, z), yaw, (0, 28.3, 1.35))
        rot = mm(Ry(yaw), Rz(ang))
        off = apply(rot, (0, 5.2, 0))
        B.box((blade_c[0]+off[0], blade_c[1]+off[1], blade_c[2]+off[2]),
              (0.85, 10.4, 0.18), WHITE, rot)

def build_props(tyre_positions):
    rng = random.Random(4242)
    stats = {}
    # trees: rejection sampled clear of road, buildings, reserved zones
    tree_pts = []
    placed, tries = 0, 0
    while placed < 175 and tries < 1600:
        tries += 1
        x, z = rng.uniform(-192, 192), rng.uniform(-192, 192)
        if dist_to_track(x, z)[0] < 11.5:
            continue
        if point_in_rects(x, z, margin=2.2):
            continue
        if math.dist((x, z), (0, 0)) < 26:
            continue
        if any(math.dist((x, z), p) < 4.5 for p in tree_pts):
            continue
        tree(x, z, rng, palm=rng.random() < 0.14, scale=rng.uniform(0.9, 1.35))
        add_collision(x, z, 0.55, "tree")
        tree_pts.append((x, z)); placed += 1
    stats["trees"] = placed
    # palms flanking the mosque plaza + start straight
    for (x, z) in [(-19, 19), (19, 19), (-19, -15), (19, -15),
                   (-118, 143), (-84, 143), (96, 143)]:
        if dist_to_track(x, z)[0] >= 11.5 and not point_in_rects(x, z, 1.0):
            tree(x, z, rng, palm=True)
            add_collision(x, z, 0.55, "tree")
            stats["trees"] += 1
    # streetlights outside the track edge every ~35 m, alternating sides
    lights, arc, side = 0, 18.0, 1
    while arc < LAP:
        p, tan, q = sample_at_arc(arc)
        x, z = p[0] + q[0]*side*10.9, p[1] + q[1]*side*10.9
        if any(math.dist((x, z), tp) < 3.0 for tp in tyre_positions):
            arc += 7.0
            p, tan, q = sample_at_arc(arc)
            x, z = p[0] + q[0]*side*10.9, p[1] + q[1]*side*10.9
        street_lamp(x, z, yaw_of(p[0]-x, p[1]-z))   # arm reaches over road
        lights += 1; arc += 35.0; side = -side
    stats["streetlights"] = lights
    # billboards facing the track on straights (outside the loop)
    bb_spots = [((-15, 128), BLUE), ((92, 118), ORANGE), ((163, -32), TEAL),
                ((35, -136), PINK), ((-112, -138), PURPLE), ((-163, 8), RED)]
    bb = 0
    for (tx, tz), colour in bb_spots:
        d, near = dist_to_track(tx, tz)
        # outward = away from city centre, 17 m from centreline
        ox, oz = near[0], near[1]
        ln = math.hypot(ox, oz) or 1.0
        x, z = near[0] + ox/ln*17.0, near[1] + oz/ln*17.0
        if point_in_rects(x, z, margin=3.0):
            continue
        billboard(x, z, yaw_of(near[0]-x, near[1]-z), colour)
        bb += 1
    stats["billboards"] = bb
    # parked cars off-track on asphalt pads
    cars, tries = 0, 0
    while cars < 24 and tries < 700:
        tries += 1
        x, z = rng.uniform(-186, 186), rng.uniform(-186, 186)
        d, near = dist_to_track(x, z)
        if d < 14.0 or d > 46.0:
            continue
        if point_in_rects(x, z, margin=3.4) or math.dist((x, z), (0, 0)) < 27:
            continue
        if any(math.dist((x, z), p) < 5.0 for p in tree_pts):
            continue
        facing = yaw_of(near[0]-x, near[1]-z) + rng.choice([0, 90, 180, 270])
        parked_car(x, z, facing % 360, CARS[cars % len(CARS)])
        cars += 1
    stats["parked_cars"] = cars
    # benches + hedges around mosque plaza / grandstand
    for (x, z, f) in [(-16, 22, 180), (16, 22, 180), (-16, -18, 0),
                      (16, -18, 0), (-80, 146, 180), (-44, 146, 180)]:
        bench(x, z, f)
    for s in (-1, 1):
        B.box((s*22.5, 0.55, 2), (0.8, 1.1, 34), HEDGE)
    # perimeter wall ring at bounds + cap + posts, with collision circles
    wall_h, t = 1.7, 0.6
    for s in (-1, 1):
        B.box((0, wall_h/2, s*BOUNDS), (2*BOUNDS, wall_h, t), BRICK)
        B.box((s*BOUNDS, wall_h/2, 0), (t, wall_h, 2*BOUNDS), BRICK)
        B.box((0, wall_h+0.12, s*BOUNDS), (2*BOUNDS, 0.24, t+0.35), CREAM)
        B.box((s*BOUNDS, wall_h+0.12, 0), (t+0.35, 0.24, 2*BOUNDS), CREAM)
    for k in range(-8, 9):
        for s in (-1, 1):
            B.box((k*25.0, 1.05, s*BOUNDS), (0.9, 2.1, 0.9), CREAM)
            B.box((s*BOUNDS, 1.05, k*25.0), (0.9, 2.1, 0.9), CREAM)
    a = -BOUNDS
    while a <= BOUNDS:
        for (x, z) in [(a, -BOUNDS), (a, BOUNDS), (-BOUNDS, a), (BOUNDS, a)]:
            add_collision(x, z, 4.4, "perimeter")
        a += 8.0
    # distance dressing on the outer apron: turbines, mountains, clouds
    wind_turbine(-262, -218, 35); wind_turbine(-118, -288, 10)
    wind_turbine(186, -262, -20); wind_turbine(278, 84, 262)
    wind_turbine(-278, 142, 96); wind_turbine(244, 244, 225)
    for (x, z, r, h) in [(-298, -30, 58, 40), (300, -158, 62, 46),
                         (52, -302, 64, 50), (-238, 288, 60, 38),
                         (296, 176, 54, 34), (-306, -196, 52, 36)]:
        B.cone((x, h/2-0.1, z), r, h, GRASS_D, seg=11)
        B.cone((x, h-0.1-h*0.16, z), r*0.34, h*0.34, WHITE, seg=11)  # snow cap
    for (x, y, z, s) in [(-120, 74, -140, 1.3), (80, 80, -90, 1.1),
                         (150, 70, 60, 1.4), (-160, 78, 90, 1.1),
                         (10, 86, 150, 1.25), (-40, 76, -210, 1.5)]:
        for dx, r in ((0, 7.0), (-6.0, 4.8), (6.0, 5.2), (2.5, 5.6)):
            B.sphere((x+dx*s, y, z), r*s, WHITE, seg=9, rings=6, squash=0.55)
    return stats

# ---------------------------------------------------------------- race data
def build_grid():
    """6 slots behind the start line: 2 columns x 3 rows, staggered.
    Pole position on the inside (north / +perp side) closest to the line."""
    slots = []
    for row in range(3):
        for col, off in enumerate((3.2, -3.2)):
            back = 7.0 + row*9.0 + col*4.5
            p, tan, q = sample_at_arc(-back)
            x, z = p[0] + q[0]*off, p[1] + q[1]*off
            slots.append([round(x, 2), round(z, 2),
                          round(yaw_of(tan[0], tan[1]), 2)])
    return slots

def build_checkpoints():
    return [round(i * N_WP / 8) % N_WP for i in range(8)]

# ---------------------------------------------------------------- GLB output
def write_glb(path):
    blob = bytearray()
    buffer_views, accessors, materials, meshes, nodes = [], [], [], [], []

    def add_view(data, target):
        while len(blob) % 4:
            blob.append(0)
        off = len(blob); blob.extend(data)
        buffer_views.append(BufferView(buffer=0, byteOffset=off,
                                       byteLength=len(data), target=target))
        return len(buffer_views) - 1

    for colour in sorted(B.buckets.keys()):
        pos, nor, idx = B.buckets[colour]
        if not idx:
            continue
        pos_b = struct.pack("<%df" % len(pos), *pos)
        nor_b = struct.pack("<%df" % len(nor), *nor)
        idx_b = struct.pack("<%dI" % len(idx), *idx)
        xs, ys, zs = pos[0::3], pos[1::3], pos[2::3]
        pv = add_view(pos_b, 34962); nv = add_view(nor_b, 34962)
        iv = add_view(idx_b, 34963)
        accessors.append(Accessor(bufferView=pv, componentType=5126,
                                  count=len(pos)//3, type="VEC3",
                                  min=[min(xs), min(ys), min(zs)],
                                  max=[max(xs), max(ys), max(zs)]))
        pa = len(accessors) - 1
        accessors.append(Accessor(bufferView=nv, componentType=5126,
                                  count=len(nor)//3, type="VEC3"))
        na = len(accessors) - 1
        accessors.append(Accessor(bufferView=iv, componentType=5125,
                                  count=len(idx), type="SCALAR"))
        ia = len(accessors) - 1
        emissive = EMISSIVE.get(colour)
        materials.append(Material(
            name="mat_%02x%02x%02x" % tuple(int(c*255) for c in colour),
            pbrMetallicRoughness=PbrMetallicRoughness(
                baseColorFactor=[colour[0], colour[1], colour[2], 1.0],
                metallicFactor=0.0, roughnessFactor=0.92),
            emissiveFactor=list(emissive) if emissive else None,
            doubleSided=True))
        meshes.append(Mesh(name=materials[-1].name, primitives=[
            Primitive(attributes={"POSITION": pa, "NORMAL": na},
                      indices=ia, material=len(materials)-1)]))
        nodes.append(Node(name=materials[-1].name, mesh=len(meshes)-1))

    root = Node(name="VelocityRushCityTrack", children=list(range(len(nodes))))
    nodes.append(root)
    gltf = GLTF2(scene=0, scenes=[Scene(nodes=[len(nodes)-1])], nodes=nodes,
                 meshes=meshes, materials=materials, accessors=accessors,
                 bufferViews=buffer_views,
                 buffers=[Buffer(byteLength=len(blob))])
    gltf.set_binary_blob(bytes(blob))
    gltf.save_binary(path)
    return len(meshes)

# ---------------------------------------------------------------- preview
def write_preview(path, grid, checkpoints):
    """Top-down layout PNG: apron, grass, building footprints, kerbs, road,
    centre dashes, waypoints, checkpoints, grid, collision circles."""
    try:
        from PIL import Image, ImageDraw
    except ImportError:
        print("WARNING: PIL not available, preview skipped")
        return False
    size, extent = 1280, 232.0
    scale = size / (2*extent)
    def px(x, z):
        return ((x+extent)*scale, (z+extent)*scale)
    img = Image.new("RGB", (size, size), (39, 133, 74))          # outer apron
    dr = ImageDraw.Draw(img, "RGBA")
    dr.rectangle([px(-BOUNDS, -BOUNDS), px(BOUNDS, BOUNDS)],
                 fill=(46, 158, 79), outline=(163, 74, 50), width=3)
    kind_cols = {"house": (255, 179, 92), "tower": (91, 140, 255),
                 "apartment": (76, 201, 240), "shop": (241, 91, 181),
                 "mosque": (18, 128, 92), "grandstand": (9, 146, 104),
                 "pits": (214, 31, 31)}
    for (x, z, yaw, w, d, kind) in BUILDING_FOOTPRINTS:
        corners = [px(p[0], p[2]) for p in
                   (place((x, 0, z), yaw, (sx*w/2, 0, sz*d/2))
                    for sx, sz in ((-1, -1), (1, -1), (1, 1), (-1, 1)))]
        dr.polygon(corners, fill=kind_cols.get(kind, (200, 200, 200)),
                   outline=(40, 40, 40))
    # kerb ribbons (alternating red/white) then asphalt ribbon on top
    for i in range(M):
        j = (i+1) % M
        col = (214, 31, 31) if (i//2) % 2 == 0 else (255, 255, 255)
        for lo, hi in ((HALF_W, KERB_OUT), (-KERB_OUT, -HALF_W)):
            quad = [px(*offset_point(i, hi)), px(*offset_point(i, lo)),
                    px(*offset_point(j, lo)), px(*offset_point(j, hi))]
            dr.polygon(quad, fill=col)
    road = [px(*offset_point(i, HALF_W)) for i in range(M)]
    road += [px(*offset_point(i, -HALF_W)) for i in reversed(range(M))]
    dr.polygon(road, fill=(34, 38, 46))
    for i in range(M):      # centre dashes
        if (i*DS) % 7.5 < DS:
            dr.line([px(*DENSE[i]), px(*DENSE[(i+1) % M])],
                    fill=(255, 207, 31), width=2)
    # collision circles (faint)
    for (x, z, r) in COLLISIONS:
        cx, cy = px(x, z)
        dr.ellipse([cx-r*scale, cy-r*scale, cx+r*scale, cy+r*scale],
                   outline=(255, 0, 255, 90), width=1)
    # waypoints + checkpoints + start + grid
    for (x, z) in WAYPOINTS:
        cx, cy = px(x, z)
        dr.ellipse([cx-2, cy-2, cx+2, cy+2], fill=(120, 220, 255))
    for ci, wp in enumerate(checkpoints):
        cx, cy = px(*WAYPOINTS[wp])
        dr.ellipse([cx-9, cy-9, cx+9, cy+9], outline=(255, 207, 31), width=3)
        dr.text((cx+11, cy-6), "CP%d" % ci, fill=(255, 255, 255))
    sx, sy = px(*WAYPOINTS[0])
    dr.ellipse([sx-7, sy-7, sx+7, sy+7], fill=(255, 255, 255),
               outline=(0, 0, 0), width=2)
    dr.text((sx-14, sy+12), "START", fill=(255, 255, 255))
    for (gx, gz, gyaw) in grid:
        cx, cy = px(gx, gz)
        dr.rectangle([cx-4, cy-4, cx+4, cy+4], fill=(255, 120, 0),
                     outline=(0, 0, 0))
    dr.text((14, 10), "Velocity Rush 3D - city track preview "
            "(N up, magenta = collisions)", fill=(255, 255, 255))
    # north arrow
    dr.line([(size-34, 52), (size-34, 18)], fill=(255, 255, 255), width=3)
    dr.polygon([(size-41, 22), (size-27, 22), (size-34, 8)],
               fill=(255, 255, 255))
    dr.text((size-39, 56), "N", fill=(255, 255, 255))
    img.save(path)
    return True

# ---------------------------------------------------------------- validation
def validate(grid, checkpoints):
    checks = {}
    spacings = [math.dist(WAYPOINTS[i], WAYPOINTS[(i+1) % N_WP])
                for i in range(N_WP)]
    checks["waypoint_spacing_min"] = round(min(spacings), 2)
    checks["waypoint_spacing_max"] = round(max(spacings), 2)
    checks["closing_segment"] = round(spacings[-1], 2)
    assert all(3.5 <= s <= 10.0 for s in spacings), spacings
    assert 950 <= LAP <= 1150, LAP
    checks["lap_length"] = round(LAP, 1)
    checks["min_corner_radius"] = round(MIN_RADIUS, 1)
    assert MIN_RADIUS >= 14.0, MIN_RADIUS
    # no self-crossing: non-adjacent centreline samples stay well apart
    min_nonadj = 1e9
    for i in range(M):
        for j in range(i+1, M):
            if min(j-i, M-(j-i)) <= 24:   # cyclically adjacent along track (~60 m)
                continue
            min_nonadj = min(min_nonadj, math.dist(DENSE[i], DENSE[j]))
    checks["min_nonadjacent_centreline_dist"] = round(min_nonadj, 1)
    assert min_nonadj > TRACK_WIDTH + 2, min_nonadj
    # grid slots on the road
    grid_dists = [round(dist_to_track(g[0], g[1])[0], 2) for g in grid]
    checks["grid_dist_to_centreline"] = grid_dists
    assert len(grid) == 6 and all(d < 5 for d in grid_dists), grid_dists
    # checkpoints: 8 indices incl. 0, evenly spread
    assert len(checkpoints) == 8 and checkpoints[0] == 0
    assert all(0 <= c < N_WP for c in checkpoints)
    checks["checkpoints"] = checkpoints
    # collisions never intrude on the road
    worst = {}
    for (x, z, r), kind in zip(COLLISIONS, COLLISION_KINDS):
        d, _ = dist_to_track(x, z)
        if kind not in worst or d < worst[kind]:
            worst[kind] = d
        limit = HALF_W + 0.8 if kind in ("barrier", "tyre") else HALF_W + 1.0
        assert d >= limit, (kind, x, z, d)
    checks["collision_min_dist_by_kind"] = {k: round(v, 2)
                                            for k, v in sorted(worst.items())}
    # buildings: count + clearance from centreline (centre and footprint)
    checks["buildings"] = BUILDING_COUNT
    assert BUILDING_COUNT >= 80, BUILDING_COUNT
    min_centre, min_corner = 1e9, 1e9
    for (x, z, yaw, w, d, kind) in BUILDING_FOOTPRINTS:
        if kind in ("mosque", "grandstand", "pits"):
            continue
        min_centre = min(min_centre, dist_to_track(x, z)[0])
        for sx, sz in ((-1, -1), (1, -1), (1, 1), (-1, 1)):
            p = place((x, 0, z), yaw, (sx*w/2, 0, sz*d/2))
            min_corner = min(min_corner, dist_to_track(p[0], p[2])[0])
    checks["building_min_centre_dist"] = round(min_centre, 1)
    checks["building_min_corner_dist"] = round(min_corner, 1)
    assert min_centre >= 24.0, min_centre
    assert min_corner > KERB_OUT, min_corner
    return checks

# ---------------------------------------------------------------- main
def main():
    os.makedirs(ASSETS, exist_ok=True)
    grid = build_grid()
    checkpoints = build_checkpoints()

    build_ground()
    build_road()
    build_start_finish(grid)
    build_checkpoint_posts(checkpoints)
    tyre_positions = build_barriers_and_tyres()
    kinds = build_city()
    prop_stats = build_props(tyre_positions)

    checks = validate(grid, checkpoints)

    data = {
        "bounds": BOUNDS,
        "track_width": 15,
        "lap_length": round(LAP, 2),
        "waypoints": [[round(x, 2), round(z, 2)] for x, z in WAYPOINTS],
        "checkpoints": checkpoints,
        "grid": grid,
        "collisions": COLLISIONS,
        "start": [round(WAYPOINTS[0][0], 2), round(WAYPOINTS[0][1], 2)],
    }
    with open(os.path.join(ASSETS, "track.json"), "w") as f:
        json.dump(data, f, indent=1)

    glb_path = os.path.join(ASSETS, "city_track.glb")
    mesh_count = write_glb(glb_path)
    preview_path = os.path.join(HERE, "track_preview.png")
    preview_ok = write_preview(preview_path, grid, checkpoints)

    # reload GLB and report real stats
    g = GLTF2().load_binary(glb_path)
    tris, verts = 0, 0
    mins, maxs = [1e9]*3, [-1e9]*3
    for mesh in g.meshes:
        for prim in mesh.primitives:
            tris += g.accessors[prim.indices].count // 3
            pa = g.accessors[prim.attributes.POSITION]
            verts += pa.count
            for i in range(3):
                mins[i] = min(mins[i], pa.min[i]); maxs[i] = max(maxs[i], pa.max[i])
    size = os.path.getsize(glb_path)
    print(json.dumps({
        "glb": glb_path, "file_bytes": size, "file_mb": round(size/1e6, 2),
        "meshes": mesh_count, "materials": len(g.materials),
        "triangles": tris, "vertices": verts,
        "bounds_min": [round(v, 1) for v in mins],
        "bounds_max": [round(v, 1) for v in maxs],
        "lap_length": round(LAP, 1), "waypoints": N_WP,
        "buildings": BUILDING_COUNT, "building_kinds": kinds,
        "collisions": len(COLLISIONS), "props": prop_stats,
        "preview": preview_path if preview_ok else None,
        "validation": checks,
    }, indent=1))

if __name__ == "__main__":
    main()
