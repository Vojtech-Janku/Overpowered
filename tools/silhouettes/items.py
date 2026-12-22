"""The Agora's items, drawn to fit each pose, so that a bought item is worn by the avatar.

An item is drawn on a finished, posed Figure into an Art: pieces behind the body ({back}),
pieces over it ({front}), thin lines and accents in colour. Every pose offers the same anchors,
read from its joints: the head, the hand that holds the weapon and the free hand, the shoulders,
the waist and the feet. So each item is drawn once, here, and fits all fifteen figures.

Like the figures, items are black with thin dark-grey lines; colour only where the item calls
for it (gold trim, ice, light, embers).
"""
import math
import random

from shapely.geometry import LineString, MultiLineString, Polygon, box
from shapely.ops import unary_union

from figure import GROUND
from geo import (add, ang, angle_of, blob, circ, curve, dist, ell, hull2, lerp, mul, norm, outline,
                 perp, poly, rot, stroke, tapered, v)

S = "s"
GOLD = "#d4ad57"
SILVER = "#cdd3dd"
BRONZE = "#c08a48"
EMBER = "#ff7a2a"
ICE = "#c4ecff"
LIGHT = "#fff1bd"
BONE = "#ddd3bd"
WHITE = "#ece9e2"
CRIMSON = "#5c1019"
FUR = "#34322f"
FUR_LINE = "#58544d"
PAPER = "#e6dcc4"
VIOLET = "#b79cff"
LANTERN = "#ffcf7a"
# The glow of the eyes and the runes, in each class's own colour.
CLASS_GLOW = {"fighter": "#ffb15a", "sorcerer": "#cdb8ff", "bard": "#9ff0e0"}


class Art:
    """One item drawn for one pose."""

    def __init__(self, f):
        self.f = f
        self.back, self.front, self.lines, self.accents = [], [], [], []
        # Which of the item's two pictures its lines and accents go on; by default the front one,
        # or the back one when the item has nothing in front of the body.
        self.accent_layer = None

    def glow(self, shape, color, opacity=0.9, halo=0.0):
        if halo:
            self.accents.append(("glow", shape.buffer(halo), (color, 0.22)))
        self.accents.append(("glow", shape, (color, opacity)))

    def stroke(self, line, color, width=0.8, opacity=0.9):
        self.accents.append(("stroke", line, (color, width, opacity)))


# ---------------------------------------------------------------- anchors
def grip(f):
    """Where the weapon hand is, which way the weapon points, and on which side of the body."""
    g = f.grip
    return (g["x"], g["y"]), ang(g["angle"]), g.get("z", "front")


def free_side(f):
    """The hand that does not hold the weapon: "l" or "r"; None when both hands are on it."""
    hand = f.grip.get("hand", "l")
    if len(hand) > 1:
        return None
    return "r" if hand == "l" else "l"


def away(f):
    """+1 when the free side of the figure is on the right of the picture, -1 when on the left."""
    g, _, _ = grip(f)
    return 1 if g[0] < f.j["S"][0] else -1


def reach(start, d, want, margin=3.0):
    """How far a weapon may run from {start} along {d} and stay inside the picture, above the ground."""
    best = want
    for axis, lo, hi in ((0, margin, 200 - margin), (1, margin, GROUND + 1)):
        if abs(d[axis]) < 1e-6:
            continue
        edge = hi if d[axis] > 0 else lo
        best = min(best, (edge - start[axis]) / d[axis])
    return max(best, want * 0.45)


def torso(f):
    """The trunk: the pose's own torso when it has one, else a shape from shoulders to hips."""
    if getattr(f, "torso_shape", None) is not None:
        return f.torso_shape
    j = f.j
    return outline([add(j["ls"], (-3, 0)), add(j["rs"], (3, 0)), add(j["rh"], (4, 4)), add(j["lh"], (-4, 4))])


def waist(f, at=0.84):
    """The waistline: its centre, the unit vector across it, and its half width."""
    j = f.j
    c = lerp(j["S"], j["P"], at)
    across = norm(v(j["lh"], j["rh"])) if dist(j["lh"], j["rh"]) > 6 else (1.0, 0.0)
    shape = torso(f)
    line = LineString([add(c, mul(across, -40)), add(c, mul(across, 40))]).intersection(shape)
    half = line.length / 2 if not line.is_empty else 12.0
    return c, across, max(half, 9.0)


def above(shape, c, across, keep_up=True):
    """The part of {shape} on the shoulders' side of the line through {c} along {across}."""
    up = perp(across)
    if up[1] > 0:
        up = mul(up, -1)
    if not keep_up:
        up = mul(up, -1)
    far = 400
    half = Polygon([add(c, mul(across, -far)), add(c, mul(across, far)),
                    add(c, mul(across, far), mul(up, far)), add(c, mul(across, -far), mul(up, far))])
    return shape.intersection(half)


def head_r(f):
    return f.b["head"]


def head_outline(f, pts):
    return outline([(*f.at_head(p[0], p[1]), *p[2:]) for p in pts])


# ---------------------------------------------------------------- weapons
def scratch(f):
    """An empty copy of the figure to draw a borrowed weapon on, without touching the figure."""
    return f.keep(lambda i: False)


def take_weapon(art, t, z):
    target = art.back if z == "back" else art.front
    target += t.weapon
    art.lines += t.weapon_lines
    art.accents += t.accents


def sword(f, grip, deg, blade=110.0, width=7.0, guard=24.0, handle=14.0, pommel=3.4, point=12.0, fuller=True,
          guard_curve=3.0, z="back"):
    d = ang(deg)
    n = perp(d)
    g0 = add(grip, mul(d, handle * 0.5 + 1))
    base = add(g0, mul(d, 2.5))
    tip = add(base, mul(d, blade))
    shoulder = add(base, mul(d, blade - point))
    blade_shape = poly([add(base, mul(n, width / 2)), add(shoulder, mul(n, width / 2 * 0.82)), tip,
                        add(shoulder, mul(n, -width / 2 * 0.82)), add(base, mul(n, -width / 2))])
    guard_shape = unary_union([
        tapered([add(g0, mul(n, -guard / 2), mul(d, -guard_curve)), g0, add(g0, mul(n, guard / 2), mul(d, -guard_curve))], 4.2, 4.2),
        circ(add(g0, mul(n, -guard / 2), mul(d, -guard_curve)), 2.6), circ(add(g0, mul(n, guard / 2), mul(d, -guard_curve)), 2.6),
        hull2(g0, 3.8, add(g0, mul(d, 4)), 2.5)])
    handle_shape = hull2(add(grip, mul(d, -handle * 0.5)), 2.3, g0, 2.5)
    pommel_shape = circ(add(grip, mul(d, -handle * 0.5 - pommel)), pommel)
    f.weapon += [blade_shape, guard_shape, handle_shape, pommel_shape]
    if fuller:
        f.weapon_lines.append(LineString([add(base, mul(d, 5)), add(base, mul(d, blade * 0.72))]))
    f.weapon_lines.append(LineString([add(g0, mul(n, -guard / 2 + 2), mul(d, 2.2 - guard_curve * 0.4)),
                                      add(g0, mul(d, 2.6)),
                                      add(g0, mul(n, guard / 2 - 2), mul(d, 2.2 - guard_curve * 0.4))]))
    f.grip = dict(x=grip[0], y=grip[1], angle=deg, z=z)


