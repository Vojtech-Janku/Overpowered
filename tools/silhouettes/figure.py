"""A figure: a posed skeleton with heroic proportions, dressed with armour, cloth and a weapon.

Parts go into four lists. {back} is behind the body (a cape). {body} is the body. {front} are
pieces worn over it (a pauldron, a belt, a hood): their edges, where they lie over the rest,
become thin dark-grey lines, so the figure reads as more than a flat blot. {weapon} is the
pose's default weapon, kept apart so a bought weapon can take its place.
"""
from contextlib import contextmanager
from copy import copy

from shapely.geometry import box
from shapely.ops import unary_union

from geo import (add, ang, angle_of, blob, circ, curve, dist, ell, hull2, ik, lerp, limb, mul, norm,
                 perp, poly, rot, tapered, v)

GROUND = 290.0

# The lists a figure's pieces are kept in.
PIECES = ("back", "body", "front", "weapon", "lines", "weapon_lines", "accents")

BUILD = {
    "m": dict(spine=74, neck=24.5, upper=47, fore=43, thigh=66, shin=60, sh=23.0, hip=10.5,
              head=(11.0, 14.6), chest=21.0, waist=14.5, hips=15.5, delt=8.6, arm=(7.4, 6.6, 5.2),
              forearm=(6.3, 4.3), thighw=(11.5, 10.0, 7.0), calf=(7.6, 4.4), neckw=6.6, hand=1.0),
    "f": dict(spine=70, neck=23.5, upper=44, fore=40, thigh=63, shin=58, sh=18.5, hip=11.5,
              head=(10.0, 14.0), chest=16.5, waist=11.5, hips=17.0, delt=6.8, arm=(5.9, 5.2, 4.3),
              forearm=(5.0, 3.4), thighw=(11.5, 9.6, 6.4), calf=(6.6, 4.0), neckw=5.2, hand=0.88),
}


