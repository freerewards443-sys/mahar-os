#!/usr/bin/env python3
"""
gen_city.py - Panic Parcel city generator (Godot 4, single city.glb + houses.json)

Run:  PYTHONPATH=$HOME/.local/lib/python3.12/site-packages python3 gen_city.py
      (pygltflib may already be importable without PYTHONPATH on some setups)

COORDINATE CONVENTIONS
  Y-up, metres, right-handed (glTF standard). City centred on origin.
  +X = east, +Z = south, -Z = north. Playable bounds: |x|,|z| <= 110.
  facing_deg = yaw of a building's FRONT: 0 = +Z (south), 90 = +X (east),
               180 = -Z (north), 270 = -X (west).
               front_vector = (sin(rad), 0, cos(rad)).
               In Godot: node.rotation.y = deg_to_rad(facing_deg) orients a
               model whose front is +Z the same way.
  Roads: centres at x,z in {-55, 0, 55}; asphalt 12 m wide (half 6),
         sidewalks 2 m each side (corridor half-width 8). Driving on the
         LEFT (Pakistan): lane offset +-3 m from centre; heading north
         (-Z) use x = centre-3, heading south (+Z) use x = centre+3
         (same pattern rotated for east-west roads).
  Houses sit on lots at |coord| in {17,38,72,93} per quadrant (16/quadrant),
  facing their nearest road (checkerboard tie-break), door reachable via a
  garden path to the sidewalk. Exceptions: SE main-street lots (17,17) and
  (17,38) replaced by the 5-shop row + 2 filler houses; NE lot (38,-38)
  replaced by the mosque + 1 filler house. Depot terminates main street
  at the south end (0,99), front facing north, pickup on the road at (0,87).
Geometry: flat-shaded boxes/prisms/cylinders/cones/spheres, one merged mesh
per material colour, no textures. Deterministic (seeded RNG).
"""
import json, math, os, random, struct, sys

try:
    import pygltflib
except ImportError:
    sys.path.insert(0, os.path.expanduser("~/.local/lib/python3.12/site-packages"))
    import pygltflib
from pygltflib import (GLTF2, Scene, Node, Mesh, Primitive, Material,
                       PbrMetallicRoughness, Accessor, BufferView, Buffer)

RNG = random.Random(20261211)
HERE = os.path.dirname(os.path.abspath(__file__))
ASSETS = os.path.normpath(os.path.join(HERE, "..", "assets"))
BOUNDS = 110
ROADS = [-55.0, 0.0, 55.0]          # road centre lines, both axes
ROAD_HALF = 6.0                     # asphalt half width
CORRIDOR_HALF = 8.0                 # asphalt + sidewalks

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

# v3.2 colour pass: deep, saturated palette (user: colours pheekay/2D lag
# rahe thay). Darker asphalt + grass, rich house walls, vivid roofs so the
# city reads as real 3D with strong contrast under the sun.
GRASS      = C("2e9e4f"); GRASS_D = C("1f7a3a"); GRASS_L = C("45b95e")
OUTER      = C("27854a"); ASPHALT = C("22262e"); SIDEWALK = C("a8adb5")
WHITE      = C("ffffff"); YELLOW  = C("ffcf1f"); CREAM    = C("ffe9bd")
GLASS      = C("14486b"); GLASS_L = C("5fc3e8"); DOOR_D   = C("5a3418")
TRUNK      = C("5f3a1e"); LEAF    = C("1e8a3c"); LEAF_L   = C("35b558")
LEAF_D     = C("14662a"); HEDGE   = C("1c7a34"); LAMP     = C("ffd76a")
METAL      = C("6c757d"); METAL_D = C("343a40"); BRICK    = C("a34a32")
ORANGE     = C("f76707"); ORANGE_D= C("d9480f"); TEAL     = C("099268")
MOSQUE_GR  = C("12805c"); GOLD    = C("f59f00"); RED      = C("d61f1f")
PATH_C     = C("d9c49a"); SAND    = C("e9d194")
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
                # drop duplicated pole vertices -> triangles at the poles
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
def front_vec(facing_deg):
    a = math.radians(facing_deg)
    # round: facings are cardinal, avoid 1e-16 float residue flipping signs
    return (round(math.sin(a)), 0.0, round(math.cos(a)))

def place(origin, yaw_deg, local):
    """World position of a local offset (front = +Z local) at yaw."""
    p = apply(Ry(yaw_deg), local)
    return (origin[0]+p[0], origin[1]+p[1], origin[2]+p[2])

def lbox(origin, yaw, local_centre, size, colour, pitch=0.0, roll=0.0):
    """Box in a building's local frame (front +Z, origin at ground centre)."""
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

def gable_roof(origin, yaw, w, d, eave_y, h, colour):
    """Pitched roof, ridge along local X, overhang included in w/d."""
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
    """Framed window on one wall of a building in its local frame.
    side: 'front'(+Z) 'back'(-Z) 'right'(+X) 'left'(-X); along = offset
    along the wall; hw/hd = building half width/depth."""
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

# ---------------------------------------------------------------- ground/roads
def segments_between(centres, lo, hi, half):
    """Intervals of [lo,hi] excluding corridors around each centre."""
    cuts = sorted((c-half, c+half) for c in centres)
    segs, cur = [], lo
    for a, b in cuts:
        if a > cur: segs.append((cur, min(a, hi)))
        cur = max(cur, b)
    if cur < hi: segs.append((cur, hi))
    return [(a, b) for a, b in segs if b - a > 0.5]

