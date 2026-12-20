"""Draws the twelve class silhouettes as one filled outline each.

A figure is a posed skeleton (joints in the 200 x 300 viewBox) dressed with body parts: tapered
limbs, a torso, a head, hands and feet, plus the class's clothes. Everything is united into one
shape, closed a little so the joins read as one body, and written as a single path.

Not part of the app: the SVGs it writes are committed in
src/main/resources/static/img/silhouettes/. To change a pose, edit its function under POSES and
run, from the repository root:

    python3 -m venv /tmp/silhouettes-venv
    /tmp/silhouettes-venv/bin/pip install shapely==2.2.0 numpy==2.5.5
    /tmp/silhouettes-venv/bin/python tools/silhouettes/generate.py /tmp/figures

It writes <class>-<n>.svg for every pose (n is the pose's place in its class's list, which is
the number stored in app_user.silhouette) and torso.json, the box on each figure's torso where
the aura's cracks are drawn. Copy the SVGs into the silhouettes folder and the boxes into TORSO
in static/js/avatar.js. With these versions (shapely 2.2.0 on GEOS 3.14.1, Python 3.13) it
writes the committed files byte for byte; other versions may move a point by a tenth.
"""
import json
import math
import sys
from pathlib import Path

from shapely import affinity
from shapely.geometry import Point, Polygon, box
from shapely.ops import unary_union

GROUND = 290.0
FILL = "#0b0c12"
Q = 24


# ---------------------------------------------------------------- vector helpers
def v(a, b):
    return (b[0] - a[0], b[1] - a[1])


def add(a, *bs):
    x, y = a
    for b in bs:
        x += b[0]
        y += b[1]
    return (x, y)


def mul(a, k):
    return (a[0] * k, a[1] * k)


def lerp(a, b, t):
    return (a[0] + (b[0] - a[0]) * t, a[1] + (b[1] - a[1]) * t)


def norm(a):
    length = math.hypot(*a) or 1.0
    return (a[0] / length, a[1] / length)


def perp(a):
    """The unit vector 90 degrees clockwise on screen (y grows downwards)."""
    x, y = norm(a)
    return (-y, x)


def rot(a, deg):
    r = math.radians(deg)
    c, s = math.cos(r), math.sin(r)
    return (a[0] * c - a[1] * s, a[0] * s + a[1] * c)


def ang(deg, length=1.0):
    """A vector at {deg} degrees: 0 points right, 90 points down."""
    r = math.radians(deg)
    return (math.cos(r) * length, math.sin(r) * length)


# ---------------------------------------------------------------- shapes
def circ(c, r):
    return Point(c).buffer(r, quad_segs=Q)


def hull2(a, ra, b, rb):
    return unary_union([circ(a, ra), circ(b, rb)]).convex_hull


def chain(points, radii):
    return unary_union([hull2(points[i], radii[i], points[i + 1], radii[i + 1]) for i in range(len(points) - 1)])


def ell(c, rx, ry, deg=0.0):
    return affinity.rotate(affinity.scale(circ(c, 1), rx, ry), deg, origin=c)


def catmull(points, closed=True, n=12, alpha=0.5):
    """A centripetal Catmull-Rom curve through {points}."""
    pts = list(points)
    if closed:
        pts = [pts[-1]] + pts + [pts[0], pts[1]]
    else:
        pts = [pts[0]] + pts + [pts[-1]]
    out = []
    for i in range(1, len(pts) - 2):
        p0, p1, p2, p3 = pts[i - 1], pts[i], pts[i + 1], pts[i + 2]

        def tj(ti, pi, pj):
            return ti + max(math.hypot(pj[0] - pi[0], pj[1] - pi[1]), 1e-6) ** alpha

        t0 = 0.0
        t1 = tj(t0, p0, p1)
        t2 = tj(t1, p1, p2)
        t3 = tj(t2, p2, p3)
        for k in range(n):
            t = t1 + (t2 - t1) * k / n
            a1 = add(mul(p0, (t1 - t) / (t1 - t0)), mul(p1, (t - t0) / (t1 - t0)))
            a2 = add(mul(p1, (t2 - t) / (t2 - t1)), mul(p2, (t - t1) / (t2 - t1)))
            a3 = add(mul(p2, (t3 - t) / (t3 - t2)), mul(p3, (t - t2) / (t3 - t2)))
            b1 = add(mul(a1, (t2 - t) / (t2 - t0)), mul(a2, (t - t0) / (t2 - t0)))
            b2 = add(mul(a2, (t3 - t) / (t3 - t1)), mul(a3, (t - t1) / (t3 - t1)))
            out.append(add(mul(b1, (t2 - t) / (t2 - t1)), mul(b2, (t - t1) / (t2 - t1))))
    if not closed:
        out.append(points[-1])
    return out


def blob(points, n=12):
    return Polygon(catmull(points, True, n)).buffer(0)


def poly(points):
    return Polygon(points).buffer(0)