def dark_iron_greatsword(a):
    f = a.f
    g, d, z = grip(f)
    t = scratch(f)
    blade = reach(add(g, mul(d, 14)), d, 150 * f.scale)
    sword(t, g, angle_of(d), blade=blade, width=21 * f.scale, guard=34 * f.scale, handle=22 * f.scale,
          pommel=5 * f.scale, point=9 * f.scale, fuller=False, z=z)
    take_weapon(a, t, z)
    # One plate: a long bevel instead of a fuller.
    n = perp(d)
    base = add(g, mul(d, 16 * f.scale))
    a.lines.append(LineString([add(base, mul(n, 3)), add(base, mul(d, blade * 0.92), mul(n, 3))]))


def broken_sword(a):
    f = a.f
    g, d, z = grip(f)
    n = perp(d)
    sc = f.scale
    g0 = add(g, mul(d, 8 * sc))
    pieces = [hull2(add(g, mul(d, -8 * sc)), 2.3, g0, 2.5), circ(add(g, mul(d, -11.5 * sc)), 3.3),
              tapered([add(g0, mul(n, -12 * sc), mul(d, -2)), g0, add(g0, mul(n, 12 * sc), mul(d, -2))], 4, 4)]
    # A hand's length of blade, snapped in a jagged line.
    stub = 26 * sc
    e = add(g0, mul(d, stub))
    pieces.append(poly([add(g0, mul(n, 4)), add(e, mul(n, 3.6), mul(d, 2)), add(e, mul(n, 1), mul(d, -4)),
                        add(e, mul(n, -0.5), mul(d, 5)), add(e, mul(n, -2.2), mul(d, -1)), add(e, mul(n, -3.6), mul(d, 3)),
                        add(g0, mul(n, -4))]))
    (a.back if z == "back" else a.front).extend(pieces)
    # The blade of light growing where the rest used to be.
    tip = add(e, mul(d, reach(e, d, 90 * sc)))
    light = poly([add(e, mul(n, 3.4)), add(lerp(e, tip, 0.85), mul(n, 2.2)), tip, add(lerp(e, tip, 0.85), mul(n, -2.2)),
                  add(e, mul(n, -3.4))])
    a.glow(light, LIGHT, 0.55, halo=2.6)
    a.stroke(LineString([add(e, mul(d, 3)), lerp(e, tip, 0.9)]), "#ffffff", 0.7, 0.8)


def orbiting_stones_staff(a):
    f = a.f
    g, d, z = grip(f)
    n = perp(d)
    sc = f.scale
    bottom = add(g, mul(d, -reach(g, mul(d, -1), 40 * sc)))
    top = add(g, mul(d, reach(g, d, 92 * sc) - 14 * sc))
    pieces = [tapered([bottom, top], 3.0, 3.8)]
    c = add(top, mul(d, 7 * sc))
    pieces.append(blob([add(top, mul(n, -4)), add(c, mul(n, -5), mul(d, 2)), add(c, mul(d, 6)), add(c, mul(n, 5), mul(d, 2)),
                        add(top, mul(n, 4))], 5))
    rnd = random.Random(5)
    for i in range(5):
        t = i / 5 * math.tau + 0.4
        p = add(c, mul(n, math.cos(t) * 15 * sc), mul(d, math.sin(t) * 6 * sc))
        r = rnd.uniform(2.2, 3.4) * sc
        pieces.append(blob([add(p, rot((r, 0), k * 72 + rnd.uniform(-15, 15))) for k in range(5)], 4))
    (a.back if z == "back" else a.front).extend(pieces)
    a.accents.append(("ring", ell(c, 15 * sc, 6 * sc, angle_of(n)), "#9fb2ff"))


def ice_scythe(a):
    f = a.f
    g, d, z = grip(f)
    n = perp(d)
    sc = f.scale
    bottom = add(g, mul(d, -reach(g, mul(d, -1), 34 * sc)))
    top = add(g, mul(d, reach(g, d, 100 * sc) - 4))
    shaft = [tapered(curve([bottom, lerp(bottom, top, 0.5), add(top, mul(n, 2))], 6), 3.0, 3.4),
             hull2(add(top, mul(d, -4)), 3.4, top, 3.4)]
    (a.back if z == "back" else a.front).extend(shaft)
    # The blade of clear ice sweeps out to one side and back towards the shaft.
    side = -1 if n[1] < 0 else 1
    m = mul(n, side)
    blade = outline([add(top, mul(m, 2), mul(d, 3)), add(top, mul(m, 22 * sc), mul(d, 6 * sc)),
                     add(top, mul(m, 40 * sc), mul(d, -6 * sc)), add(top, mul(m, 50 * sc), mul(d, -24 * sc), ) + (S,),
                     add(top, mul(m, 34 * sc), mul(d, -6 * sc)), add(top, mul(m, 16 * sc), mul(d, -3 * sc)),
                     add(top, mul(m, 2), mul(d, -5))])
    a.glow(blade, ICE, 0.55, halo=1.8)
    a.accents.append(("ring", blade, "#e8f8ff"))
    a.stroke(LineString(curve([add(top, mul(m, 6), mul(d, 1)), add(top, mul(m, 28 * sc), mul(d, 1 * sc)),
                               add(top, mul(m, 44 * sc), mul(d, -16 * sc))], 6)), "#ffffff", 0.6, 0.8)