class Figure:
    def __init__(self, sex, P, lean=0.0, twist=1.0, sh_tilt=0.0, hip_tilt=0.0, head=(0.0, 0.0),
                 head_tilt=0.0, hands=((70, 160), (130, 160)), elbows=(1, -1), elbow_at=(None, None),
                 feet=((88, 283), (112, 283)), knees=(1, -1), knee_at=(None, None), knee_out=3.5, build=None):
        b = self.b = dict(BUILD[sex], **(build or {}))
        self.sex = sex
        up = ang(-90 + lean)
        side = rot(up, 90)
        S = add(P, mul(up, b["spine"]))
        sl, hl = rot(side, sh_tilt), rot(side, hip_tilt)
        j = dict(P=P, S=S, up=up)
        j["ls"], j["rs"] = add(S, mul(sl, -b["sh"] * twist)), add(S, mul(sl, b["sh"] * twist))
        j["lh"], j["rh"] = add(P, mul(hl, -b["hip"] * twist)), add(P, mul(hl, b["hip"] * twist))
        j["head"] = add(S, mul(up, b["neck"]), head)
        j["head_tilt"] = head_tilt
        for i, s in enumerate("lr"):
            if elbow_at[i]:
                j[s + "e"], j[s + "w"] = elbow_at[i], hands[i]
            else:
                j[s + "e"], j[s + "w"] = ik(j[s + "s"], hands[i], b["upper"], b["fore"], elbows[i])
            if knee_at[i]:
                j[s + "k"], j[s + "a"] = knee_at[i], feet[i]
            else:
                # Seen from the front a bent knee points at the viewer: keep it near the line from
                # the hip to the ankle, only {knee_out} to the side.
                knee, ankle = ik(j[s + "h"], feet[i], b["thigh"], b["shin"], knees[i])
                on = lerp(j[s + "h"], feet[i], b["thigh"] / (b["thigh"] + b["shin"]))
                off = v(on, knee)
                k = min(1.0, knee_out / max(dist(on, knee), 0.01))
                j[s + "k"], j[s + "a"] = add(on, mul(off, k)), feet[i]
        self.j = j
        self.back, self.body, self.front, self.weapon = [], [], [], []
        self.lines = []          # extra detail lines (LineStrings), drawn as they are
        self.weapon_lines = []
        self.accents = []        # SVG elements in colour, drawn on top
        self.grip = None         # where the hand holds the default weapon, and which way it points
        self.shield = None
        self.hand_shapes = {}    # each hand, so a hand can be drawn again over the weapon it grips
        self.parts = {}          # the pose's own "head" gear, "cloak" and "weapon": name -> ids of their pieces
        self.facing = 0          # -1 when the figure is seen from the side, facing left
        self.scale = 1.0         # below 1 when the finished figure was shrunk to fit

    @contextmanager
    def part(self, name):
        """Marks what is drawn inside the block as the pose's own {name}, so that a bought item of
        that slot can be drawn in its place."""
        before = {id(x) for x in self.pieces()}
        yield
        self.parts.setdefault(name, set()).update(id(x) for x in self.pieces() if id(x) not in before)

    def pieces(self):
        return [x for name in PIECES for x in getattr(self, name)]

    def keep(self, test):
        """A copy of the figure with only the pieces whose id {test} accepts."""
        g = copy(self)
        for name in PIECES:
            setattr(g, name, [x for x in getattr(self, name) if test(id(x))])
        return g

    def only(self, part):
        return self.keep(lambda i: i in self.parts.get(part, ()))

    def full(self):
        """The figure as it is drawn when nothing is bought: without its spare parts."""
        return self.keep(lambda i: i not in self.parts.get("spare", ()))

    def bare(self):
        """The figure without its own head gear, cloak, weapon and spare parts."""
        own = set().union(*self.parts.values()) if self.parts else set()
        g = self.keep(lambda i: i not in own)
        g.weapon, g.weapon_lines = [], []
        return g

    # ------------------------------------------------------------ frames
    def u(self):
        """Up along the spine."""
        return norm(v(self.j["P"], self.j["S"]))

    def us(self):
        return norm(v(self.j["ls"], self.j["rs"]))

    def uh(self):
        return norm(v(self.j["lh"], self.j["rh"]))

    def at_head(self, x, y):
        """A point given in the head's own frame (x right, y down, in head radii)."""
        rx, ry = self.b["head"]
        return add(self.j["head"], rot((x * rx, y * ry), self.j["head_tilt"]))

    # ------------------------------------------------------------ the body
    def head(self, jaw=None):
        rx, ry = self.b["head"]
        jaw = jaw if jaw is not None else (0.62 if self.sex == "m" else 0.46)
        pts = [(0, -1), (0.72, -0.86), (1, -0.35), (0.98, 0.12), (0.86, 0.5), (jaw, 0.86), (0, 1.0),
               (-jaw, 0.86), (-0.86, 0.5), (-0.98, 0.12), (-1, -0.35), (-0.72, -0.86)]
        self.body.append(blob([self.at_head(x, y) for x, y in pts], 8))
        for s in (-1, 1):
            self.body.append(circ(self.at_head(s * 0.98, 0.08), 2.0))
        top = self.at_head(0, 0.55)
        self.body.append(hull2(top, self.b["neckw"], add(self.j["S"], mul(self.u(), 3)), self.b["neckw"] * 1.25))

    def head_profile(self, facing=-1, nose=1.0, jaw=0.0):
        """A head seen from the side, its face towards {facing} (-1 left, 1 right)."""
        back = [(0.15, -1.0), (-0.55, -0.88), (-0.95, -0.35), (-0.9, 0.3), (-0.5, 0.7)]
        face = [(0.2 + jaw * 0.2, 0.84), (0.6, 0.98), (0.86, 0.66), (0.84, 0.48), (0.9, 0.38),
                (0.86 + 0.26 * nose, 0.24), (0.9, 0.0), (0.97, -0.24), (0.8, -0.66)]
        pts = curve([self.at_head(facing * x, y) for x, y in back], 5) + \
            [self.at_head(facing * x, y) for x, y in face]
        self.body.append(poly(pts))
        top = self.at_head(facing * -0.15, 0.55)
        self.body.append(hull2(top, self.b["neckw"] * 1.05, add(self.j["S"], mul(self.u(), 3)), self.b["neckw"] * 1.25))

    def torso(self, chest=None, waist=None, hips=None):
        j, b = self.j, self.b
        S, P, u, us, uh = j["S"], j["P"], self.u(), self.us(), self.uh()
        chest, waist, hips = chest or b["chest"], waist or b["waist"], hips or b["hips"]
        pts = []
        for side, sh, hip in ((-1, j["ls"], j["lh"]), (1, j["rs"], j["rh"])):
            s_pts = [
                add(S, mul(us, side * b["neckw"] * 1.05), mul(u, 6)),
                add(lerp(S, sh, 0.62), mul(u, 4.5)),
                add(sh, mul(u, 3.5), mul(us, side * -1.5)),
                add(sh, mul(us, side * 4.5), mul(u, -4)),
                add(sh, mul(us, side * -2), mul(u, -15)),
                add(lerp(S, P, 0.3), mul(us, side * chest)),
                add(lerp(S, P, 0.62), mul(us, side * waist)),
                add(lerp(S, P, 0.92), mul(uh, side * hips)),
                add(hip, mul(u, -13), mul(uh, side * 2.5)),
            ]
            if side == 1:
                s_pts.reverse()
            pts += s_pts
            if side == -1:
                pts.append(add(P, mul(u, -13)))
        self.body.append(blob(pts, 8))

    def arm(self, s, hand="fist", toward=None, **kw):
        j, b = self.j, self.b
        sh, el, wr = j[s + "s"], j[s + "e"], j[s + "w"]
        a0, a1, a2 = b["arm"]
        f0, f1 = b["forearm"]
        d = norm(v(sh, el))
        self.body.append(ell(add(sh, mul(d, 3)), b["delt"] * 1.15, b["delt"] * 0.95, angle_of(d)))
        self.body.append(limb([sh, lerp(sh, el, 0.4), el, lerp(el, wr, 0.3), wr],
                              [a0 * 2, a1 * 2, a2 * 1.85, f0 * 2, f1 * 1.8]))
        d = norm(v(wr, toward)) if toward else norm(v(el, wr))
        before = len(self.body)
        self.hand(wr, d, hand, **kw)
        self.hand_shapes[s] = unary_union(self.body[before:]) if len(self.body) > before else None

    def hand(self, wr, d, kind, thumb=1, spread=1.0, curl=0.0):
        k = self.b["hand"]
        n = perp(d)
        if kind == "none":
            return
        if kind == "fist":
            c = add(wr, mul(d, 5.5 * k))
            self.body.append(ell(c, 6.0 * k, 5.0 * k, angle_of(d)))
            self.body.append(hull2(wr, 3.8 * k, c, 4.6 * k))
            return
        knuckle = add(wr, mul(d, 8 * k))
        self.body.append(hull2(add(wr, mul(d, 1)), 4.0 * k, knuckle, 4.3 * k))
        tb = add(wr, mul(d, 2.5 * k), mul(n, thumb * 2.6 * k))
        tt = add(tb, mul(rot(d, thumb * (35 + spread * 20)), 8 * k))
        self.body.append(tapered([tb, tt], 4.6 * k, 2.2 * k))
        claw = kind == "claw"
        for i, a in enumerate((-1.5, -0.5, 0.5, 1.5)):
            fd = rot(d, -thumb * a * 11 * spread)
            base = add(knuckle, mul(n, -thumb * a * 1.8 * k))
            length = (9.5, 11.5, 11, 9)[i] * k * (1.25 if claw else 1)
            m1 = add(base, mul(fd, length * 0.5))
            tip = add(m1, mul(rot(fd, thumb * curl * 30), length * 0.55))
            self.body.append(tapered([base, m1, tip], 3.2 * k, 0.4 if claw else 2.0 * k))

    def leg(self, s, boot=0.0, toe=(1, 0.25), knee_r=0.0):
        j, b = self.j, self.b
        hip, kn, an = j[s + "h"], j[s + "k"], j[s + "a"]
        t0, t1, t2 = b["thighw"]
        c0, c1 = b["calf"]
        self.body.append(limb([hip, lerp(hip, kn, 0.4), kn, lerp(kn, an, 0.32), an],
                              [t0 * 2, t1 * 2, (t2 + knee_r) * 1.9, (c0 + boot) * 2, (c1 + boot * 0.8) * 1.9]))
        self.foot(an, toe, boot)

    def foot(self, an, toe, boot=0.0):
        """A boot from the ankle; {toe} = (side, length): side -1 points left, 1 right, 0 at the viewer."""
        side, length = toe
        ground = GROUND - 1.5
        heel = (an[0] - side * 3.5, ground - 4.0)
        tip_x = an[0] + side * (6 + 16 * length)
        self.body.append(unary_union([
            hull2(an, 4.6 + boot * 0.7, heel, 4.0),
            poly([add(an, (-5.5 - boot * 0.5, 0)), add(an, (5.5 + boot * 0.5, 0)),
                  (max(tip_x, an[0]) + (3 if side == 0 else 0) + 2, ground),
                  (min(tip_x, an[0]) - (3 if side == 0 else 0) - 2, ground)]),
        ]))

    # ------------------------------------------------------------ result
    def silhouette(self, with_weapon=True, close=1.4):
        parts = self.back + self.body + self.front + (self.weapon if with_weapon else [])
        s = unary_union(parts)
        s = s.buffer(close, quad_segs=8).buffer(-close, quad_segs=8)
        return s.intersection(box(-50, -50, 250, GROUND))

    def layers(self, with_weapon=True):
        """The figure's pieces in the order they are painted, the lowest first."""
        out = [unary_union(self.back)] if self.back else []
        z = (self.grip or {}).get("z")
        if with_weapon and self.weapon and z == "back":
            out.append(unary_union(self.weapon))
        out.append(unary_union(self.body))
        out += self.front
        if with_weapon and self.weapon and z == "front":
            out.append(unary_union(self.weapon))
            for s in (self.grip or {}).get("hand", ""):
                if self.hand_shapes.get(s) is not None:
                    out.append(self.hand_shapes[s])
        return out

    def detail(self, with_weapon=True):
        """The thin inner lines: every piece's edge where it lies over a piece painted before it."""
        layers = self.layers(with_weapon)
        inside = unary_union(layers).buffer(-1.0)
        out = []
        for i in range(1, len(layers)):
            below = unary_union(layers[:i]).buffer(-0.9)
            edge = layers[i].boundary.intersection(below)
            if i + 1 < len(layers):
                edge = edge.difference(unary_union(layers[i + 1:]).buffer(0.4))
            out.append(edge.intersection(inside))
        for line in self.lines:
            out.append(line.intersection(inside))
        if with_weapon:
            hands = [self.hand_shapes[s] for s in (self.grip or {}).get("hand", "") if self.hand_shapes.get(s) is not None]
            cover = unary_union(hands).buffer(0.4) if hands else None
            for line in self.weapon_lines:
                line = line.intersection(inside)
                out.append(line.difference(cover) if cover is not None else line)
        return unary_union([o for o in out if not o.is_empty])