# ---------------------------------------------------------------- builds
BUILDS = {
    # delt, upper arm (shoulder, biceps, elbow), forearm (widest, wrist), thigh (hip, mid, knee),
    # calf (widest, ankle), torso half-widths (chest, waist, hips), neck, head (rx, ry), hand scale
    "fighter": dict(delt=10.2, arm=(8.4, 7.8, 5.8), fore=(6.6, 4.4), thigh=(13.0, 11.6, 7.8),
                    calf=(8.6, 4.8), chest=20.5, waist=14.0, hips=17.5, neck=8.2, head=(13.6, 18.2), hand=1.25,
                    shoulders=0.86),
    "sorcerer": dict(delt=7.8, arm=(6.4, 5.8, 4.5), fore=(5.0, 3.5), thigh=(11.0, 9.8, 6.6),
                     calf=(7.0, 4.0), chest=17.0, waist=12.5, hips=16.0, neck=7.0, head=(13.2, 18.0), hand=1.2,
                     shoulders=0.95),
    "bard": dict(delt=8.4, arm=(6.8, 6.3, 4.8), fore=(5.4, 3.7), thigh=(11.2, 10.0, 6.8),
                 calf=(7.3, 4.1), chest=18.0, waist=13.0, hips=16.5, neck=7.2, head=(13.2, 18.0), hand=1.2,
                 shoulders=0.94),
}


class Figure:
    def __init__(self, build, j):
        self.b = BUILDS[build]
        # Narrower shoulders for the build, and the head set on them: its centre 37 above the
        # shoulders' middle, so the chin nearly meets the collarbones, as on a real body.
        k = self.b["shoulders"]
        S = mid(j["ls"], j["rs"])
        j = dict(j, ls=lerp(S, j["ls"], k), rs=lerp(S, j["rs"], k))
        if not j.pop("head_as_given", False):
            j["head"] = (j["head"][0], S[1] - 37)
        self.j = j
        self.parts = []
        self.fine = []
        self.cut = []

    # -- body
    def head(self, c=None, tilt=0.0, turn=0.0):
        """{turn} moves the jaw and nose sideways, as a head turned a little does."""
        c = c or self.j["head"]
        rx, ry = self.b["head"]
        skull = ell(add(c, (0, -2)), rx, ry - 1.5, tilt)
        down = rot((0, 1), -tilt)
        side = rot((1, 0), -tilt)
        jaw = hull2(add(c, rot((turn * 0.3, 3), -tilt)), rx * 0.9, add(c, mul(down, ry - 2.5), (turn * 0.6, 0)), rx * 0.5)
        ears = [circ(add(c, mul(side, s_ * (rx - 0.2) + turn * 0.4), mul(down, 2)), 3.1) for s_ in (-1, 1)]
        nose = circ(add(c, mul(down, 3), (turn * 1.15, 0)), 3.2) if turn else Point(c).buffer(0.1)
        self.parts += [skull, jaw, nose, *ears]

    def neck(self):
        h, s = self.j["head"], mid(self.j["ls"], self.j["rs"])
        self.parts.append(hull2(add(h, (0, 11)), self.b["neck"], add(s, (0, -6)), self.b["neck"] * 1.15))

    def torso(self):
        j, b = self.j, self.b
        ls, rs, lh, rh = j["ls"], j["rs"], j["lh"], j["rh"]
        S, P = mid(ls, rs), mid(lh, rh)
        d = norm(v(S, P))
        us, up = norm(v(ls, rs)), norm(v(lh, rh))
        um = norm(add(us, up))
        pts = []
        for side, sh, hip in ((-1, ls, lh), (1, rs, rh)):
            s_pts = [
                add(S, mul(us, side * b["neck"] * 1.0), mul(d, -12)),         # neck side
                add(lerp(S, sh, 0.6), mul(d, -7.5)),                          # trapezius
                add(sh, mul(d, -6.5), mul(us, side * -1)),                    # top of the shoulder
                add(sh, mul(us, side * 3), mul(d, 4)),                        # shoulder outer
                add(sh, mul(us, side * -3), mul(d, 16)),                      # armpit
                add(lerp(S, P, 0.3), mul(us, side * b["chest"])),             # chest
                add(lerp(S, P, 0.62), mul(um, side * b["waist"])),            # waist
                add(lerp(S, P, 0.9), mul(up, side * b["hips"])),              # hips
                add(hip, mul(d, 14), mul(up, side * 3)),                      # top of the thigh
            ]
            if side == 1:
                s_pts.reverse()
            pts += s_pts
            if side == -1:
                pts.append(add(P, mul(d, 13)))                               # crotch
        # The points run down the left side, through the crotch and up the right side.
        self.parts.append(blob(pts, 10))

    def arm(self, side, hand="relaxed", **kw):
        j, b = self.j, self.b
        sh, el, wr = j[side + "s"], j[side + "e"], j[side + "w"]
        a0, a1, a2 = b["arm"]
        f0, f1 = b["fore"]
        self.parts.append(circ(add(sh, mul(perp(v(sh, el)), 0)), b["delt"]))
        self.parts.append(chain([sh, lerp(sh, el, 0.42), el, lerp(el, wr, 0.32), wr], [a0, a1, a2, f0, f1]))
        self.hand(wr, kw.pop("dir", v(el, wr)), hand, **kw)

    def hand(self, wr, direction, kind, thumb=1, spread=0.0, curl=0.0):
        before = len(self.parts)
        self._hand(wr, direction, kind, thumb, spread, curl)
        self.fine += self.parts[before:]
        del self.parts[before:]

    def _hand(self, wr, direction, kind, thumb=1, spread=0.0, curl=0.0):
        k = self.b["hand"]
        d = norm(direction)
        n = perp(d)
        if kind == "fist":
            c = add(wr, mul(d, 7 * k))
            self.parts.append(ell(c, 6.4 * k, 5.6 * k, math.degrees(math.atan2(d[1], d[0]))))
            self.parts.append(hull2(wr, 4 * k, c, 5 * k))
            return
        knuckle = add(wr, mul(d, 9 * k))
        self.parts.append(hull2(add(wr, mul(d, 1)), 4.2 * k, knuckle, 4.4 * k))
        # Thumb, on the {thumb} side.
        tb = add(wr, mul(d, 3 * k), mul(n, thumb * 2.5 * k))
        tt = add(tb, mul(rot(d, thumb * (38 + spread * 25)), 8.5 * k))
        self.parts.append(hull2(tb, 2.6 * k, tt, 1.8 * k))
        if spread:
            for i, a in enumerate((-1.5, -0.5, 0.5, 1.5)):
                fd = rot(d, -thumb * a * 13 * spread)
                base = add(knuckle, mul(n, -thumb * a * 1.7 * k))
                length = (9.5, 11, 10.5, 8.5)[i] * k
                self.parts.append(hull2(base, 1.7 * k, add(base, mul(fd, length)), 1.25 * k))
        else:
            fd = rot(d, -thumb * curl * 35)
            mid_ = add(knuckle, mul(fd, 5.5 * k))
            tip = add(mid_, mul(rot(fd, -thumb * curl * 40), 5 * k))
            self.parts.append(chain([knuckle, mid_, tip], [3.9 * k, 3.4 * k, 2.4 * k]))

    def leg(self, side, toe_deg=90.0, toe_len=24.0, heel_up=0.0, boot=0.0):
        j, b = self.j, self.b
        hip, kn, an = j[side + "h"], j[side + "k"], j[side + "a"]
        t0, t1, t2 = b["thigh"]
        c0, c1 = b["calf"]
        self.parts.append(chain([hip, lerp(hip, kn, 0.38), kn, lerp(kn, an, 0.3), an],
                                [t0, t1, t2, c0 + boot, c1 + boot * 0.7]))
        self.foot(an, toe_deg, toe_len, heel_up, boot)

    def foot(self, an, toe_deg, length, heel_up=0.0, boot=0.0):
        """A shoe from the ankle: {toe_deg} is the direction it points (90 = at the viewer)."""
        fd = ang(toe_deg)
        # Seen from the front, a foot pointing at the viewer is short; one pointing sideways is long.
        reach = length * (0.35 + 0.65 * abs(math.cos(math.radians(toe_deg))))
        down = 9 - heel_up * 0.5
        heel = add(an, (0, 3), mul(fd, -3))
        ball = add(an, mul((fd[0], 0), reach * 0.72), (0, down + heel_up * 0.4))
        toe = add(an, mul((fd[0], 0), reach), (0, down + 1.5 + heel_up * 0.6))
        self.parts.append(unary_union([hull2(an, 4.4 + boot * 0.6, heel, 4.6 + boot * 0.3),
                                       hull2(heel, 4.4, ball, 4.2),
                                       hull2(ball, 4.2, toe, 2.6)]))

    # -- result
    def shape(self, close=2.2):
        s = unary_union(self.parts)
        for c in self.cut:
            s = s.difference(c)
        s = s.buffer(close, quad_segs=Q).buffer(-close, quad_segs=Q)
        s = s.intersection(box(0, 0, 200, GROUND))
        return s