def lute_of_light(a):
    f = a.f
    g, d, z = grip(f)
    n = perp(d)
    sc = f.scale
    # Held by the neck: the pegbox bent back above the hand, the round belly below it.
    nut = add(g, mul(d, -8 * sc))
    neck_end = add(g, mul(d, 26 * sc))
    c = add(neck_end, mul(d, 15 * sc))
    belly = outline([add(neck_end, mul(n, -5 * sc)), add(c, mul(n, -13 * sc), mul(d, -2 * sc)),
                     add(c, mul(n, -15 * sc), mul(d, 7 * sc)), add(c, mul(d, 17 * sc)),
                     add(c, mul(n, 15 * sc), mul(d, 7 * sc)), add(c, mul(n, 13 * sc), mul(d, -2 * sc)),
                     add(neck_end, mul(n, 5 * sc))])
    pegbox = poly([add(nut, mul(n, -2.6)), add(nut, mul(n, 2.6)), add(nut, mul(d, -11 * sc), mul(n, 7 * sc)),
                   add(nut, mul(d, -13 * sc), mul(n, 3 * sc))])
    pieces = [hull2(nut, 2.4, neck_end, 3.0), pegbox, belly]
    (a.back if z == "back" else a.front).extend(pieces)
    rose = add(c, mul(d, 2 * sc))
    a.accents.append(("ring", circ(rose, 3.8 * sc), "#8f8a7a"))
    bridge = add(c, mul(d, 11 * sc))
    for k in (-1.5, -0.5, 0.5, 1.5):
        line = LineString([add(nut, mul(n, k * 0.7)), add(bridge, mul(n, k * 1.5))])
        a.stroke(line, LIGHT, 0.5, 0.95)
    a.glow(LineString([nut, bridge]).buffer(3.4), LIGHT, 0.16)


# ---------------------------------------------------------------- shields
def shield_place(f, height):
    """Where a shield hangs: on the free forearm, or slung on the back when both hands are busy, or
    when a tall shield would rise over the head on an arm held high."""
    side = free_side(f)
    raised = side is not None and f.j[side + "w"][1] < f.j[side + "s"][1] + 4
    if side is None or (raised and height > 60):
        S_ = f.j["S"]
        c = (S_[0] - f.facing * 10 if f.facing else S_[0], max(S_[1] + 34, 4 + height / 2))
        return c, "back"
    c = lerp(f.j[side + "e"], f.j[side + "w"], 0.6)
    c = (c[0], min(max(c[1], 4 + height / 2), GROUND - height / 2 - 1))
    return c, "front"


def put_shield(a, shapes, z):
    (a.back if z == "back" else a.front).extend(shapes)


def slit_tower_shield(a):
    f = a.f
    h, wd = 118 * f.scale, 44 * f.scale
    c, z = shield_place(f, h)
    x0, y0 = c[0] - wd / 2, c[1] - h / 2
    body = outline([(x0, y0 + 6), (c[0], y0 - 2, S), (x0 + wd, y0 + 6), (x0 + wd, y0 + h, S), (x0, y0 + h, S)])
    slit = box(c[0] - 11, y0 + 16, c[0] + 11, y0 + 19.2)
    put_shield(a, [body.difference(slit)], z)
    a.lines.append(body.buffer(-3).exterior)
    for t in (0.25, 0.5, 0.75):
        for x in (x0 + 5, x0 + wd - 5):
            a.lines.append(circ((x, y0 + h * t), 1.1).exterior)


def sunburst_shield(a):
    f = a.f
    r = 19 * f.scale
    c, z = shield_place(f, 2 * r)
    put_shield(a, [circ(c, r)], z)
    a.accents.append(("ring", circ(c, r - 1.6), BRONZE))
    a.glow(circ(c, 3.2), BRONZE, 0.8)
    for k in range(16):
        long = r - 4 if k % 2 == 0 else r - 8
        p0, p1 = add(c, ang(k * 22.5, 5)), add(c, ang(k * 22.5, long))
        a.stroke(LineString([p0, p1]), BRONZE, 1.0 if k % 2 == 0 else 0.6, 0.85)


def skull_tower_shield(a):
    f = a.f
    h, wd = 84 * f.scale, 40 * f.scale
    c, z = shield_place(f, h)
    x0, y0 = c[0] - wd / 2, c[1] - h / 2
    body = outline([(x0, y0), (x0 + wd, y0), (x0 + wd, y0 + h * 0.62), (c[0], y0 + h, S), (x0, y0 + h * 0.62)])
    sk = (c[0], y0 + h * 0.36)
    s = 1.0 * f.scale
    horns = [stroke([add(sk, (side * 9 * s, -8 * s)), add(sk, (side * 22 * s, -16 * s)), add(sk, (side * 30 * s, -30 * s))],
                    5 * s, 0.4) for side in (-1, 1)]
    put_shield(a, [body] + horns, z)
    skull = outline([add(sk, (-10 * s, -2 * s)), add(sk, (-9 * s, -11 * s)), add(sk, (0, -14 * s)), add(sk, (9 * s, -11 * s)),
                     add(sk, (10 * s, -2 * s)), add(sk, (6 * s, 6 * s)), add(sk, (6 * s, 12 * s)), add(sk, (-6 * s, 12 * s)),
                     add(sk, (-6 * s, 6 * s))])
    a.accents.append(("ring", skull, BONE))
    for side in (-1, 1):
        a.accents.append(("ring", ell(add(sk, (side * 4.2 * s, -1 * s)), 2.6 * s, 3.2 * s), BONE))
    a.stroke(LineString([add(sk, (-4 * s, 9 * s)), add(sk, (4 * s, 9 * s))]), BONE, 0.7, 0.8)
    a.lines.append(body.buffer(-3).exterior)


def spiked_buckler(a):
    f = a.f
    r = 12 * f.scale
    c, z = shield_place(f, 2 * r)
    out = 1 if c[0] >= f.j["S"][0] else -1
    spike = poly([add(c, (0, -3.2)), add(c, (out * (r + 15 * f.scale), 0)), add(c, (0, 3.2))])
    put_shield(a, [circ(c, r), spike], z)
    a.lines.append(circ(c, r - 2.4).exterior)
    a.lines.append(circ(c, 3.4).exterior)


def white_kite_shield(a):
    f = a.f
    h, wd = 50 * f.scale, 32 * f.scale
    c, z = shield_place(f, h)
    top = c[1] - h * 0.42
    kite = outline([(c[0] - wd / 2, top + 4), (c[0], top - 2), (c[0] + wd / 2, top + 4), (c[0] + wd * 0.42, top + h * 0.45),
                    (c[0], top + h, S), (c[0] - wd * 0.42, top + h * 0.45)])
    put_shield(a, [kite], z)
    a.glow(kite.buffer(-1.4), WHITE, 0.94)
    stripe = kite.buffer(-1.4).intersection(box(c[0] - 3.2, top - 10, c[0] + 3.2, top + h + 4))
    a.accents.append(("glow", stripe, ("#0b0c12", 1.0)))


