"""Body parts drawn from a pose's joints with flowing contours: muscles swell and narrow at the
joints, instead of the stiff tubes of a mannequin."""
import random

from shapely.geometry import Polygon
from shapely.ops import unary_union

from figure import Figure
from geo import add, circ, curve, dist, hull2, lerp, mid, mul, norm, outline, perp, v


def pose(sex, build=None, head_tilt=0.0, **joints):
    """A Figure whose joints are placed by hand: S (neck base), P (pelvis), ls/rs, lh/rh,
    le/re, lw/rw, lk/rk, la/ra and head (the head's centre)."""
    f = Figure(sex, P=joints["P"], build=build)
    f.j.update(joints)
    f.j["head_tilt"] = head_tilt
    return f


def contour(points, halves, n=6):
    """A limb along {points}: at each, {halves} = (left, right) half-widths, left of the way it runs."""
    left, right = [], []
    for i, p in enumerate(points):
        a, b = points[max(i - 1, 0)], points[min(i + 1, len(points) - 1)]
        nrm = perp(v(a, b))
        hl, hr = halves[i]
        left.append(add(p, mul(nrm, hl)))
        right.append(add(p, mul(nrm, -hr)))
    body = Polygon(curve(left, n) + curve(right, n)[::-1]).buffer(0)
    return unary_union([body, circ(points[0], sum(halves[0]) / 2), circ(points[-1], sum(halves[-1]) / 2)])


def leg(f, s, k=1.0, boot=0.0, toe=(0, 0.5), air=None):
    """A leg from hip to ankle: the thigh full at the top, the knee narrow, the calf swelling below it."""
    hip, kn, an = f.j[s + "h"], f.j[s + "k"], f.j[s + "a"]
    outer_left = s == "l"
    pts = [hip, lerp(hip, kn, 0.25), lerp(hip, kn, 0.55), lerp(hip, kn, 0.85), kn,
           lerp(kn, an, 0.22), lerp(kn, an, 0.5), lerp(kn, an, 0.8), an]
    outer = [13, 13.5, 10.5, 8, 7, 8 + boot, 7 + boot, 5 + boot, 4.5 + boot]
    inner = [11, 10, 9, 7, 6.5, 7.5 + boot, 6 + boot, 4.5 + boot, 4 + boot]
    if f.sex == "f":
        outer = [o * 0.92 for o in outer]
        inner = [i * 0.9 for i in inner]
    halves = [((o * k, i * k) if outer_left else (i * k, o * k)) for o, i in zip(outer, inner)]
    f.body.append(contour(pts, halves))
    if air:
        foot_air(f, an, air, boot)
    else:
        f.foot(an, toe, boot)


def arm(f, s, k=1.0, hand="fist", toward=None, **kw):
    """An arm: a round shoulder, the biceps, a narrow elbow, the forearm swelling then tapering."""
    sh, el, wr = f.j[s + "s"], f.j[s + "e"], f.j[s + "w"]
    pts = [sh, lerp(sh, el, 0.3), lerp(sh, el, 0.62), el, lerp(el, wr, 0.28), lerp(el, wr, 0.62), wr]
    widths = [9.5, 8.4, 7.4, 5.6, 6.6, 5.2, 4.0]
    if f.sex == "f":
        widths = [x * 0.8 for x in widths]
    f.body.append(contour(pts, [(x * k, x * k) for x in widths]))
    d = norm(v(wr, toward)) if toward else norm(v(el, wr))
    before = len(f.body)
    f.hand(wr, d, hand, **kw)
    f.hand_shapes[s] = unary_union(f.body[before:])


def torso(f, chest=1.0, waist=0.78, hips=1.0, neck=6.5):
    """The trunk from the four corners of a pose: shoulders and hips. The chest is broad, the waist
    pulled in, the hips round; it follows the pose's tilts."""
    j = f.j
    ls, rs, lh, rh, S = j["ls"], j["rs"], j["lh"], j["rh"], j["S"]
    c_sh, c_h = mid(ls, rs), mid(lh, rh)
    w_sh = dist(ls, rs) / 2
    up = norm(v(c_h, c_sh))
    side = norm(v(ls, rs))
    def at(t, half, sgn):
        return add(lerp(c_sh, c_h, t), mul(side, sgn * half))
    pts = []
    for sgn, sh, hp in ((-1, ls, lh), (1, rs, rh)):
        part = [add(S, mul(side, sgn * neck), mul(up, 2)), add(lerp(S, sh, 0.6), mul(up, 4.5)),
                add(sh, mul(up, 2.5)), add(sh, mul(side, sgn * 2.5), mul(up, -6)),
                at(0.3, w_sh * 0.92 * chest, sgn), at(0.62, w_sh * 0.62 * waist / 0.78, sgn),
                add(hp, mul(side, sgn * 4.5 * hips), mul(up, 3)), add(hp, mul(side, sgn * 3 * hips), mul(up, -6))]
        if sgn == 1:
            part.reverse()
        pts += part
        if sgn == -1:
            pts.append(add(c_h, mul(up, -12)))
    f.torso_shape = outline(pts)
    f.body.append(f.torso_shape)