def mid(a, b):
    return lerp(a, b, 0.5)


# ---------------------------------------------------------------- clothes
def tassets(f, depth=40, flare=5):
    """Armour plates over the thighs, hanging from the belt."""
    j = f.j
    for side in ("l", "r"):
        hip, kn = j[side + "h"], j[side + "k"]
        d = norm(v(hip, kn))
        n = perp(d)
        sgn = -1 if side == "l" else 1
        out = mul(n, -sgn) if n[0] * sgn < 0 else mul(n, sgn)
        top = add(hip, mul(d, -8))
        bot = add(hip, mul(d, depth))
        f.parts.append(poly([add(top, mul(out, 12)), add(top, mul(out, -9)),
                             add(bot, mul(out, -8)), add(bot, mul(out, 12 + flare))]))


def pauldron(f, side, r=10.0):
    sh, el = f.j[side + "s"], f.j[side + "e"]
    d = norm(v(sh, el))
    c = add(sh, mul(d, 5))
    f.parts.append(ell(c, r * 1.05, r * 0.78, math.degrees(math.atan2(d[1], d[0]))))


def belt(f, width=1.8):
    j, b = f.j, f.b
    S, P = mid(j["ls"], j["rs"]), mid(j["lh"], j["rh"])
    c = lerp(S, P, 0.74)
    u = norm(v(j["lh"], j["rh"]))
    f.parts.append(ell(c, b["waist"] + 3 + width, 4.2, math.degrees(math.atan2(u[1], u[0]))))


def short_hair(f, knot=False, tilt=0.0):
    h = f.j["head"]
    rx, ry = f.b["head"]
    f.parts.append(ell(add(h, rot((0, -4), -tilt)), rx + 1.3, ry - 2.5, tilt))
    if knot:
        f.parts.append(circ(add(h, rot((0, -ry - 3.5), -tilt)), 5.2))
        f.parts.append(hull2(add(h, rot((0, -ry - 1), -tilt)), 3.5, add(h, rot((0, -ry - 4), -tilt)), 4.2))


def headband(f, side=1, lift=0.0, tilt=0.0):
    """A headband knotted at the back, its two tails flying out to one side."""
    h = f.j["head"]
    rx, ry = f.b["head"]
    knot = add(h, rot((side * (rx - 2), -ry * 0.35), -tilt))
    for i, (dx, dy) in enumerate(((22, 6 - lift), (17, 15 - lift * 0.6))):
        tip = add(knot, (side * dx, dy))
        midp = add(lerp(knot, tip, 0.5), (0, -3 + i * 2))
        f.parts.append(chain([knot, midp, tip], [3.2, 2.4, 1.2]))