# ---------------------------------------------------------------- armour
def cuirass(f):
    """A breastplate: the trunk from the shoulders down to the waist, standing a little proud of it."""
    c, across, _ = waist(f, 0.86)
    chest = above(torso(f), c, across).buffer(1.2)
    return max(getattr(chest, "geoms", [chest]), key=lambda g: g.area)


def shoulders(f):
    """The shoulders the armour covers: both, or the near one on a figure seen from the side."""
    j = f.j
    if f.facing or dist(j["ls"], j["rs"]) < 14:
        return [j["ls"]]
    return [j["ls"], j["rs"]]


def pauldron(f, sh, r, spikes=0, shard=False):
    """A rounded shoulder plate, its rim lifted outwards, with spikes or obsidian shards."""
    out = -1 if sh[0] < f.j["S"][0] else 1
    if f.facing:
        out = -f.facing
    c = add(sh, (out * 2, -1))
    plate = ell(c, r, r * 0.8, out * 12)
    pieces = [plate]
    for k in range(spikes):
        base = add(c, ang(-90 + out * (20 + k * 30), r * 0.7))
        tip = add(c, ang(-90 + out * (20 + k * 30), r + (15 if shard else 9) * f.scale))
        w0 = (5.5 if shard else 4.0) * f.scale
        n = perp(v(base, tip))
        pieces.append(poly([add(base, mul(n, w0)), tip, add(base, mul(n, -w0))]))
    return unary_union(pieces), c


def gold_trim_plate(a):
    f = a.f
    chest = cuirass(f)
    a.front.append(chest)
    a.stroke(chest.buffer(-1.6).exterior, GOLD, 0.9)
    S_, P_ = f.j["S"], f.j["P"]
    a.lines.append(LineString([lerp(S_, P_, 0.12), lerp(S_, P_, 0.8)]).intersection(chest))
    for sh in shoulders(f):
        plate, c = pauldron(f, sh, 11 * f.scale)
        a.front.append(plate)
        a.stroke(plate.buffer(-1.4).exterior, GOLD, 0.8)
        a.lines.append(ell(c, 6 * f.scale, 4.6 * f.scale).exterior)


def obsidian_armour(a):
    f = a.f
    chest = cuirass(f)
    a.front.append(chest)
    for sh in shoulders(f):
        plate, _ = pauldron(f, sh, 10.5 * f.scale, spikes=3, shard=True)
        a.front.append(plate)
    # Glowing seams where the black glass meets.
    S_, P_ = f.j["S"], f.j["P"]
    across = norm(v(f.j["ls"], f.j["rs"])) if not f.facing else (1.0, 0.0)
    rnd = random.Random(11)
    seams = []
    for t in (0.22, 0.42, 0.62):
        c = lerp(S_, P_, t)
        pts = [add(c, mul(across, x), (0, rnd.uniform(-2.5, 2.5))) for x in (-22, -12, -4, 4, 12, 22)]
        seams.append(LineString(pts))
    seams.append(LineString([lerp(S_, P_, 0.1), add(lerp(S_, P_, 0.3), (2, 0)), add(lerp(S_, P_, 0.5), (-2, 0)),
                             lerp(S_, P_, 0.78)]))
    inside = chest.buffer(-1.8)
    for s_ in seams:
        line = s_.intersection(inside)
        if not line.is_empty:
            a.glow(line.buffer(1.3), EMBER, 0.25)
            a.stroke(line, EMBER, 0.8, 0.95)


def silver_scale_armour(a):
    f = a.f
    chest = cuirass(f)
    a.front.append(chest)
    plates = []
    for sh in shoulders(f):
        plate, _ = pauldron(f, sh, 10 * f.scale)
        a.front.append(plate)
        plates.append(plate)
    area = unary_union([chest] + plates).buffer(-1.6)
    minx, miny, maxx, maxy = area.bounds
    arcs = []
    step = 7.0 * f.scale
    row = 0
    y = miny + 3
    while y < maxy:
        x = minx + (step / 2 if row % 2 else 0)
        while x < maxx:
            arcs.append(LineString(curve([(x - step / 2, y), (x, y + step * 0.55), (x + step / 2, y)], 4)))
            x += step
        y += step * 0.62
        row += 1
    leaves = MultiLineString([list(l.coords) for l in arcs]).intersection(area)
    a.stroke(leaves, SILVER, 0.7, 0.95)


def beast_bone_armour(a):
    f = a.f
    S_, P_ = f.j["S"], f.j["P"]
    chest = cuirass(f)
    across = norm(v(f.j["ls"], f.j["rs"])) if not f.facing else (1.0, 0.0)
    width = max(Polygon(chest.exterior).bounds[2] - Polygon(chest.exterior).bounds[0], 18)
    ribs = []
    for k, t in enumerate((0.2, 0.32, 0.44, 0.56, 0.68)):
        c = lerp(S_, P_, t)
        half = width * (0.62 - k * 0.04)
        for side in (-1, 1):
            if f.facing and side == f.facing:
                continue
            pts = [add(c, mul(across, side * 2)), add(c, mul(across, side * half * 0.6), (0, -2)),
                   add(c, mul(across, side * half), (0, 3))]
            ribs.append(stroke(pts, 3.4 * f.scale, 1.6 * f.scale))
    spine = hull2(lerp(S_, P_, 0.12), 2.6, lerp(S_, P_, 0.74), 2.0)
    bones = unary_union(ribs + [spine])
    a.front.append(bones)
    a.accents.append(("ring", bones.buffer(-0.3), BONE))
    # A beast's skull for a shoulder plate, one horn curling back.
    sh = shoulders(f)[0]
    out = -1 if sh[0] < S_[0] else 1
    if f.facing:
        out = -f.facing
    c = add(sh, (out * 2, -2))
    s = f.scale
    skull = outline([add(c, (-9 * s * out, 4 * s)), add(c, (-8 * s * out, -6 * s)), add(c, (2 * s * out, -9 * s)),
                     add(c, (11 * s * out, -3 * s)), add(c, (16 * s * out, 4 * s), ) + (S,), add(c, (7 * s * out, 6 * s)),
                     add(c, (0, 8 * s))])
    horn = stroke([add(c, (-4 * s * out, -7 * s)), add(c, (-12 * s * out, -16 * s)), add(c, (-4 * s * out, -24 * s))], 4 * s, 0.3)
    a.front += [skull, horn]
    a.accents.append(("ring", skull.buffer(-0.4), BONE))
    a.accents.append(("ring", circ(add(c, (3 * s * out, -2 * s)), 2.2 * s), BONE))