def transform(f, k, origin=(100, 290), dx=0.0, dy=0.0):
    """Scales a finished figure by {k} about {origin} and moves it: a crouching figure drawn at full
    height is brought down to its real size."""
    from shapely import affinity
    from shapely.geometry.base import BaseGeometry
    ox, oy = origin
    def g(shape):
        return affinity.translate(affinity.scale(shape, k, k, origin=(ox, oy, 0)), dx, dy)
    def p(pt):
        return (ox + (pt[0] - ox) * k + dx, oy + (pt[1] - oy) * k + dy)
    moved = {}
    for name in ("back", "body", "front", "weapon", "lines", "weapon_lines"):
        new = []
        for s in getattr(f, name):
            new.append(g(s))
            moved[id(s)] = id(new[-1])
        setattr(f, name, new)
    f.hand_shapes = {s: g(h) for s, h in f.hand_shapes.items() if h is not None}
    if getattr(f, "torso_shape", None) is not None:
        f.torso_shape = g(f.torso_shape)
    for key, val in list(f.j.items()):
        if isinstance(val, tuple) and len(val) == 2 and key not in ("up",):
            f.j[key] = p(val)
    accents = []
    for a in f.accents:
        kind, c, r = a
        accents.append((kind, g(c), r) if isinstance(c, BaseGeometry) else (kind, p(c), r * k))
        moved[id(a)] = id(accents[-1])
    f.accents = accents
    f.parts = {name: {moved.get(i, i) for i in ids} for name, ids in f.parts.items()}
    f.scale = k
    # Items drawn on the figure later are measured from its head, so the head shrinks with it.
    f.b = dict(f.b, head=tuple(x * k for x in f.b["head"]))
    if f.grip:
        f.grip["x"], f.grip["y"] = p((f.grip["x"], f.grip["y"]))
    return f


def hair(f, pts, layer="body"):
    """A mass of hair as one outline in the head's own frame (x right, y down, in head radii); points
    given with "s" are the sharp ends of locks."""
    shape = outline([(*f.at_head(p[0], p[1]), *p[2:]) for p in pts])
    (f.back if layer == "back" else f.front if layer == "front" else f.body).append(shape)
    return shape


def baggy_leg(f, s, k=1.0, toe=(0, 0.5)):
    """A leg in loose trousers: full from the hip to below the knee, then bound tight round the shin."""
    hip, kn, an = f.j[s + "h"], f.j[s + "k"], f.j[s + "a"]
    pts = [hip, lerp(hip, kn, 0.3), lerp(hip, kn, 0.7), kn, lerp(kn, an, 0.22), lerp(kn, an, 0.45),
           lerp(kn, an, 0.75), an]
    widths = [12, 12.5, 11.5, 11, 10.5, 7.5, 6, 5]
    f.body.append(contour(pts, [(x * k, x * k) for x in widths]))
    f.foot(an, toe, 0.5)


def foot_air(f, an, d, boot=2.0, length=15.0):
    """A boot off the ground, its toe pointing along {d}."""
    d = norm(d)
    f.body.append(hull2(an, 4.8 + boot * 0.6, add(an, mul(d, length)), 2.0))


def hem(a, b, out, count, length, seed=1, lean=0.0):
    """A ragged hem from {a} to {b}: tatters of uneven length hanging along {out}."""
    rnd = random.Random(seed)
    o = norm(out)
    pts = []
    for i in range(count):
        t0, t1 = i / count, (i + 1) / count
        tip_t = (t0 + t1) / 2 + lean / count
        k = length * rnd.uniform(0.45, 1.3)
        pts.append(add(lerp(a, b, tip_t), mul(o, k)) + ("s",))
        if i < count - 1:
            pts.append(add(lerp(a, b, t1), mul(o, k * 0.12)))
    return pts