def robe(f, hem_y=287.0, sway=0.0, flare=16.0, waves=4):
    """A robe from the chest to the ground, flaring past the feet; the legs are under it."""
    j, b = f.j, f.b
    S, P = mid(j["ls"], j["rs"]), mid(j["lh"], j["rh"])
    left_x = min(j["la"][0], j["ra"][0]) - flare + sway
    right_x = max(j["la"][0], j["ra"][0]) + flare + sway
    waist_l = add(lerp(S, P, 0.62), (-b["waist"] - 3, 0))
    waist_r = add(lerp(S, P, 0.62), (b["waist"] + 3, 0))
    hip_l = add(P, (-b["hips"] - 4, 0))
    hip_r = add(P, (b["hips"] + 4, 0))
    knee_l = (min(j["lk"][0], j["rk"][0]) - b["thigh"][2] - 8 + sway * 0.4, (P[1] + hem_y) / 2)
    knee_r = (max(j["lk"][0], j["rk"][0]) + b["thigh"][2] + 8 + sway * 0.4, (P[1] + hem_y) / 2)
    hem = []
    for i in range(waves * 2 + 1):
        t = i / (waves * 2)
        x = right_x + (left_x - right_x) * t
        hem.append((x, hem_y - (2.5 if i % 2 else 0) - (1.5 if 0 < i < waves * 2 else 0)))
    pts = [waist_l, hip_l, knee_l, (left_x - 1, hem_y - 6)] + hem[::-1][1:-1] + [(right_x + 1, hem_y - 6), knee_r, hip_r, waist_r]
    pts = [waist_l, hip_l, knee_l, (left_x, hem_y)] + [(right_x, hem_y), knee_r, hip_r, waist_r]
    shape = blob(pts, 10)
    # A scalloped hem: small bites out of the bottom edge, so the robe hangs in folds.
    bites = [ell((left_x + (right_x - left_x) * (i + 0.5) / waves, hem_y + 1.5), (right_x - left_x) / waves * 0.32, 2.8)
             for i in range(waves)]
    f.parts.append(shape)


def sleeve(f, side, length=24.0, width=9.0):
    """A wide sleeve that hangs down from the forearm."""
    el, wr = f.j[side + "e"], f.j[side + "w"]
    d = norm(v(el, wr))
    tip = add(wr, mul(d, -2))
    hang = add(lerp(el, wr, 0.75), (0, length))
    f.parts.append(unary_union([hull2(el, 6, tip, width * 0.75),
                                Polygon([add(lerp(el, wr, 0.25), (0, 2)), add(tip, mul(perp(d), 4)), add(tip, (0, length * 0.55)), hang]).buffer(3)]))


def hood_down(f):
    S = mid(f.j["ls"], f.j["rs"])
    f.parts.append(ell(add(S, (0, -5)), f.b["neck"] + 13, 7.5))


def hood_up(f, peak=(-8, -14), tilt=0.0):
    h = f.j["head"]
    rx, ry = f.b["head"]
    S = mid(f.j["ls"], f.j["rs"])
    pts = [add(h, (-rx - 5, 6)), add(h, (-rx - 5, -ry * 0.4)), add(h, (-rx * 0.6, -ry - 3)),
           add(h, peak, (0, -ry)), add(h, (rx * 0.7, -ry - 2)), add(h, (rx + 5, -ry * 0.4)), add(h, (rx + 6, 8)),
           add(S, (f.b["chest"] + 2, 2)), add(S, (f.b["chest"] - 6, 14)), add(S, (0, 16)), add(S, (-f.b["chest"] + 6, 14)),
           add(S, (-f.b["chest"] - 2, 2))]
    f.parts.append(affinity.rotate(blob(pts, 10), tilt, origin=h))


def long_hair(f, length=34.0, width=1.0):
    h = f.j["head"]
    rx, ry = f.b["head"]
    f.parts.append(ell(add(h, (0, -3)), rx + 1.6, ry - 1.5))
    f.parts.append(blob([add(h, (-rx - 1, -4)), add(h, (-rx - 3 * width, length * 0.6)), add(h, (-rx * 0.4, length)),
                         add(h, (rx * 0.4, length)), add(h, (rx + 3 * width, length * 0.6)), add(h, (rx + 1, -4))], 8))


def wavy_hair(f, tilt=0.0):
    h = f.j["head"]
    rx, ry = f.b["head"]
    f.parts.append(ell(add(h, rot((0, -3.5), -tilt)), rx + 2.2, ry - 1.2, tilt))
    for dx, dy, r in ((-rx - 1, 4, 4.2), (rx + 1, 4, 4.2), (-rx + 1, 10, 3.8), (rx - 1, 10, 3.8), (-rx + 3, -ry + 3, 4.5),
                      (rx - 3, -ry + 3, 4.5), (0, -ry - 0.5, 5)):
        f.parts.append(circ(add(h, rot((dx, dy), -tilt)), r))