def wolf_pelt(a):
    f = a.f
    S_ = f.j["S"]
    chest = cuirass(f)
    a.front.append(chest)
    # Chainmail: a fine weave over the chest.
    minx, miny, maxx, maxy = chest.bounds
    weave = []
    for k in range(-12, 13):
        x = (minx + maxx) / 2 + k * 3.2
        weave.append([(x - 14, miny), (x + 14, maxy)])
        weave.append([(x + 14, miny), (x - 14, maxy)])
    a.lines.append(MultiLineString(weave).intersection(chest.buffer(-2)))
    # The pelt over the shoulders, its edge ragged.
    sh = shoulders(f)
    left = min(p[0] for p in sh) - 9
    right = max(p[0] for p in sh) + 9
    top = min(p[1] for p in sh) - 6
    rnd = random.Random(4)
    edge = []
    n = 9
    for i in range(n + 1):
        x = left + (right - left) * i / n
        edge.append((x, top + 16 + rnd.uniform(-2, 3)) + ((S,) if i % 2 == 0 else ()))
        if i < n:
            edge.append((x + (right - left) / n / 2, top + 10))
    pelt = outline([(left - 2, top + 8), (left + 4, top - 2), (S_[0], top - 5), (right - 4, top - 2), (right + 2, top + 8)]
                   + edge[::-1])
    a.front.append(pelt)
    a.glow(pelt.buffer(-0.6), FUR, 1.0)
    for i in range(14):
        x = left + 2 + (right - left - 4) * i / 13
        a.stroke(LineString([(x, top + 2 + rnd.uniform(0, 3)), (x + rnd.uniform(-1.5, 1.5), top + 12 + rnd.uniform(0, 3))])
                 .intersection(pelt.buffer(-1)), FUR_LINE, 0.5, 0.9)
    # The wolf's head resting on one shoulder: snout, ears.
    s = f.scale
    side = sh[-1]
    out = 1 if side[0] >= S_[0] else -1
    if f.facing:
        out = f.facing
    hc = add(side, (out * 4 * s, -8 * s))
    wolf = outline([add(hc, (-7 * s * out, 4 * s)), add(hc, (-6 * s * out, -5 * s)), add(hc, (-4 * s * out, -13 * s), ) + (S,),
                    add(hc, (0, -6 * s)), add(hc, (3 * s * out, -12 * s), ) + (S,), add(hc, (5 * s * out, -4 * s)),
                    add(hc, (16 * s * out, 1 * s), ) + (S,), add(hc, (6 * s * out, 6 * s))])
    a.front.append(wolf)
    a.glow(wolf.buffer(-0.6), FUR, 1.0)
    a.stroke(LineString([add(hc, (1 * s * out, -1 * s)), add(hc, (4 * s * out, -1.5 * s))]), "#0b0c12", 0.9, 1.0)


# ---------------------------------------------------------------- head
def horned_helmet(a):
    f = a.f
    dome = head_outline(f, [(-1.12, 0.92), (-1.18, 0.1), (-1.0, -0.8), (0, -1.28), (1.0, -0.8), (1.18, 0.1), (1.12, 0.92),
                            (0.55, 0.62), (0.32, 0.05), (-0.32, 0.05), (-0.55, 0.62)])
    horns = []
    for side in (-1, 1):
        horns.append(tapered(curve([f.at_head(side * 0.9, -0.55), f.at_head(side * 1.9, -0.95), f.at_head(side * 2.5, -1.9),
                                    f.at_head(side * 2.3, -2.9)], 8), 7.5 * f.scale, 0.5))
    a.front += [dome] + horns
    a.lines.append(LineString([f.at_head(-0.9, -0.18), f.at_head(0.9, -0.18)]).intersection(dome.buffer(-0.8)))


def beast_skull_helmet(a):
    f = a.f
    fx = -1 if f.look else 0
    snout = (fx * 1.3, 0.75) if fx else (0, 1.15)
    skull = head_outline(f, [(-1.15, 0.35), (-1.2, -0.5), (-0.7, -1.3), (0.2, -1.42), (1.0, -1.0), (1.2, -0.2), (1.15, 0.4),
                             (snout[0] + 0.45, snout[1] - 0.05), (*snout, S), (snout[0] - 0.45, snout[1] - 0.05)])
    horns = [tapered(curve([f.at_head(side * 0.85, -1.0), f.at_head(side * 1.25, -1.7), f.at_head(side * 1.0, -2.35)], 6),
                     5 * f.scale, 0.4) for side in (-1, 1)]
    teeth = [poly([f.at_head(snout[0] + k * 0.18 - 0.07, snout[1] - 0.18), f.at_head(snout[0] + k * 0.18 + 0.07, snout[1] - 0.18),
                   f.at_head(snout[0] + k * 0.18, snout[1] + 0.12)]) for k in (-1, 0, 1)]
    a.front += [skull] + horns + teeth
    for side in ((-1, 1) if not fx else (-1,)):
        a.lines.append(ell(f.at_head(side * 0.42 + fx * 0.3, -0.25), 3.0 * f.scale, 2.3 * f.scale,
                           f.j["head_tilt"] + side * 18).exterior)


def faceless_mask(a):
    f = a.f
    rx, ry = head_r(f)
    if f.look:
        mask = ell(f.at_head(-0.55, 0.12), rx * 0.42, ry * 0.72, f.j["head_tilt"])
    else:
        mask = ell(f.at_head(0, 0.14), rx * 0.78, ry * 0.8, f.j["head_tilt"])
    a.front.append(mask)
    a.glow(mask.buffer(-0.5), WHITE, 0.96)


def iron_spike_crown(a):
    f = a.f
    band = head_outline(f, [(-1.06, -0.4), (-1.02, -0.78), (0, -0.92), (1.02, -0.78), (1.06, -0.4), (0, -0.52)])
    spikes = []
    for k, x in enumerate((-0.9, -0.6, -0.3, 0.0, 0.3, 0.6, 0.9)):
        h = 2.25 if k == 3 else 1.85 if k in (2, 4) else 1.5
        spikes.append(poly([f.at_head(x - 0.13, -0.78), f.at_head(x * 1.05, -h), f.at_head(x + 0.13, -0.78)]))
    a.front += [band] + spikes
    a.lines.append(LineString(curve([f.at_head(-1.0, -0.6), f.at_head(0, -0.72), f.at_head(1.0, -0.6)], 5)))