def build_ground_and_roads():
    # outer apron (turbines/hills sit on this) + city grass
    B.box((0, -0.18, 0), (420, 0.2, 420), OUTER)
    B.box((0, -0.10, 0), (2*BOUNDS, 0.2, 2*BOUNDS), GRASS)
    # park-green corner patches (slightly varied lawns in outer blocks)
    for sx in (-1, 1):
        for sz in (-1, 1):
            B.box((sx*88, 0.012, sz*88), (42, 0.024, 42),
                  GRASS_L if (sx*sz > 0) else GRASS)
    # asphalt: vertical roads full length, horizontal in segments (no z-fight)
    for x in ROADS:
        B.box((x, 0.04, 0), (2*ROAD_HALF, 0.08, 2*BOUNDS), ASPHALT)
    for z in ROADS:
        for a, b in segments_between(ROADS, -BOUNDS, BOUNDS, ROAD_HALF):
            B.box(((a+b)/2, 0.04, z), (b-a, 0.08, 2*ROAD_HALF), ASPHALT)
    # sidewalks: strips just outside asphalt, segmented at cross corridors
    for x in ROADS:
        for s in (-1, 1):
            for a, b in segments_between(ROADS, -BOUNDS, BOUNDS, CORRIDOR_HALF):
                B.box((x + s*(ROAD_HALF+1), 0.07, (a+b)/2),
                      (2, 0.14, b-a), SIDEWALK)
    for z in ROADS:
        for s in (-1, 1):
            for a, b in segments_between(ROADS, -BOUNDS, BOUNDS, CORRIDOR_HALF):
                B.box(((a+b)/2, 0.07, z + s*(ROAD_HALF+1)),
                      (b-a, 0.14, 2), SIDEWALK)
    # centre dashes (yellow) + edge lines (white), skipping intersections
    dash_y = 0.095
    for x in ROADS:
        z = -BOUNDS + 3
        while z < BOUNDS - 2:
            if all(abs(z - rz) > CORRIDOR_HALF + 2 for rz in ROADS):
                B.box((x, dash_y, z), (0.35, 0.03, 2.6), YELLOW)
            z += 6
        for s in (-1, 1):
            for a, b in segments_between(ROADS, -BOUNDS, BOUNDS, CORRIDOR_HALF):
                B.box((x + s*(ROAD_HALF-0.35), dash_y, (a+b)/2),
                      (0.22, 0.03, b-a), WHITE)
    for z in ROADS:
        x = -BOUNDS + 3
        while x < BOUNDS - 2:
            if all(abs(x - rx) > CORRIDOR_HALF + 2 for rx in ROADS):
                B.box((x, dash_y, z), (2.6, 0.03, 0.35), YELLOW)
            x += 6
        for s in (-1, 1):
            for a, b in segments_between(ROADS, -BOUNDS, BOUNDS, CORRIDOR_HALF):
                B.box(((a+b)/2, dash_y, z + s*(ROAD_HALF-0.35)),
                      (b-a, 0.03, 0.22), WHITE)
    # zebra crossings on all 4 arms of every intersection
    for ix in ROADS:
        for iz in ROADS:
            for s in (-1, 1):
                # crossing over the vertical road (north/south arm)
                cz = iz + s*(ROAD_HALF + 1.6)
                for i in range(6):
                    B.box((ix - 4.6 + i*1.85, dash_y, cz), (1.0, 0.03, 2.4), WHITE)
                # crossing over the horizontal road (east/west arm)
                cx = ix + s*(ROAD_HALF + 1.6)
                for i in range(6):
                    B.box((cx, dash_y, iz - 4.6 + i*1.85), (2.4, 0.03, 1.0), WHITE)
    # perimeter wall with gaps where roads leave the city
    wall_h, t = 1.15, 0.45
    for s in (-1, 1):
        for a, b in segments_between(ROADS, -BOUNDS, BOUNDS, CORRIDOR_HALF+1):
            B.box(((a+b)/2, wall_h/2, s*BOUNDS), (b-a, wall_h, t), BRICK)
            B.box((s*BOUNDS, wall_h/2, (a+b)/2), (t, wall_h, b-a), BRICK)
            for px in (a, b):
                B.box((px, 0.85, s*BOUNDS), (0.8, 1.7, 0.8), CREAM)
                B.box((s*BOUNDS, 0.85, px), (0.8, 1.7, 0.8), CREAM)

# ---------------------------------------------------------------- houses
NAMES = ["Sara Khan","Ahmed Raza","Fatima Noor","Ali Hassan","Ayesha Malik",
         "Bilal Ahmed","Zainab Tariq","Usman Ghani","Hira Shahid","Hassan Raza",
         "Maryam Aslam","Omar Farooq","Iqra Bibi","Hamza Sheikh","Noor Fatima",
         "Shahid Iqbal","Amna Khalid","Tariq Aziz","Sana Javed","Imran Nazir"]
AREAS = [("32-A", -1, -1), ("32-B", 1, -1), ("32-C", -1, 1), ("32-D", 1, 1)]
LOT = [17.0, 38.0, 72.0, 93.0]
# lots removed for special buildings, and filler lots added back (per area)
REMOVED = {"32-D": {(17.0, 17.0), (17.0, 38.0)},   # shop row
           "32-B": {(38.0, 38.0)}}                  # mosque (38,-38)
FILLERS = {"32-D": [(38.0, 27.5, 90), (72.0, 82.5, 270)],
           "32-B": [(72.0, 27.5, 270)]}             # (abs_x, abs_z, facing)

def facing_for(x, z, checker):
    """Face the nearest road; checkerboard breaks ties for variety."""
    vx = min(ROADS, key=lambda r: abs(x - r))
    hz = min(ROADS, key=lambda r: abs(z - r))
    dv, dh = abs(x - vx), abs(z - hz)
    if dv < dh or (dv == dh and checker == 0):
        return 90 if vx > x else 270
    return 0 if hz > z else 180

def house_lots():
    lots = []   # (area, x, z, facing_deg, kind) kind: normal|filler|villa
    for area, sx, sz in AREAS:
        removed = REMOVED.get(area, set())
        for i, ax in enumerate(LOT):
            for j, az in enumerate(LOT):
                if (ax, az) in removed:
                    continue
                x, z = sx*ax, sz*az
                kind = "villa" if (ax, az) == (93.0, 93.0) else "normal"
                facing = (270 if sx > 0 else 90) if kind == "villa" \
                    else facing_for(x, z, (i + j) % 2)
                lots.append((area, x, z, facing, kind))
        for ax, az, facing_abs in FILLERS.get(area, []):
            facing = facing_abs if sx > 0 else (360 - facing_abs) % 360
            lots.append((area, sx*ax, sz*az, facing, "filler"))
    return lots

