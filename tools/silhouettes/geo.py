"""Vectors: points and directions as (x, y), y growing downwards, and an ellipse."""
import math

from shapely import affinity
from shapely.geometry import Point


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


def dist(a, b):
    return math.hypot(b[0] - a[0], b[1] - a[1])


def norm(a):
    length = math.hypot(*a) or 1.0
    return (a[0] / length, a[1] / length)


def rot(a, deg):
    r = math.radians(deg)
    c, s = math.cos(r), math.sin(r)
    return (a[0] * c - a[1] * s, a[0] * s + a[1] * c)


def angle_of(a):
    return math.degrees(math.atan2(a[1], a[0]))


def ell(c, rx, ry, deg=0.0):
    """An ellipse about {c}, {rx} by {ry}, turned {deg} degrees."""
    return affinity.rotate(affinity.scale(Point(c).buffer(1, quad_segs=16), rx, ry), deg, origin=c)