def silver_circlet(a):
    f = a.f
    pts = [f.at_head(-1.02, -0.32), f.at_head(-0.6, -0.55), f.at_head(0, -0.62), f.at_head(0.6, -0.55), f.at_head(1.02, -0.32)]
    line = LineString(curve(pts, 6))
    a.front.append(line.buffer(0.9))
    a.stroke(line, SILVER, 1.5, 0.95)
    gem = f.at_head(-0.62 if f.look else 0, -0.62)
    a.glow(circ(gem, 1.6), "#bfe2ff", 0.95, halo=1.6)


# ---------------------------------------------------------------- clothes
def cloak_shape(f):
    """A cloak behind the body: the pose's own cape when it has one, else one hanging from the shoulders."""
    own = f.only("cloak")
    if own.back:
        return unary_union(own.back)
    j = f.j
    sh = shoulders(f) if not f.facing else [add(j["S"], (-8, 2)), add(j["S"], (8, 2))]
    left = min(p[0] for p in sh) - 2
    right = max(p[0] for p in sh) + 2
    top = min(p[1] for p in sh)
    bottom = min(GROUND - 6, max(j["la"][1], j["ra"][1]) - 4)
    sway = -6 * away(f)
    return outline([(left + 2, top - 3), (right - 2, top - 3), (right + 4, top + 30), (right + 18 + sway, bottom, S),
                    ((left + right) / 2 + sway, bottom + 4), (left - 18 + sway, bottom, S), (left - 4, top + 30)])


def collar(f, fur=True):
    """A collar round the neck and over the shoulders."""
    j = f.j
    S_ = j["S"]
    sh = shoulders(f)
    left = min(min(p[0] for p in sh) - 2, S_[0] - 12)
    right = max(max(p[0] for p in sh) + 2, S_[0] + 12)
    top = S_[1] - 6
    pts = [(left, top + 8), (left + 6, top - 2), (S_[0], top - 4), (right - 6, top - 2), (right, top + 8)]
    if fur:
        rnd = random.Random(2)
        for i in range(8, -1, -1):
            x = left + (right - left) * i / 8
            pts.append((x, top + 12 + rnd.uniform(-1.5, 2.5), S) if i % 2 == 0 else (x, top + 8))
    else:
        pts += [(S_[0] + 6, top + 10), (S_[0] - 6, top + 10)]
    return outline(pts)


def folds(shape, count=4):
    """Long folds down a cloak, from near its top to near its hem."""
    minx, miny, maxx, maxy = shape.bounds
    out = []
    for i in range(count):
        x = minx + (maxx - minx) * (i + 1) / (count + 1)
        line = LineString(curve([(x, miny + 14), (x + (i % 2 * 2 - 1) * 2, (miny + maxy) / 2), (x, maxy)], 5))
        out.append(line.intersection(shape.buffer(-3)))
    return unary_union(out)


def crimson_cloak(a):
    f = a.f
    shape = cloak_shape(f)
    a.back.append(shape)
    a.glow(shape, CRIMSON, 1.0)
    a.stroke(folds(shape), "#2a060b", 0.9, 0.9)
    a.accent_layer = "back"
    a.front.append(collar(f))


def edge_points(shape, below, step=7.0):
    """Points along {shape}'s outline that lie below the height {below}, every {step}."""
    ring = shape.exterior if isinstance(shape, Polygon) else max(shape.geoms, key=lambda g: g.area).exterior
    out = []
    k = 0.0
    while k < ring.length:
        p = ring.interpolate(k)
        if p.y > below:
            out.append((p.x, p.y))
        k += step
    return out


def feather_cloak(a):
    f = a.f
    shape = cloak_shape(f)
    c = shape.centroid
    feathers = []
    for i, p in enumerate(edge_points(shape, c.y, 6.0)):
        d = norm(v((c.x, c.y), p))
        tip = add(p, mul(d, 9 + (i % 3) * 2))
        feathers.append(tapered([add(p, mul(d, -6)), tip], 4.2, 0.4))
    cloak = unary_union([shape] + feathers)
    a.back.append(cloak)
    for i, p in enumerate(edge_points(shape, c.y - 20, 11.0)):
        d = norm(v((c.x, c.y), p))
        a.lines.append(LineString([add(p, mul(d, -14)), add(p, mul(d, 2))]))
    a.front.append(collar(f, fur=False))


def torn_cloak(a):
    f = a.f
    shape = cloak_shape(f)
    c = shape.centroid
    rnd = random.Random(9)
    tears = []
    for p in edge_points(shape, c.y + 6, 13.0):
        d = norm(v((c.x, c.y), p))
        n = perp(d)
        depth = rnd.uniform(8, 18)
        tears.append(poly([add(p, mul(n, -2.5), mul(d, 2)), add(p, mul(d, -depth)), add(p, mul(n, 2.5), mul(d, 2))]))
    torn = shape.difference(unary_union(tears))
    wisps = []
    for p in edge_points(shape, c.y + 10, 17.0):
        d = norm(v((c.x, c.y), p))
        wisps.append(stroke([p, add(p, mul(d, 8), mul(perp(d), 3)), add(p, mul(d, 16), mul(perp(d), -2))], 2.2, 0.2))
    a.back.append(unary_union([torn] + wisps))
    a.lines.append(folds(torn))
    a.accent_layer = "back"
    a.front.append(collar(f, fur=False))


HOOD = [(-1.05, 0.55), (-1.3, -0.3), (-1.0, -1.15), (-0.2, -1.6), (0.75, -1.75, S), (1.25, -1.0), (1.55, -0.1), (1.75, 0.9),
        (2.05, 1.7), (2.3, 2.6, S), (1.6, 2.4), (0.6, 2.55), (-0.5, 2.4), (-1.6, 2.6, S), (-1.4, 1.9), (-0.9, 1.25)]


def deep_hood(a):
    f = a.f
    flip = -1 if f.look else 1
    hood = head_outline(f, [(x * flip, y, *rest) for x, y, *rest in HOOD])
    a.front.append(hood)
    a.lines.append(LineString(curve([f.at_head(-0.9 * flip, 1.05), f.at_head(-1.05 * flip, -0.2), f.at_head(-0.2 * flip, -1.1),
                                     f.at_head(0.8 * flip, -0.6), f.at_head(0.95 * flip, 0.7)], 6)))