def dist_to_sidewalk(x, z, facing, depth):
    """Distance from house front face to the sidewalk edge it faces."""
    fx, _, fz = front_vec(facing)
    front = (x + fx*depth/2, z + fz*depth/2)
    if fx != 0:
        road = min(ROADS, key=lambda r: abs(front[0] - r))
        return abs(front[0] - road) - CORRIDOR_HALF
    road = min(ROADS, key=lambda r: abs(front[1] - r))
    return abs(front[1] - road) - CORRIDOR_HALF

def build_house(idx, area, x, z, facing, kind):
    rng = random.Random(9000 + idx * 37)
    origin = (x, 0.0, z)
    if kind == "villa":
        w, d, wall_h, floors = 13.0, 11.0, 6.4, 2
    elif kind == "filler":
        w, d = 8.8, 9.0
        wall_h, floors = (5.6, 2) if rng.random() < 0.4 else (3.6, 1)
    else:
        w, d = rng.uniform(10.0, 12.0), rng.uniform(9.0, 10.5)
        floors = 2 if rng.random() < 0.45 else 1
        wall_h = rng.uniform(5.4, 6.6) if floors == 2 else rng.uniform(3.2, 4.2)
    hw, hd = w/2, d/2
    wall = rng.choice(WALLS); roof_c = rng.choice(ROOFS)
    door_c = rng.choice(DOORS)
    glass = GLASS if rng.random() < 0.5 else GLASS_L
    porch = rng.random() < 0.62 or kind == "villa"
    door_x = rng.choice([-w*0.22, 0.0, w*0.22])

    # garden lawn (front reaches sidewalk, varied height avoids z-fighting)
    yard = max(2.0, min(dist_to_sidewalk(x, z, facing, d), 26.0))
    lawn_y = 0.015 + (idx % 13) * 0.0025
    lbox(origin, facing, (0, lawn_y, (yard - 3.5)/2),
         (w + 3.0, 0.04, d + yard + 3.5), GRASS_L if idx % 2 else GRASS)
    # path door -> sidewalk
    path_len = yard + 1.2
    lbox(origin, facing, (door_x, 0.055, hd + path_len/2 - 0.6),
         (1.7, 0.05, path_len), PATH_C)

    # walls + plinth + floor band
    lbox(origin, facing, (0, 0.25, 0), (w+0.3, 0.5, d+0.3), CREAM)
    lbox(origin, facing, (0, wall_h/2 + 0.2, 0), (w, wall_h, d), wall)
    if floors == 2:
        lbox(origin, facing, (0, wall_h/2 + 0.2, 0), (w+0.24, 0.28, d+0.24), WHITE)
    top = wall_h + 0.2

    # roof: pitched gable / pyramid / flat with parapet
    style = rng.random()
    if style < 0.55:
        gable_roof(origin, facing, w+0.9, d+0.9, top, rng.uniform(1.8, 2.6), roof_c)
        if rng.random() < 0.5:  # chimney
            lbox(origin, facing, (hw-1.2, top+1.6, 0), (0.7, 1.6, 0.7), BRICK)
    elif style < 0.75:
        pyramid_roof(origin, facing, w+0.9, d+0.9, top, rng.uniform(2.0, 2.8), roof_c)
    else:
        lbox(origin, facing, (0, top+0.15, 0), (w+0.5, 0.3, d+0.5), roof_c)
        for sxx, szz, sx_, sz_ in ((0,hd+0.1,w+0.5,0.25),(0,-hd-0.1,w+0.5,0.25),
                                   (hw+0.1,0,0.25,d+0.5),(-hw-0.1,0,0.25,d+0.5)):
            lbox(origin, facing, (sxx, top+0.55, szz), (sx_, 0.55, sz_), wall)
        if rng.random() < 0.6:  # rooftop water tank
            lcyl(origin, facing, (-hw+1.4, top+0.95, -hd+1.4), 0.85, 0.85, 1.3,
                 C("212529"), seg=10)

    # door + frame + steps (+ porch)
    lbox(origin, facing, (door_x, 1.35, hd+0.04), (1.5, 2.7, 0.12), WHITE)
    lbox(origin, facing, (door_x, 1.3, hd+0.10), (1.15, 2.5, 0.12), door_c)
    lbox(origin, facing, (door_x+0.38, 1.3, hd+0.20), (0.12, 0.12, 0.1), GOLD)
    for i in range(2):
        lbox(origin, facing, (door_x, 0.28-0.14*i, hd+0.45+0.32*i),
             (2.0, 0.28-0.14*i, 0.65), SIDEWALK)
    if porch:
        pw = min(w*0.8, 6.5)
        lbox(origin, facing, (door_x, 3.05, hd+1.05), (pw, 0.22, 2.3), roof_c)
        for cx in (-pw/2+0.35, pw/2-0.35):
            lcyl(origin, facing, (door_x+cx, 1.5, hd+1.95), 0.14, 0.14, 3.0,
                 WHITE, seg=8)
        if floors == 2 and rng.random() < 0.6:  # balcony above porch
            lbox(origin, facing, (door_x, 3.35, hd+1.0), (pw, 0.18, 2.1), CREAM)
            lbox(origin, facing, (door_x, 3.95, hd+1.98), (pw, 0.12, 0.12), METAL_D)
            for i in range(7):
                lbox(origin, facing,
                     (door_x - pw/2 + 0.3 + i*(pw-0.6)/6, 3.68, hd+1.98),
                     (0.07, 0.55, 0.07), METAL_D)

    # windows: front (avoid door), back, sides; per floor
    for fl in range(floors):
        wy = 1.9 + fl * (wall_h/2)
        for wx in (-hw+1.6, hw-1.6):
            if fl == 0 and abs(wx - door_x) < 1.6:
                continue
            wall_window(origin, facing, "front", wx, wy, 1.3, 1.4, hw, hd, glass)
        for wx in (-hw+1.8, hw-1.8):
            wall_window(origin, facing, "back", wx, wy, 1.2, 1.3, hw, hd, glass)
        for side in ("left", "right"):
            for wz in (-hd+1.7, hd-1.7):
                if rng.random() < 0.8:
                    wall_window(origin, facing, side, wz, wy, 1.1, 1.3, hw, hd, glass)

    # AC unit on a side wall
    if rng.random() < 0.55:
        s = rng.choice([-1, 1])
        lbox(origin, facing, (s*(hw+0.28), 2.4, rng.uniform(-hd+1.5, hd-1.5)),
             (0.55, 0.8, 1.1), C("dee2e6"))

    # fence or hedge along the front garden line, gap at the path
    fence_z = hd + min(yard, 6.0) - 0.4
    if rng.random() < 0.55 and yard > 3.0:
        hedge = rng.random() < 0.5
        seg_w = (w + 4.4)/2 - 1.3
        for s in (-1, 1):
            cx = door_x + s*(1.3 + seg_w/2)
            if hedge:
                lbox(origin, facing, (cx, 0.55, fence_z), (seg_w, 1.1, 0.7), HEDGE)
            else:
                lbox(origin, facing, (cx, 0.5, fence_z), (seg_w, 0.14, 0.1), WHITE)
                lbox(origin, facing, (cx, 0.95, fence_z), (seg_w, 0.14, 0.1), WHITE)
                n = max(2, int(seg_w / 1.1))
                for i in range(n + 1):
                    lbox(origin, facing,
                         (cx - seg_w/2 + i*seg_w/n, 0.55, fence_z),
                         (0.13, 1.1, 0.13), WHITE)
        for s in (-1, 1):  # gate posts
            lbox(origin, facing, (door_x + s*1.25, 0.75, fence_z),
                 (0.32, 1.5, 0.32), CREAM)

    # door world position (just outside the door, on the steps)
    door = place(origin, facing, (door_x, 0.0, hd + 0.9))
    # AABB: body + porch/steps expansion toward the front
    expand = 2.2 if porch else 0.9
    fx, _, fz = front_vec(facing)
    hx = (d/2 if fx != 0 else w/2)
    hz = (w/2 if fx != 0 else d/2)
    minx, maxx = x-hx, x+hx; minz, maxz = z-hz, z+hz
    if fx > 0: maxx += expand
    elif fx < 0: minx -= expand
    if fz > 0: maxz += expand
    elif fz < 0: minz -= expand
    return {"pos": [x, 0.0, z], "door": [round(door[0],2), 0.0, round(door[2],2)],
            "facing_deg": facing, "aabb": [round(minx,2), round(minz,2),
                                           round(maxx,2), round(maxz,2)],
            "area": area}