def tunic(f, hem_y=None, flare=7.0, dags=5):
    """A tunic flaring from the waist, its hem cut into points."""
    j, b = f.j, f.b
    S, P = mid(j["ls"], j["rs"]), mid(j["lh"], j["rh"])
    hem_y = hem_y or P[1] + 26
    w = lerp(S, P, 0.66)
    lx = min(j["lh"][0], lerp(j["lh"], j["lk"], 0.4)[0]) - b["thigh"][0] - flare
    rx = max(j["rh"][0], lerp(j["rh"], j["rk"], 0.4)[0]) + b["thigh"][0] + flare
    top = [add(w, (-b["waist"] - 2, 0)), add(w, (b["waist"] + 2, 0))]
    hem = []
    for i in range(dags * 2 + 1):
        t = i / (dags * 2)
        hem.append((rx + (lx - rx) * t, hem_y - (0 if i % 2 == 0 else 7)))
    f.parts.append(poly([top[0], (lx, hem_y - 2)] + hem[::-1] + [(rx, hem_y - 2), top[1]]).buffer(1.2).buffer(-0.6))


def cape(f, side, length=78.0, swing=0.0, width=18.0):
    """A short cape off one shoulder, hanging behind and to that side."""
    sh = f.j[side + "s"]
    sgn = -1 if side == "l" else 1
    S = mid(f.j["ls"], f.j["rs"])
    pts = [add(S, (0, -7)), add(sh, (sgn * 5, -5)), add(sh, (sgn * 10, 12)),
           add(sh, (sgn * (8 + width * 0.35) + swing * 0.6, length * 0.6)), add(sh, (sgn * (6 + width * 0.5) + swing, length)),
           add(sh, (sgn * -6 + swing * 0.7, length * 0.86)), add(sh, (sgn * -12, length * 0.4))]
    f.parts.append(blob(pts, 10))


def cap(f, feather=True, c=None, deg=0.0):
    h = c or add(f.j["head"], (0, -f.b["head"][1] + 2))
    f.parts.append(affinity.rotate(blob([add(h, (-14, 3)), add(h, (-11, -6)), add(h, (2, -10)), add(h, (13, -5)),
                                         add(h, (15, 3)), add(h, (0, 5))], 8), deg, origin=h))
    if feather:
        base = add(h, rot((8, -6), deg))
        f.parts.append(affinity.rotate(blob([base, add(base, (6, -10)), add(base, (14, -24)), add(base, (12, -14)),
                                             add(base, (4, -4))], 8), deg, origin=base))


def shoe(f, an, heel, ball, toe, r=4.4):
    f.parts.append(unary_union([hull2(an, r, heel, r + 0.2), hull2(heel, r, ball, r - 0.2), hull2(ball, r - 0.2, toe, 2.6)]))


def fk(a, deg, length):
    return add(a, ang(deg, length))


UA, FA, TH, SH = 46, 40, 68, 61


def book(f, spine, width=19, height=14, deg=0.0):
    """An open book: two pages that curve up from the gutter, so the top edge dips in the middle."""
    w, h = width, height
    pts = [(0, 0), (-w * 0.5, -2), (-w, -1), (-w - 1, -h), (-w * 0.55, -h - 3), (-2, -h + 4), (0, -h + 6),
           (2, -h + 4), (w * 0.55, -h - 3), (w + 1, -h), (w, -1), (w * 0.5, -2)]
    shape = Polygon([add(spine, p) for p in pts]).buffer(0.6)
    f.fine.append(affinity.rotate(shape, deg, origin=spine))


def hat_in_hand(f, c):
    """A soft cap with a long feather, held by its brim."""
    f.parts.append(ell(c, 13, 3.2, -10))
    f.parts.append(blob([add(c, (-9, -1)), add(c, (-7, -8)), add(c, (2, -11)), add(c, (8, -6)), add(c, (9, 0))], 8))
    f.parts.append(blob([add(c, (4, -7)), add(c, (12, -16)), add(c, (24, -22)), add(c, (16, -14)), add(c, (8, -5))], 8))


# ---------------------------------------------------------------- the poses
def leg_chain(f, side):
    hip, kn, an = f.j[side + "h"], f.j[side + "k"], f.j[side + "a"]
    t0, t1, t2 = f.b["thigh"]; c0, c1 = f.b["calf"]
    f.parts.append(chain([hip, lerp(hip, kn, 0.38), kn, lerp(kn, an, 0.3), an], [t0, t1, t2, c0, c1]))


def fighter_1():
    """Ready stance: low and wide, the lead hand out open, the other fist drawn back at the hip."""
    j = dict(head=(97, 40), ls=(80, 79), rs=(120, 78), lh=(90, 156), rh=(112, 154))
    j["lk"] = fk(j["lh"], 116, TH); j["la"] = fk(j["lk"], 100, SH)
    j["rk"] = fk(j["rh"], 72, TH); j["ra"] = fk(j["rk"], 92, SH)
    j["le"] = fk(j["ls"], 165, UA - 4); j["lw"] = fk(j["le"], -150, FA - 12)
    j["re"] = fk(j["rs"], 62, UA - 2); j["rw"] = fk(j["re"], 168, FA - 10)
    f = Figure("fighter", j)
    f.head(tilt=-2, turn=-4); short_hair(f, tilt=-2); f.neck(); f.torso()
    pauldron(f, "l"); pauldron(f, "r"); belt(f); tassets(f)
    f.arm("l", "open", dir=ang(-112), thumb=-1)
    f.arm("r", "fist", dir=ang(170))
    f.leg("l", toe_deg=170, boot=1.4); f.leg("r", toe_deg=60, boot=1.4)
    return f