def star_robes(a):
    f = a.f
    j = f.j
    sh = shoulders(f) if not f.facing else [add(j["S"], (-9, 3)), add(j["S"], (9, 3))]
    left = min(p[0] for p in sh) - 2
    right = max(p[0] for p in sh) + 2
    top = min(p[1] for p in sh) - 1
    hem = min(GROUND - 1, max(j["la"][1], j["ra"][1]) + 16)
    feet_l = min(j["la"][0], j["ra"][0], j["lh"][0]) - 14
    feet_r = max(j["la"][0], j["ra"][0], j["rh"][0]) + 14
    robe = outline([(left, top), ((left + right) / 2, top - 3), (right, top), (right + 3, top + 34),
                    (feet_r, hem, S), ((feet_l + feet_r) / 2, hem + 2), (feet_l, hem, S), (left - 3, top + 34)])
    a.front.append(robe)
    a.lines.append(LineString([lerp((left, top), (feet_l, hem), 0.12), ((feet_l + feet_r) / 2, hem)]).intersection(robe.buffer(-1.5)))
    rnd = random.Random(7)
    minx, miny, maxx, maxy = robe.bounds
    inner = robe.buffer(-4)
    stars = []
    while len(stars) < 11:
        p = (rnd.uniform(minx, maxx), rnd.uniform(miny + 8, maxy - 4))
        if inner.contains(Polygon(circ(p, 1)).centroid) and all(dist(p, q) > 11 for q in stars):
            stars.append(p)
    for p in stars:
        r = rnd.uniform(2.0, 3.2)
        star = poly([add(p, ang(k * 45 - 90, r if k % 2 == 0 else r * 0.32)) for k in range(8)])
        a.glow(star, SILVER, 0.92, halo=1.0)


# ---------------------------------------------------------------- gear
def lantern_pole(a):
    f = a.f
    j = f.j
    side = away(f)
    base = lerp(j["S"], j["P"], 0.92)
    top = (min(max(j["S"][0] + side * 40, 12), 188), max(j["head"][1] - 50, 10))
    a.back.append(tapered([base, top], 3.0, 2.4))
    hook = add(top, (side * 8, 2))
    a.back.append(tapered(curve([top, add(top, (side * 6, -3)), hook], 4), 2.2, 1.6))
    lamp = add(hook, (0, 13))
    cage = outline([add(lamp, (-5, -7)), add(lamp, (5, -7)), add(lamp, (6.5, 5)), add(lamp, (0, 9)), add(lamp, (-6.5, 5))])
    a.back += [cage, LineString([hook, add(lamp, (0, -7))]).buffer(0.7), poly([add(lamp, (-3, -7)), add(lamp, (0, -11)),
                                                                              add(lamp, (3, -7))])]
    a.glow(ell(add(lamp, (0, 0.5)), 3.4, 5.0), LANTERN, 0.95, halo=5.0)


def belt_band(f, at=0.84, width=3.4):
    c, across, half = waist(f, at)
    up = perp(across)
    return poly([add(c, mul(across, -half - 2), mul(up, width)), add(c, mul(across, half + 2), mul(up, width)),
                 add(c, mul(across, half + 2), mul(up, -width)), add(c, mul(across, -half - 2), mul(up, -width))]), c, across, half


def potion_belt(a):
    f = a.f
    band, c, across, half = belt_band(f)
    a.front.append(band)
    colours = ("#ff5d5d", "#6cff9e", "#6fb6ff", "#ffd16a", "#d48bff")
    count = 5 if half > 12 else 3
    for k in range(count):
        t = (k + 0.5) / count * 2 - 1
        p = add(c, mul(across, t * (half + 1)), (0, 8))
        bottle = unary_union([circ(p, 3.0), box(p[0] - 1.1, p[1] - 6.5, p[0] + 1.1, p[1] - 2)])
        a.front.append(bottle)
        a.glow(circ(add(p, (0, 0.6)), 2.0), colours[k % 5], 0.95, halo=1.6)


def chained_spellbook(a):
    f = a.f
    _, c, across, half = belt_band(f)
    side = away(f)
    hip = add(c, mul(across, side * (half - 3)))
    book_c = add(hip, (side * 6, 20))
    book = poly([add(book_c, rot(p, side * 10)) for p in ((-7, -9), (7, -9), (7, 9), (-7, 9))])
    a.front.append(book)
    a.lines.append(book.buffer(-1.6).exterior)
    links = [lerp(hip, add(book_c, (0, -9)), t) for t in (0.1, 0.3, 0.5, 0.7, 0.9)]
    for p in links:
        a.front.append(ell(p, 1.6, 2.2).difference(ell(p, 0.7, 1.2)))
    a.stroke(LineString([add(book_c, (-3, -3)), add(book_c, (0, -6)), add(book_c, (3, -3)), add(book_c, (0, 4)),
                         add(book_c, (-3, -3))]), VIOLET, 0.8, 0.95)


def scroll_satchel(a):
    f = a.f
    _, c, across, half = belt_band(f)
    side = -away(f)
    hip = add(c, mul(across, side * (half + 2)))
    sh = shoulders(f)
    shoulder = max(sh, key=lambda p: -side * p[0]) if len(sh) > 1 else sh[0]
    strap = LineString([shoulder, add(hip, (0, -6))]).buffer(1.6)
    bag_c = add(hip, (side * 4, 8))
    bag = outline([add(bag_c, (-11, -7)), add(bag_c, (11, -7)), add(bag_c, (12, 6)), add(bag_c, (0, 9)), add(bag_c, (-12, 6))])
    scrolls = []
    for k, dx in enumerate((-6, -1, 5)):
        p = add(bag_c, (dx, -9 - k % 2 * 3))
        scrolls.append(box(p[0] - 1.8, p[1] - 6, p[0] + 1.8, p[1] + 4))
        a.glow(ell(add(p, (0, -6)), 1.8, 1.0), PAPER, 0.9)
    a.front += [strap] + scrolls + [bag]
    a.lines.append(LineString([add(bag_c, (-11, -3)), add(bag_c, (0, 1)), add(bag_c, (11, -3))]))


def hip_drum(a):
    f = a.f
    _, c, across, half = belt_band(f)
    side = away(f)
    p = add(c, mul(across, side * (half + 6)), (0, 12))
    drum = unary_union([box(p[0] - 8, p[1] - 6, p[0] + 8, p[1] + 7), ell((p[0], p[1] - 6), 8, 2.8), ell((p[0], p[1] + 7), 8, 2.8)])
    strap = LineString([add(c, mul(across, -side * half), (0, -2)), (p[0], p[1] - 6)]).buffer(1.4)
    a.front += [strap, drum]
    a.lines.append(ell((p[0], p[1] - 6), 7, 2.0).exterior)
    zig = [(p[0] - 7 + k * 2.8, p[1] - 3 if k % 2 == 0 else p[1] + 5) for k in range(6)]
    a.lines.append(LineString(zig))