# ---------------------------------------------------------------- specials
def build_depot():
    """Orange depot terminating main street at the south end, front north."""
    origin, yaw = (0.0, 0.0, 99.0), 180
    w, d, h = 22.0, 16.0, 7.0
    # forecourt apron over the road end + painted pickup bay
    B.box((0, 0.10, 88.5), (20, 0.06, 7), C("adb5bd"))
    for sx in (-3.2, 3.2):
        B.box((sx, 0.145, 87.0), (0.4, 0.03, 6.4), YELLOW)
    B.box((0, 0.145, 83.9), (6.8, 0.03, 0.4), YELLOW)
    lbox(origin, yaw, (0, h/2, 0), (w, h, d), ORANGE)
    lbox(origin, yaw, (0, 0.4, 0), (w+0.4, 0.8, d+0.4), ORANGE_D)
    lbox(origin, yaw, (0, h+0.25, 0), (w+0.8, 0.5, d+0.8), METAL_D)   # roof slab
    lbox(origin, yaw, (0, h-0.9, d/2+0.15), (w*0.82, 1.5, 0.3), WHITE)  # sign band
    lbox(origin, yaw, (0, h-0.9, d/2+0.32), (w*0.6, 0.9, 0.06), ORANGE_D)
    # three loading-bay shutters on the front (local +Z faces north)
    for i, bx in enumerate((-6.8, 0.0, 6.8)):
        lbox(origin, yaw, (bx, 2.1, d/2+0.08), (4.6, 4.2, 0.16), METAL)
        for k in range(5):
            lbox(origin, yaw, (bx, 0.7 + k*0.75, d/2+0.18), (4.6, 0.12, 0.06), METAL_D)
        lbox(origin, yaw, (bx, 4.45, d/2+0.1), (4.9, 0.35, 0.2), ORANGE_D)
    # side windows + personnel door
    for side in ("left", "right"):
        for wz in (-4.5, 0.0, 4.5):
            wall_window(origin, yaw, side, wz, 5.2, 2.2, 1.4, w/2, d/2, GLASS)
    lbox(origin, yaw, (-9.6, 1.25, d/2+0.08), (1.3, 2.5, 0.14), DOOR_D)
    # parcel crates stacked by the bays + flag pole
    rng = random.Random(7)
    for i in range(9):
        cx = -9.5 + (i % 3) * 1.35; cz = 88.0 + (i // 3) * 0.0
        cy = 0.55 + (i // 3) * 1.05
        B.box((cx + rng.uniform(-0.08, 0.08), cy, 89.6), (1.15, 1.0, 1.15),
              C("d9a05b") if i % 2 else C("c98a3d"),
              Ry(rng.uniform(-12, 12)))
    B.cyl((9.8, 4.5, 89.5), 0.09, 0.06, 9.0, METAL, seg=8)
    B.box((10.75, 8.45, 89.5), (1.8, 1.05, 0.06), MOSQUE_GR)
    B.box((10.15, 8.45, 89.5), (0.6, 1.05, 0.07), WHITE)
    return {"pos": [0.0, 0.0, 99.0], "pickup": [0.0, 0.0, 87.0],
            "facing_deg": 180}

SHOP_DEFS = [("Chai Dhaba", C("e8590c")), ("Mobile Shop", C("1971c2")),
             ("Grocery Store", C("2f9e44")), ("Bakery", C("e64980")),
             ("Pharmacy", C("0ca678"))]

def build_shops():
    """Row of 5 shops on the east side of main street (SE quadrant),
    facing west (270). Centres z = 11.9 .. 43.1 step 7.8, x = 17."""
    shops = []
    for i, (name, colour) in enumerate(SHOP_DEFS):
        z = 11.9 + i * 7.8
        origin, yaw = (17.0, 0.0, z), 270
        w, d, h = 7.2, 9.0, 4.3     # w along street (local X -> world Z)
        lbox(origin, yaw, (0, h/2, 0), (w, h, d), CREAM)
        lbox(origin, yaw, (0, h+0.18, 0), (w+0.5, 0.36, d+0.5), colour)
        # blank signboard for a Godot Label3D
        lbox(origin, yaw, (0, h-0.55, d/2+0.22), (w-0.4, 1.15, 0.28), WHITE)
        lbox(origin, yaw, (0, h-0.55, d/2+0.38), (w-0.4, 0.22, 0.05), colour)
        # glass shopfront + door
        lbox(origin, yaw, (-1.1, 1.45, d/2+0.06), (4.2, 2.9, 0.12), GLASS)
        lbox(origin, yaw, (-1.1, 1.45, d/2+0.14), (0.12, 2.9, 0.06), WHITE)
        lbox(origin, yaw, (2.35, 1.35, d/2+0.08), (1.25, 2.7, 0.14), colour)
        # striped awning sloping down toward the street
        lbox(origin, yaw, (0, 3.02, d/2+0.95), (w-0.3, 0.12, 2.1), colour,
             pitch=18)
        for k in range(4):
            lbox(origin, yaw, (-w/2+1.0+k*1.75, 3.06, d/2+0.95),
                 (0.85, 0.13, 2.1), WHITE, pitch=18)
        lbox(origin, yaw, (0, 0.12, d/2+0.8), (w-0.6, 0.24, 1.7), SIDEWALK)
        # crates / barrels out front on some
        if i % 2 == 0:
            p = place(origin, yaw, (-w/2+0.9, 0.45, d/2+1.5))
            B.box(p, (0.9, 0.9, 0.9), C("d9a05b"), Ry(15*i))
        else:
            p = place(origin, yaw, (w/2-0.8, 0.5, d/2+1.4))
            B.cyl(p, 0.42, 0.42, 1.0, colour, seg=10)
        sign = place(origin, yaw, (0, h-0.55, d/2+0.55))
        shops.append({"name": name, "pos": [17.0, 0.0, round(z, 2)],
                      "facing_deg": 270,
                      "sign": [round(sign[0],2), round(sign[1],2),
                               round(sign[2],2)]})
    return shops

def build_mosque():
    """Mosque in 32-B (NE) on lot (38,-38), front facing east (90)
    toward road x=55. Green dome, 4 corner domes, 2 minarets."""
    origin, yaw = (36.0, 0.0, -38.0), 90
    w, d, h = 18.0, 16.0, 6.0       # local X -> world -Z.. ; front +X world
    lbox(origin, yaw, (0, 0.3, 0), (w+1.2, 0.6, d+1.2), SAND)       # plinth
    lbox(origin, yaw, (0, h/2+0.3, 0), (w, h, d), CREAM)
    lbox(origin, yaw, (0, h+0.55, 0), (w+0.7, 0.5, d+0.7), WHITE)   # cornice
    # central dome on a drum
    lcyl(origin, yaw, (0, h+1.3, 0), 5.2, 5.2, 1.1, WHITE, seg=14)
    dome_c = place(origin, yaw, (0, h+1.85, 0))
    B.sphere(dome_c, 5.2, MOSQUE_GR, seg=14, rings=7, squash=0.92,
             hemisphere=True)
    B.cyl((dome_c[0], dome_c[1]+5.15, dome_c[2]), 0.07, 0.05, 1.5, GOLD, seg=6)
    B.sphere((dome_c[0], dome_c[1]+5.95, dome_c[2]), 0.34, GOLD, seg=8, rings=5)
    # corner domes
    for cx in (-w/2+1.8, w/2-1.8):
        for cz in (-d/2+1.8, d/2-1.8):
            p = place(origin, yaw, (cx, h+0.8, cz))
            B.sphere(p, 1.7, MOSQUE_GR, seg=10, rings=5, squash=0.9,
                     hemisphere=True)
    # arched windows (tall teal) front + sides, main door east
    for wx in (-6.0, -3.0, 3.0, 6.0):
        wall_window(origin, yaw, "front", wx, 3.1, 1.5, 3.4, w/2, d/2,
                    TEAL, WHITE)
    for side in ("left", "right"):
        for wz in (-4.5, 0.0, 4.5):
            wall_window(origin, yaw, side, wz, 3.1, 1.4, 3.2, w/2, d/2,
                        TEAL, WHITE)
    lbox(origin, yaw, (0, 1.9, d/2+0.1), (2.4, 3.8, 0.18), DOOR_D)
    lbox(origin, yaw, (0, 4.15, d/2+0.12), (3.0, 0.7, 0.2), MOSQUE_GR)
    for i in range(3):
        lbox(origin, yaw, (0, 0.42-0.14*i, d/2+0.55+0.34*i),
             (3.4, 0.42-0.14*i, 0.7), SAND)
    # two minarets flanking the front (world x=45, z=-45 / -31)
    for mz in (-45.0, -31.0):
        B.cyl((45.0, 1.0, mz), 1.5, 1.5, 2.0, SAND, seg=10)
        B.cyl((45.0, 8.0, mz), 1.05, 0.8, 12.0, CREAM, seg=10)
        B.cyl((45.0, 12.6, mz), 1.55, 1.55, 0.5, WHITE, seg=10)   # balcony
        B.cyl((45.0, 14.3, mz), 0.75, 0.65, 2.9, CREAM, seg=10)
        B.cone((45.0, 17.3, mz), 1.25, 3.1, MOSQUE_GR, seg=10)
        B.sphere((45.0, 19.15, mz), 0.3, GOLD, seg=8, rings=5)
        B.box((45.0, 9.5, mz), (0.5, 1.6, 2.3), TEAL)             # slit window
    # low courtyard wall east side with gate gap + path to sidewalk
    for gz in (-44.5, -31.5):
        B.box((46.8, 0.55, gz), (0.35, 1.1, 7.0), SAND)
    B.box((46.2, 0.05, -38.0), (3.6, 0.06, 3.2), PATH_C)
    return {"pos": [36.0, 0.0, -38.0], "facing_deg": 90, "area": "32-B"}

# ---------------------------------------------------------------- props
def tree(x, z, rng, palm=False, scale=1.0):
    if palm:
        # segmented leaning trunk + fronds
        lean = rng.uniform(-0.14, 0.14)
        px, pz = x, z
        for i in range(4):
            B.cyl((px, 0.8+i*1.35, pz), 0.24-0.03*i, 0.21-0.03*i, 1.5,
                  TRUNK, seg=7)
            px += lean; pz += lean*0.6
        top = (px, 6.1, pz)
        for i in range(7):
            a = math.radians(i * 51.4 + rng.uniform(-8, 8))
            frond_c = (top[0] + math.sin(a)*1.55, top[1]+0.25,
                       top[2] + math.cos(a)*1.55)
            B.box(frond_c, (0.55, 0.09, 3.3), LEAF if i % 2 else LEAF_D,
                  mm(Ry(math.degrees(a)), Rx(24)))
        B.sphere(top, 0.42, C("8a5a2b"), seg=7, rings=5)
        return
    h = rng.uniform(1.6, 2.4) * scale
    B.cyl((x, h/2, z), 0.22*scale, 0.15*scale, h, TRUNK, seg=7)
    greens = [LEAF, LEAF_L, LEAF_D]
    if rng.random() < 0.35:      # pine: stacked cones
        for i in range(3):
            B.cone((x, h + 0.9 + i*1.05, z), (1.75-0.45*i)*scale, 2.1,
                   greens[i % 3], seg=9)
    else:                        # round canopy: 2-3 spheres
        B.sphere((x, h+1.55*scale, z), rng.uniform(1.5, 1.95)*scale,
                 rng.choice(greens), seg=9, rings=6, squash=0.92)
        B.sphere((x+rng.uniform(-0.9,0.9), h+2.35*scale, z+rng.uniform(-0.9,0.9)),
                 rng.uniform(0.95, 1.3)*scale, rng.choice(greens),
                 seg=8, rings=5, squash=0.92)
        if rng.random() < 0.5:
            B.sphere((x+rng.uniform(-1.1,1.1), h+1.0*scale,
                      z+rng.uniform(-1.1,1.1)), 0.85*scale,
                     rng.choice(greens), seg=8, rings=5)

def street_lamp(x, z, facing):
    B.cyl((x, 2.6, z), 0.11, 0.08, 5.2, METAL_D, seg=7)
    arm = place((x, 0, z), facing, (0, 5.25, 0.85))
    lbox((x, 0, z), facing, (0, 5.25, 0.85), (0.12, 0.12, 1.8), METAL_D)
    head = place((x, 0, z), facing, (0, 5.12, 1.65))
    B.box(head, (0.55, 0.22, 0.9), LAMP, Ry(facing))

def car(x, z, facing, colour, kind="car"):
    origin = (x, 0.0, z)
    if kind == "bus":
        w, ln, h = 2.5, 10.0, 3.0
        lbox(origin, facing, (0, 1.75, 0), (w, 2.5, ln), colour)
        lbox(origin, facing, (0, 2.35, 0), (w+0.06, 0.95, ln-0.7), GLASS)
        lbox(origin, facing, (0, 0.62, 0), (w+0.04, 0.35, ln-0.4), WHITE)
        wheel_r, wz = 0.52, ln/2 - 1.7
    elif kind == "truck":
        w, ln = 2.4, 7.6
        lbox(origin, facing, (0, 2.05, -1.15), (w, 3.1, 5.1), WHITE)  # cargo
        lbox(origin, facing, (0, 1.25, 2.55), (w-0.15, 1.9, 2.1), colour)  # cab
        lbox(origin, facing, (0, 1.72, 3.45), (w-0.35, 0.85, 0.5), GLASS)
        wheel_r, wz = 0.52, 2.6
    else:
        w, ln = 1.85, 4.3
        lbox(origin, facing, (0, 0.62, 0), (w, 0.72, ln), colour)
        lbox(origin, facing, (0, 1.22, -0.25), (w-0.28, 0.62, ln*0.52), GLASS)
        lbox(origin, facing, (0, 1.56, -0.25), (w-0.2, 0.12, ln*0.56), colour)
        lbox(origin, facing, (0, 0.42, ln/2+0.03), (w-0.2, 0.3, 0.1), METAL_D)
        for sx in (-0.6, 0.6):
            lbox(origin, facing, (sx, 0.72, ln/2+0.04), (0.42, 0.24, 0.08), LAMP)
            lbox(origin, facing, (sx, 0.72, -ln/2-0.04), (0.42, 0.24, 0.08), RED)
        wheel_r, wz = 0.36, ln/2 - 0.95
    for sx in (-1, 1):
        for szz in (-wz, wz):
            lcyl(origin, facing, (sx*(w/2-0.05), wheel_r, szz),
                 wheel_r, wheel_r, 0.3, C("212529"), seg=10, roll=90)
            lcyl(origin, facing, (sx*(w/2+0.06), wheel_r, szz),
                 wheel_r*0.45, wheel_r*0.45, 0.32, METAL, seg=8, roll=90)

def bench(x, z, facing):
    origin = (x, 0.0, z)
    lbox(origin, facing, (0, 0.48, 0), (2.0, 0.12, 0.55), TRUNK)
    lbox(origin, facing, (0, 0.92, -0.28), (2.0, 0.5, 0.1), TRUNK, pitch=-12)
    for sx in (-0.85, 0.85):
        lbox(origin, facing, (sx, 0.24, 0), (0.12, 0.48, 0.5), METAL_D)

def billboard(x, z, facing, colour):
    origin = (x, 0.0, z)
    for sx in (-2.2, 2.2):
        lcyl(origin, facing, (sx, 2.2, 0), 0.16, 0.16, 4.4, METAL_D, seg=8)
    lbox(origin, facing, (0, 5.6, 0), (6.4, 3.0, 0.25), colour)
    lbox(origin, facing, (0, 5.6, 0.16), (5.7, 2.35, 0.08), WHITE)
    lbox(origin, facing, (0, 4.55, 0.2), (5.7, 0.5, 0.08), colour)

def bunting(z):
    """Flag string across main street (x=0) at height ~5.4."""
    for sx in (-7.6, 7.6):
        B.cyl((sx, 2.8, z), 0.09, 0.07, 5.6, METAL_D, seg=7)
    cols = [RED, YELLOW, TEAL, C("e64980"), C("4dabf7"), MOSQUE_GR]
    for i in range(13):
        t = i / 12.0
        x = -7.6 + t * 15.2
        y = 5.55 - math.sin(t * math.pi) * 0.85
        B.poly([(x-0.42, y, z), (x+0.42, y, z), (x, y-0.95, z)], cols[i % 6])
        B.poly([(x+0.42, y, z), (x-0.42, y, z), (x, y-0.95, z)], cols[i % 6])

def wind_turbine(x, z, yaw):
    B.cyl((x, 14, z), 0.9, 0.45, 28, WHITE, seg=9)
    hub = place((x, 0, z), yaw, (0, 28.4, 1.2))
    B.sphere(hub, 0.85, WHITE, seg=8, rings=5)
    for i in range(3):
        ang = i * 120 + 25
        blade_c = place((x, 0, z), yaw, (0, 28.4, 1.35))
        rot = mm(Ry(yaw), Rz(ang))
        off = apply(rot, (0, 5.2, 0))
        B.box((blade_c[0]+off[0], blade_c[1]+off[1], blade_c[2]+off[2]),
              (0.85, 10.4, 0.18), WHITE, rot)

SPECIAL_ZONES = [(-12, 82, 12, 110),      # depot + forecourt
                 (8, 6, 23, 50),          # shop row
                 (26, -49, 49, -27)]      # mosque

def point_blocked(x, z, houses, margin=1.2):
    if abs(x) > 105 or abs(z) > 105:
        return True
    for r in ROADS:
        if abs(x - r) < CORRIDOR_HALF + 1.2 or abs(z - r) < CORRIDOR_HALF + 1.2:
            return True
    for (a, b, c, d) in SPECIAL_ZONES:
        if a - margin < x < c + margin and b - margin < z < d + margin:
            return True
    for h in houses:
        a, b, c, d = h["aabb"]
        if a - margin < x < c + margin and b - margin < z < d + margin:
            return True
        if math.dist((x, z), (h["door"][0], h["door"][2])) < 4.0:
            return True
    return False

def build_props(houses):
    rng = random.Random(4242)
    # garden / park trees (rejection sampled clear of roads & houses)
    placed, tries = 0, 0
    while placed < 78 and tries < 900:
        tries += 1
        x, z = rng.uniform(-104, 104), rng.uniform(-104, 104)
        if point_blocked(x, z, houses, margin=1.6):
            continue
        tree(x, z, rng, palm=rng.random() < 0.14,
             scale=rng.uniform(0.85, 1.25))
        placed += 1
    # street trees just behind sidewalks
    for x in ROADS:
        for s in (-1, 1):
            z = -99.0
            while z < 104:
                zz = z + rng.uniform(-2, 2)
                if all(abs(zz - rz) > 12 for rz in ROADS) and \
                   not point_blocked(x + s*9.8, zz, houses, margin=0.4):
                    tree(x + s*9.8, zz, rng, palm=rng.random() < 0.18)
                z += 23
    for z in ROADS:
        for s in (-1, 1):
            x = -99.0
            while x < 104:
                xx = x + rng.uniform(-2, 2)
                if all(abs(xx - rx) > 12 for rx in ROADS) and \
                   not point_blocked(xx, z + s*9.8, houses, margin=0.4):
                    tree(xx, z + s*9.8, rng, palm=rng.random() < 0.18)
                x += 23
    # palms flanking the depot forecourt
    tree(-10.6, 84.5, rng, palm=True); tree(10.6, 84.5, rng, palm=True)

    # street lamps along every road, alternating sides
    for ri, x in enumerate(ROADS):
        z, k = -96.0 + ri*8, 0
        while z < 104:
            if all(abs(z - rz) > 11 for rz in ROADS) and not (x == 0 and z > 78):
                s = 1 if k % 2 == 0 else -1
                street_lamp(x + s*7.4, z, 270 if s > 0 else 90)
            z += 24; k += 1
    for ri, z in enumerate(ROADS):
        x, k = -96.0 + ri*8, 0
        while x < 104:
            if all(abs(x - rx) > 11 for rx in ROADS):
                s = 1 if k % 2 == 0 else -1
                street_lamp(x, z + s*7.4, 180 if s > 0 else 0)
            x += 24; k += 1

    # parked cars (14) + bus + truck, at road edges facing along the road
    car_spots = [(-50.7,-88,0),(-59.3,-34,180),(-50.7,26,0),(-59.3,80,180),
                 (59.3,-84,180),(50.7,-14,0),(59.3,38,180),(50.7,88,0),
                 (4.3,-30,0),(-4.3,64,180),(4.3,-96,0),
                 (-84,-59.3,90),(30,-50.7,270),(-30,59.3,90)]
    for i, (x, z, f) in enumerate(car_spots):
        car(x, z, f, CARS[i % len(CARS)])
    car(-4.3, -72, 180, C("ffd43b"), kind="bus")
    car(4.3, 72, 0, ORANGE, kind="truck")

    # benches, dustbins, billboards, bunting
    bench(9.8, 15.8, 270); bench(9.8, 31.4, 270); bench(44.8, -41.5, 90)
    bench(-8.0, 86.0, 180); bench(88, 79, 180); bench(-88, -79, 0)
    for (x, z) in [(10.2,8.8),(10.2,46.8),(47.5,-34.0),(6.0,85.0),
                   (9.6,9.6),(-9.6,-9.6),(64.6,64.6),(-64.6,-64.6)]:
        B.cyl((x, 0.45, z), 0.34, 0.3, 0.9, TEAL, seg=9)
        B.cyl((x, 0.95, z), 0.37, 0.37, 0.12, METAL_D, seg=9)
    billboard(10, -65, 0, C("1971c2"))
    billboard(-65, 10, 90, C("e8590c"))
    billboard(67, 63.5, 180, C("2f9e44"))
    bunting(18); bunting(32); bunting(-30)

    # distance dressing: wind turbines + hills outside the playable area
    wind_turbine(-150, -135, 0); wind_turbine(-85, -168, 15)
    wind_turbine(145, -142, -10); wind_turbine(172, 55, 270)
    for (x, z, r, h) in [(-175,-55,42,17),(185,-95,48,20),(-165,125,44,15),
                         (155,165,52,19),(0,-195,60,22)]:
        B.cone((x, h/2 - 0.1, z), r, h, GRASS_D, seg=11)
    # low-poly clouds
    for (x, y, z, s) in [(-70,62,-90,1.2),(45,68,-60,1.0),(90,60,40,1.3),
                         (-95,66,55,1.0),(0,72,95,1.15),(-30,64,-140,1.4)]:
        for dx, r in ((0,6.5),(-5.5,4.5),(5.5,4.8),(2.5,5.2)):
            B.sphere((x+dx*s, y, z), r*s, WHITE, seg=9, rings=6, squash=0.55)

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

    root = Node(name="City", children=list(range(len(nodes))))
    nodes.append(root)
    gltf = GLTF2(scene=0, scenes=[Scene(nodes=[len(nodes)-1])], nodes=nodes,
                 meshes=meshes, materials=materials, accessors=accessors,
                 bufferViews=buffer_views,
                 buffers=[Buffer(byteLength=len(blob))])
    gltf.set_binary_blob(bytes(blob))
    gltf.save_binary(path)
    return len(meshes)

# ---------------------------------------------------------------- main
def main():
    os.makedirs(ASSETS, exist_ok=True)
    build_ground_and_roads()

    lots = house_lots()
    assert len(lots) == 64, len(lots)
    names = NAMES * 4
    random.Random(11).shuffle(names)
    numbers = random.Random(23).sample(range(100, 10000), 64)
    houses = []
    for i, (area, x, z, facing, kind) in enumerate(lots):
        h = build_house(i, area, x, z, facing, kind)
        houses.append({"id": i, "name": names[i], "number": numbers[i],
                       "area": area, "pos": h["pos"], "door": h["door"],
                       "facing_deg": facing, "aabb": h["aabb"]})

    depot = build_depot()
    shops = build_shops()
    mosque = build_mosque()
    build_props(houses)

    data = {
        "houses": houses,
        "depot": depot,
        "shops": shops,
        "mosque": mosque,
        "areas": [{"name": a, "center": [sx*55.0, 0.0, sz*55.0]}
                  for a, sx, sz in AREAS],
        "bounds": BOUNDS,
        "roads_x": ROADS,
        "roads_z": list(ROADS),
        "road_half_width": ROAD_HALF,
        "corridor_half_width": CORRIDOR_HALF,
        "facing_convention": "0=+Z(south) 90=+X(east) 180=-Z(north) "
                             "270=-X(west); front=(sin,0,cos) of facing_deg",
    }
    with open(os.path.join(ASSETS, "houses.json"), "w") as f:
        json.dump(data, f, indent=1)

    glb_path = os.path.join(ASSETS, "city.glb")
    mesh_count = write_glb(glb_path)

    # ---- validation: reload GLB + check JSON invariants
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
    assert len(houses) == 64
    assert len({h["number"] for h in houses}) == 64
    for a, _, _ in AREAS:
        n = sum(1 for h in houses if h["area"] == a)
        assert n == 16, (a, n)
    # no house AABB overlaps another house AABB
    for i in range(64):
        for j in range(i+1, 64):
            a, b = houses[i]["aabb"], houses[j]["aabb"]
            assert not (a[0] < b[2] and b[0] < a[2] and
                        a[1] < b[3] and b[1] < a[3]), (i, j)
    size = os.path.getsize(glb_path)
    print(json.dumps({
        "glb": glb_path, "file_bytes": size,
        "file_mb": round(size/1e6, 2), "meshes": mesh_count,
        "materials": len(g.materials), "triangles": tris, "vertices": verts,
        "bounds_min": [round(v,1) for v in mins],
        "bounds_max": [round(v,1) for v in maxs],
        "houses": len(houses),
        "per_area": {a: sum(1 for h in houses if h["area"] == a)
                     for a, _, _ in AREAS},
        "unique_numbers": len({h["number"] for h in houses}),
        "shops": [s["name"] for s in shops],
        "depot": depot, "mosque": mosque,
    }, indent=1))

if __name__ == "__main__":
    main()