def fighter_2():
    """Arms crossed: square on both feet, chin up."""
    j = dict(head=(100, 35), ls=(76, 74), rs=(124, 74), lh=(90, 152), rh=(110, 152))
    j["lk"] = fk(j["lh"], 99, TH); j["la"] = fk(j["lk"], 93, SH)
    j["rk"] = fk(j["rh"], 81, TH); j["ra"] = fk(j["rk"], 87, SH)
    j["le"] = (60, 110); j["lw"] = (124, 102)
    j["re"] = (140, 108); j["rw"] = (76, 97)
    f = Figure("fighter", j)
    f.head(); short_hair(f); f.neck(); f.torso()
    pauldron(f, "l"); pauldron(f, "r"); belt(f); tassets(f)
    f.arm("l", "relaxed", dir=ang(-20), curl=0.7, thumb=-1); f.arm("r", "relaxed", dir=ang(200), curl=0.7, thumb=1)
    f.leg("l", toe_deg=125, boot=1.4); f.leg("r", toe_deg=55, boot=1.4)
    return f


def fighter_3():
    """Hand on the hip: weight on one leg, the other knee easy."""
    j = dict(head=(102, 36), ls=(77, 77), rs=(123, 72), lh=(87, 151), rh=(110, 156))
    j["lk"] = fk(j["lh"], 89, TH); j["la"] = fk(j["lk"], 93, SH)
    j["rk"] = fk(j["rh"], 75, TH); j["ra"] = fk(j["rk"], 93, SH)
    j["le"] = fk(j["ls"], 134, UA); j["lw"] = (80, 137)
    j["re"] = fk(j["rs"], 84, UA); j["rw"] = fk(j["re"], 80, FA)
    f = Figure("fighter", j)
    f.head(tilt=4, turn=2); short_hair(f, tilt=4); f.neck(); f.torso()
    pauldron(f, "l"); pauldron(f, "r"); belt(f); tassets(f)
    f.arm("l", "relaxed", dir=ang(70), curl=0.2, thumb=-1)
    f.arm("r", "relaxed", dir=ang(84), curl=0.35, thumb=-1)
    f.leg("l", toe_deg=128, boot=1.4); f.leg("r", toe_deg=50, heel_up=3, boot=1.4)
    return f


def fighter_4():
    """Mid-stride, seen from the side, walking to the left."""
    j = dict(head=(94, 36), ls=(91, 76), rs=(109, 76), lh=(95, 152), rh=(104, 152))
    j["lk"] = fk(j["lh"], 110, TH); j["la"] = fk(j["lk"], 97, SH)
    j["rk"] = (125, 216); j["ra"] = (149, 265)
    f = Figure("fighter", j)
    f.b = dict(f.b, chest=15, waist=12.5, hips=14)
    f.head(turn=-6); short_hair(f); f.neck(); f.torso()
    belt(f); tassets(f, depth=36, flare=3)
    body = dict(f.j)
    f.j = dict(j, ls=(99, 79), rs=(101, 79))
    f.j["re"] = fk(f.j["rs"], 74, UA); f.j["rw"] = fk(f.j["re"], 66, FA)
    f.j["le"] = fk(f.j["ls"], 102, UA); f.j["lw"] = fk(f.j["le"], 122, FA)
    f.arm("r", "relaxed", dir=ang(68), curl=0.3, thumb=1)
    f.arm("l", "relaxed", dir=ang(124), curl=0.3, thumb=-1)
    pauldron(f, "l", r=11)
    f.j = body
    f.leg("l", toe_deg=180, toe_len=28, boot=1.4)
    leg_chain(f, "r")
    shoe(f, j["ra"], add(j["ra"], (5, 3)), (138, 285), (127, 289), r=5)
    return f


def sorcerer_1():
    """Casting: one hand up with the fingers spread, the other low, the sleeves falling back."""
    j = dict(head=(97, 36), ls=(81, 75), rs=(117, 73), lh=(90, 152), rh=(110, 152))
    j["lk"] = fk(j["lh"], 104, TH); j["la"] = fk(j["lk"], 98, SH)
    j["rk"] = fk(j["rh"], 78, TH); j["ra"] = fk(j["rk"], 84, SH)
    j["le"] = (58, 108); j["lw"] = (36, 134)
    j["re"] = (150, 96); j["rw"] = (158, 58)
    f = Figure("sorcerer", j)
    f.head(tilt=-4, turn=3); short_hair(f); hood_down(f); f.neck(); f.torso()
    robe(f, flare=9)
    sleeve(f, "l", length=22, width=10); sleeve(f, "r", length=30, width=11)
    f.arm("l", "open", dir=ang(132), spread=1.3, thumb=1)
    f.arm("r", "open", dir=ang(-84), spread=1.5, thumb=-1)
    f.foot(j["la"], 150, 22); f.foot(j["ra"], 35, 22)
    return f


def sorcerer_2():
    """Hands in the sleeves: still, the forearms joined in front, the sleeves hanging."""
    j = dict(head=(100, 36), ls=(80, 75), rs=(120, 75), lh=(91, 152), rh=(109, 152))
    j["lk"] = fk(j["lh"], 95, TH); j["la"] = fk(j["lk"], 91, SH)
    j["rk"] = fk(j["rh"], 85, TH); j["ra"] = fk(j["rk"], 89, SH)
    j["le"] = (67, 116); j["lw"] = (98, 124)
    j["re"] = (133, 116); j["rw"] = (102, 124)
    f = Figure("sorcerer", j)
    f.head(); short_hair(f); hood_down(f); f.neck(); f.torso()
    robe(f, flare=10)
    for side in ("l", "r"):
        sh, el, wr = j[side + "s"], j[side + "e"], j[side + "w"]
        f.parts.append(circ(sh, f.b["delt"]))
        f.parts.append(chain([sh, lerp(sh, el, 0.42), el], list(f.b["arm"])))
        f.parts.append(hull2(el, 7, wr, 9))
        sgn = -1 if side == "l" else 1
        # The open end of the sleeve hangs below the elbow.
        f.parts.append(blob([add(el, (sgn * 2, -4)), add(el, (sgn * 7, 10)), add(el, (sgn * 5, 34)),
                             add(el, (sgn * -6, 30)), add(el, (sgn * -12, 12))], 8))
    f.foot(j["la"], 115, 20); f.foot(j["ra"], 65, 20)
    return f


