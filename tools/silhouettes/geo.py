"""Geometry for the silhouettes: vectors, two-bone IK, smooth curves and shapely helpers."""
import math

from shapely import affinity
from shapely.geometry import Point, Polygon
from shapely.ops import unary_union

Q = 16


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


def mid(a, b):
    return lerp(a, b, 0.5)


def dist(a, b):
    return math.hypot(b[0] - a[0], b[1] - a[1])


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


def angle_of(a):
    return math.degrees(math.atan2(a[1], a[0]))


def ik(root, target, l1, l2, bend):
    """The middle joint of a two-bone limb from {root} reaching for {target}; {bend} picks the side."""
    d = dist(root, target)
    dd = max(min(d, l1 + l2 - 0.01), abs(l1 - l2) + 0.01)
    base = math.atan2(target[1] - root[1], target[0] - root[0])
    a = math.acos(max(-1.0, min(1.0, (l1 * l1 + dd * dd - l2 * l2) / (2 * l1 * dd))))
    joint = (root[0] + math.cos(base + bend * a) * l1, root[1] + math.sin(base + bend * a) * l1)
    end = add(joint, mul(norm(v(joint, target)), l2))
    return joint, end


# ---------------------------------------------------------------- shapes
def circ(c, r):
    return Point(c).buffer(r, quad_segs=Q)


def hull2(a, ra, b, rb):
    return unary_union([circ(a, ra), circ(b, rb)]).convex_hull


def chain(points, radii):
    return unary_union([hull2(points[i], radii[i], points[i + 1], radii[i + 1]) for i in range(len(points) - 1)])


def ell(c, rx, ry, deg=0.0):
    return affinity.rotate(affinity.scale(circ(c, 1), rx, ry), deg, origin=c)


def catmull(points, closed=True, n=10, alpha=0.5):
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


def blob(points, n=10):
    return Polygon(catmull(points, True, n)).buffer(0)


def poly(points):
    return Polygon(points).buffer(0)


def curve(points, n=10):
    """An open smooth curve through {points}, as a list of points."""
    return catmull(points, False, n)


def tapered(points, w0, w1, n=10):
    """A stroke along a smooth curve through {points}, {w0} wide at the start and {w1} at the end."""
    line = curve(points, n)
    left, right = [], []
    for i, p in enumerate(line):
        a = line[max(i - 1, 0)]
        b = line[min(i + 1, len(line) - 1)]
        nrm = perp(v(a, b))
        w = (w0 + (w1 - w0) * i / (len(line) - 1)) / 2
        left.append(add(p, mul(nrm, w)))
        right.append(add(p, mul(nrm, -w)))
    return Polygon(left + right[::-1]).buffer(0)


def limb(points, widths):
    """A limb through {points}, {widths} wide at each (full widths): straight tapered sides that
    meet at a crisp corner where the limb bends, and rounded only at its two ends."""
    left, right = [], []
    n = len(points)
    for i, p in enumerate(points):
        a = points[max(i - 1, 0)]
        b = points[min(i + 1, n - 1)]
        if 0 < i < n - 1:
            n1 = perp(v(points[i - 1], p))
            n2 = perp(v(p, points[i + 1]))
            nm = norm(add(n1, n2))
            # A mitre, limited so a sharp bend does not shoot out a spike.
            k = 1.0 / max(0.55, n1[0] * nm[0] + n1[1] * nm[1])
        else:
            nm = perp(v(a, b))
            k = 1.0
        w = widths[i] / 2 * k
        left.append(add(p, mul(nm, w)))
        right.append(add(p, mul(nm, -w)))
    shape = Polygon(left + right[::-1]).buffer(0)
    return unary_union([shape, circ(points[0], widths[0] / 2), circ(points[-1], widths[-1] / 2)])


def outline(points, n=8):
    """A closed shape through {points}, smooth except at points given as (x, y, "s"): sharp corners.
    This is how a figure is drawn by hand: contours that flow, and points where cloth or steel is cut."""
    pts = [(p[0], p[1]) for p in points]
    sharp = [len(p) > 2 for p in points]
    if not any(sharp):
        return blob(pts, n)
    k = sharp.index(True)
    pts = pts[k:] + pts[:k] + [pts[k]]
    sharp = sharp[k:] + sharp[:k] + [True]
    out, run = [], [pts[0]]
    for p, s in zip(pts[1:], sharp[1:]):
        run.append(p)
        if s:
            out += curve(run, n)[:-1] if len(run) > 2 else run[:-1]
            run = [p]
    return Polygon(out).buffer(0)


def stroke(points, w0, w1=None, n=8):
    """A smooth tapered stroke through {points}: a lock of hair, a strap, a ribbon."""
    return tapered(curve(points, n) if len(points) > 2 else points, w0, w0 if w1 is None else w1)