# ---------------------------------------------------------------- effects
def glowing_eyes(a, cls):
    f = a.f
    colour = CLASS_GLOW[cls]
    eyes = [(-0.5, 0.02)] if f.look else [(-0.36, 0.05), (0.36, 0.05)]
    for x, y in eyes:
        slit = outline([f.at_head(x - 0.2, y + 0.03), f.at_head(x, y - 0.09), f.at_head(x + 0.2, y + 0.03), f.at_head(x, y + 0.07)])
        a.glow(slit, colour, 1.0, halo=1.5)


# Marks for the runes: a stave with branches, an arrow, an eye, a broken ring.
RUNES = [
    [[(0, 3.2), (0, -3.2)], [(0, -1.6), (2.2, -3.2)], [(0, 0.4), (2.2, -1.2)]],
    [[(0, 3.2), (0, -3.2)], [(-2.2, -1), (0, -3.2), (2.2, -1)], [(-1.4, 1.6), (1.4, 1.6)]],
    [[(-2.6, 0), (0, -2), (2.6, 0), (0, 2), (-2.6, 0)], [(0, -3.4), (0, 3.4)]],
    [[(-2.2, -2.8), (0, -1), (2.2, -2.8)], [(0, -1), (0, 3.2)], [(-2, 3.2), (2, 1.4)]],
]


def glowing_runes(a, cls):
    f = a.f
    colour = CLASS_GLOW[cls]
    j = f.j
    rnd = random.Random(3)
    marks = []
    for s in "lr":
        for t in (0.3, 0.62):
            p = lerp(j[s + "e"], j[s + "w"], t)
            marks.append(p)
        marks.append(lerp(j[s + "s"], j[s + "e"], 0.55))
    marks.append(lerp(j["S"], j["P"], 0.3))
    for p in marks:
        glyph = RUNES[rnd.randrange(len(RUNES))]
        line = MultiLineString([[add(p, q) for q in stroke_] for stroke_ in glyph])
        a.glow(line.buffer(1.4), colour, 0.25)
        a.stroke(line, colour, 0.7, 1.0)


def smouldering_steps(a, cls):
    f = a.f
    j = f.j
    side = away(f)
    feet = sorted([j["la"], j["ra"]], key=lambda p: p[0])
    prints = []
    for k, foot in enumerate(feet * 2):
        x = foot[0] + side * (16 + 18 * (k // 2)) + (k % 2) * 3
        if not 8 < x < 192:
            continue
        prints.append((x, 293 - (k % 2) * 2.2))
    for k, p in enumerate(prints):
        sole = unary_union([ell(p, 3.0, 1.3), ell(add(p, (side * 4.6, 0.2)), 1.7, 1.0)])
        a.accents.append(("ember", sole, k))
        smoke = LineString(curve([add(p, (1, -1)), add(p, (-1.5, -5)), add(p, (1.5, -9)), add(p, (-0.5, -13))], 5))
        a.stroke(smoke, "#8a8f9c", 0.6, 0.45)


EFFECT_DRAWN = {"glowing-eyes": glowing_eyes, "glowing-runes": glowing_runes, "smouldering-steps": smouldering_steps}

# Every item for sale, by its art key: the slot it is worn in and how it is drawn. Two effects are
# drawn by the app itself, not here: the weapon's element and the drifting sparks.
ITEMS = {
    "dark-iron-greatsword": ("WEAPON", dark_iron_greatsword),
    "broken-sword": ("WEAPON", broken_sword),
    "orbiting-stones-staff": ("WEAPON", orbiting_stones_staff),
    "ice-scythe": ("WEAPON", ice_scythe),
    "lute-of-light": ("WEAPON", lute_of_light),
    "slit-tower-shield": ("SHIELD", slit_tower_shield),
    "sunburst-shield": ("SHIELD", sunburst_shield),
    "skull-tower-shield": ("SHIELD", skull_tower_shield),
    "spiked-buckler": ("SHIELD", spiked_buckler),
    "white-kite-shield": ("SHIELD", white_kite_shield),
    "gold-trim-plate": ("ARMOUR", gold_trim_plate),
    "obsidian-armour": ("ARMOUR", obsidian_armour),
    "silver-scale-armour": ("ARMOUR", silver_scale_armour),
    "beast-bone-armour": ("ARMOUR", beast_bone_armour),
    "wolf-pelt": ("ARMOUR", wolf_pelt),
    "horned-helmet": ("HEAD", horned_helmet),
    "beast-skull-helmet": ("HEAD", beast_skull_helmet),
    "faceless-mask": ("HEAD", faceless_mask),
    "iron-spike-crown": ("HEAD", iron_spike_crown),
    "silver-circlet": ("HEAD", silver_circlet),
    "crimson-cloak": ("CLOTHES", crimson_cloak),
    "feather-cloak": ("CLOTHES", feather_cloak),
    "torn-cloak": ("CLOTHES", torn_cloak),
    "deep-hood": ("CLOTHES", deep_hood),
    "star-robes": ("CLOTHES", star_robes),
    "lantern-pole": ("GEAR", lantern_pole),
    "potion-belt": ("GEAR", potion_belt),
    "chained-spellbook": ("GEAR", chained_spellbook),
    "scroll-satchel": ("GEAR", scroll_satchel),
    "hip-drum": ("GEAR", hip_drum),
    "element-weapon": ("EFFECT", None),
    "glowing-eyes": ("EFFECT", "drawn"),
    "glowing-runes": ("EFFECT", "drawn"),
    "smouldering-steps": ("EFFECT", "drawn"),
    "drifting-sparks": ("EFFECT", None),
}

# Bought cloaks take the place of the pose's own cape; the hood, of its own hat or hood.
REPLACES = {"WEAPON": "weapon", "HEAD": "head", "crimson-cloak": "cloak", "feather-cloak": "cloak",
            "torn-cloak": "cloak", "deep-hood": "head"}


def draw(f, art, cls):
    """The item {art} drawn on the posed figure {f} of class {cls}, or None if the app draws it."""
    slot, how = ITEMS[art]
    if how is None:
        return None
    a = Art(f)
    if how == "drawn":
        EFFECT_DRAWN[art](a, cls)
        a.accent_layer = "front"
    else:
        how(a)
    return a