def sorcerer_3():
    """Reading: an open book held up, the head bent over it."""
    j = dict(head=(104, 38), ls=(80, 76), rs=(120, 74), lh=(90, 152), rh=(110, 153))
    j["lk"] = fk(j["lh"], 92, TH); j["la"] = fk(j["lk"], 93, SH)
    j["rk"] = fk(j["rh"], 80, TH); j["ra"] = fk(j["rk"], 90, SH)
    j["le"] = (74, 118); j["lw"] = (124, 104)
    j["re"] = (138, 116); j["rw"] = (148, 100)
    f = Figure("sorcerer", j)
    f.head(tilt=14, turn=4); short_hair(f); hood_down(f); f.neck(); f.torso()
    robe(f, flare=11)
    sleeve(f, "l", length=16); sleeve(f, "r", length=20, width=10)
    f.arm("l", "relaxed", dir=ang(-40), curl=0.1, thumb=-1)
    f.arm("r", "open", dir=ang(-70), thumb=1)
    book(f, (150, 102), width=17, height=19, deg=-14)
    f.foot(j["la"], 130, 22); f.foot(j["ra"], 50, 22)
    return f


def sorcerer_4():
    """Hooded: the hood up, one hand holding the robe closed, the other arm hanging in its sleeve."""
    j = dict(head=(99, 37), ls=(80, 76), rs=(120, 74), lh=(91, 152), rh=(109, 152))
    j["lk"] = fk(j["lh"], 93, TH); j["la"] = fk(j["lk"], 92, SH)
    j["rk"] = fk(j["rh"], 82, TH); j["ra"] = fk(j["rk"], 90, SH)
    j["le"] = fk(j["ls"], 98, UA); j["lw"] = fk(j["le"], 92, FA)
    j["re"] = (132, 114); j["rw"] = (108, 96)
    f = Figure("sorcerer", j)
    f.head(turn=-2); hood_up(f, peak=(-4, -12)); f.neck(); f.torso()
    robe(f, flare=12, sway=-2)
    sleeve(f, "l", length=34, width=12); f.arm("l", "relaxed", dir=ang(92), curl=0.3, thumb=1)
    sleeve(f, "r", length=18, width=10); f.arm("r", "fist", dir=ang(-120))
    f.foot(j["la"], 125, 20); f.foot(j["ra"], 60, 20)
    return f


def bard_1():
    """Arms open: to an audience, one foot forward."""
    j = dict(head=(100, 36), ls=(78, 76), rs=(122, 75), lh=(89, 152), rh=(111, 153))
    j["lk"] = fk(j["lh"], 96, TH); j["la"] = fk(j["lk"], 93, SH)
    j["rk"] = fk(j["rh"], 72, TH); j["ra"] = fk(j["rk"], 96, SH)
    j["le"] = fk(j["ls"], 130, UA - 2); j["lw"] = fk(j["le"], 152, FA - 4)
    j["re"] = fk(j["rs"], 50, UA - 2); j["rw"] = fk(j["re"], 28, FA - 4)
    f = Figure("bard", j)
    f.head(tilt=-3); wavy_hair(f, tilt=-3); f.neck(); f.torso()
    tunic(f); belt(f, 0.5); cape(f, "l", length=80, swing=-4)
    f.arm("l", "open", dir=ang(166), thumb=-1)
    f.arm("r", "open", dir=ang(14), thumb=1)
    f.leg("l", toe_deg=118); f.leg("r", toe_deg=40, heel_up=2)
    return f


def bard_2():
    """A bow, seen from the side: bent at the hips, the hat swept off low, the other arm flung back."""
    P = (106, 152)
    S = add(P, ang(-90 - 42, 78))
    j = dict(head_as_given=True, head=add(S, ang(-90 - 54, 30)), ls=add(S, (-7, 0)), rs=add(S, (7, 0)), lh=(101, 152), rh=(110, 152))
    j["lk"] = fk(j["lh"], 96, TH); j["la"] = fk(j["lk"], 92, SH)
    j["rk"] = (134, 206); j["ra"] = (152, 260)
    f = Figure("bard", j)
    f.b = dict(f.b, chest=13, waist=11, hips=14)
    f.head(tilt=40, turn=-5); wavy_hair(f, tilt=40); f.neck(); f.torso()
    tunic(f, flare=5); belt(f, 0.5)
    body = dict(f.j)
    shoulder = add(S, (2, 3))
    f.j = dict(j, ls=shoulder, rs=shoulder)
    f.j["re"] = fk(shoulder, -8, UA); f.j["rw"] = fk(f.j["re"], -24, FA)
    f.j["le"] = fk(shoulder, 102, UA); f.j["lw"] = fk(f.j["le"], 118, FA)
    f.arm("r", "open", dir=ang(-28), thumb=-1)
    f.arm("l", "relaxed", dir=ang(124), curl=0.5, thumb=1)
    hat_in_hand(f, add(f.j["lw"], (-4, 16)))
    f.j = body
    cape(f, "r", length=64, swing=10)
    f.leg("l", toe_deg=180, toe_len=26)
    leg_chain(f, "r")
    shoe(f, j["ra"], add(j["ra"], (4, 2)), (142, 284), (133, 289))
    return f


def bard_3():
    """Leaning on a wall nobody else can see: the ankles crossed, thumbs in the belt."""
    j = dict(head=(121, 36), ls=(99, 75), rs=(143, 80), lh=(98, 152), rh=(120, 155))
    j["rk"] = (112, 218); j["ra"] = (96, 279)
    j["lk"] = (101, 216); j["la"] = (118, 273)
    j["le"] = (76, 112); j["lw"] = (100, 134)
    j["re"] = (159, 118); j["rw"] = (134, 138)
    f = Figure("bard", j)
    f.head(tilt=12, turn=-2); wavy_hair(f, tilt=12); f.neck(); f.torso()
    tunic(f); belt(f, 0.5); cape(f, "l", length=76, swing=-4)
    f.arm("l", "relaxed", dir=ang(40), curl=0.5, thumb=-1)
    f.arm("r", "relaxed", dir=ang(150), curl=0.5, thumb=1)
    f.leg("r", toe_deg=140)
    leg_chain(f, "l")
    shoe(f, j["la"], add(j["la"], (-3, 2)), (126, 284), (134, 288.5))
    return f


def bard_4():
    """A dance step: on one foot, the other knee high, one arm up."""
    j = dict(head=(94, 36), ls=(73, 75), rs=(117, 76), lh=(88, 152), rh=(109, 152))
    j["lk"] = fk(j["lh"], 92, TH); j["la"] = fk(j["lk"], 95, SH)
    j["rk"] = fk(j["rh"], 20, TH - 6); j["ra"] = fk(j["rk"], 104, SH - 6)
    j["le"] = fk(j["ls"], 196, UA - 4); j["lw"] = fk(j["le"], -96, FA - 2)
    j["re"] = fk(j["rs"], 50, UA - 4); j["rw"] = fk(j["re"], 30, FA - 8)
    f = Figure("bard", j)
    f.head(tilt=-6, turn=-2); wavy_hair(f, tilt=-6); f.neck(); f.torso()
    tunic(f); belt(f, 0.5); cape(f, "l", length=70, swing=-18)
    f.arm("l", "open", dir=ang(-92), thumb=1)
    f.arm("r", "open", dir=ang(26), thumb=1)
    f.leg("l", toe_deg=125)
    leg_chain(f, "r")
    shoe(f, j["ra"], add(j["ra"], (4, 1)), add(j["ra"], (-3, 12)), add(j["ra"], (-7, 20)))
    return f


POSES = {
    "fighter": [("Ready stance", fighter_1), ("Arms crossed", fighter_2), ("Hand on the hip", fighter_3), ("Mid-stride", fighter_4)],
    "sorcerer": [("Casting", sorcerer_1), ("Hands in the sleeves", sorcerer_2), ("Reading", sorcerer_3), ("Hooded", sorcerer_4)],
    "bard": [("Arms open", bard_1), ("A bow", bard_2), ("Leaning", bard_3), ("A dance step", bard_4)],
}


def to_path(shape):
    polys = list(shape.geoms) if shape.geom_type == "MultiPolygon" else [shape]
    out = []
    for p in polys:
        for ring in [p.exterior, *p.interiors]:
            ring = ring.simplify(0.18)
            coords = list(ring.coords)[:-1]
            out.append("M" + " ".join(f"{x:.1f} {y:.1f}" for x, y in coords) + "Z")
    return "".join(out)


def build(out_dir):
    out_dir = Path(out_dir)
    torso = {}
    for cls, poses in POSES.items():
        for n, (title, make) in enumerate(poses, start=1):
            f = make()
            s = unary_union(f.parts)
            for c in f.cut:
                s = s.difference(c)
            s = s.buffer(2.2, quad_segs=Q).buffer(-2.2, quad_segs=Q)
            s = unary_union([s, *f.fine]).buffer(0.5, quad_segs=Q).buffer(-0.5, quad_segs=Q)
            # Stand it on the ground: the lowest point a little under the line, then cut flat.
            dy = GROUND + 1.2 - s.bounds[3]
            s = affinity.translate(s, 0, dy).intersection(box(0, 0, 200, GROUND))
            j = {k: (p[0], p[1] + dy) for k, p in f.j.items() if isinstance(p, tuple)}
            S, P = mid(j["ls"], j["rs"]), mid(j["lh"], j["rh"])
            w = f.b["chest"] * 0.78
            top = lerp(S, P, 0.12)[1]
            bottom = lerp(S, P, 0.82)[1]
            torso[f"{cls}-{n}"] = dict(x=round(S[0] - w), y=round(top), w=round(2 * w), h=round(bottom - top))
            svg = (f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 200 300" width="200" height="300">\n'
                   f'  <title>{title}</title>\n  <path fill="{FILL}" fill-rule="evenodd" d="{to_path(s)}"/>\n</svg>\n')
            (out_dir / f"{cls}-{n}.svg").write_text(svg)
            print(f"{cls}-{n}", title, "bounds", tuple(round(b) for b in s.bounds), "parts", s.geom_type, file=sys.stderr)
    (out_dir / "torso.json").write_text(json.dumps(torso, indent=1))


if __name__ == "__main__":
    build(sys.argv[1])
