"""The deep hood: open in front, with the figure's own head inside it.

In the opening are the inside of the hood and, before it, the silhouette's own head, its loose hair
tucked in; nothing else that is worn may show there. The cape lies on the shoulders, its long point
down the chest. The picture looks to the right: for a head that looks at the viewer, its left half
is laid on both sides.
"""
import numpy as np
from shapely.geometry import LineString, Polygon
from shapely.ops import unary_union

from geo import add, lerp, mul, norm, rot, v as way
from raster import BLACK, FINE, art, bend, empty, outside, piece, region, shape_of, stack, without
from worn import Worn
from worn.clothes import hand_up

# In the picture's pixels: the hood above the cape, its opening along the inner edge of the rim, and its half to
# the left of the crease from the top down to the throat.
TOP = [(-5, -5), (346, -5), (346, 205), (300, 216), (290, 224), (265, 232), (247, 238), (226, 259), (209, 280),
       (200, 283), (189, 280), (140, 231), (101, 226), (77, 239), (50, 222), (-5, 222)]
OPENING = [(228, 88), (150, 133), (96, 198), (106, 214), (145, 223), (192, 277), (208, 277), (222, 256), (245, 232),
           (285, 214), (299, 197), (290, 160), (284, 131)]
LEFT = [(-5, -5), (195, -5), (195, 0), (213, 28), (226, 76), (228, 88), (200, 283), (-5, 283)]

# Where the points of the hood lie round a head: across, the way it looks, and down from the middle of the head, 1
# being half the head's height.
SHELL = {(150, 20): (-0.6, -1.8), (108, 65): (-1.22, -1.22), (80, 135): (-1.58, -0.35), (40, 200): (-1.86, 0.55),
         (50, 218): (-1.76, 0.78), (77, 237): (-1.38, 1.02)}
ASIDE = SHELL | {
    (195, 0): (-0.12, -1.95), (213, 28): (0.08, -1.68), (228, 88): (0.22, -1.28), (235, 38): (0.5, -1.6),
    (265, 85): (0.95, -1.12), (288, 120): (1.24, -0.68), (295, 155): (1.4, -0.12), (306, 197): (1.57, 0.42),
    (265, 231): (1.0, 0.98), (150, 133): (-0.72, -0.75), (96, 198): (-1.2, 0.35), (106, 214): (-1.12, 0.62),
    (145, 223): (-0.68, 0.85), (192, 277): (0.05, 1.5), (208, 277): (0.2, 1.5), (245, 232): (0.72, 0.95),
    (285, 214): (1.2, 0.68), (299, 197): (1.42, 0.4), (284, 131): (1.1, -0.6)}
AHEAD = SHELL | {
    (195, 0): (0, -1.95), (213, 28): (0, -1.7), (228, 88): (0, -1.3), (150, 133): (-0.82, -0.75),
    (96, 198): (-1.25, 0.35), (106, 214): (-1.17, 0.62), (145, 223): (-0.7, 0.85), (192, 277): (-0.08, 1.5),
    (200, 283): (0, 1.55)}

# What a figure has of its own: how far the cape's two {shoulders} are moved, the line down the chest from the {neck}
# to the {tip} of the long point, points of the cape's {collar}, and the way the hood {looks}.
OWN = {
    "fighter-1": dict(looks=-1),
    "fighter-2": dict(neck=(122, 103), tip=(112, 162), shoulders=((-2, -5), (0, 0))),
    "fighter-4": dict(neck=(101, 76), tip=(98, 142), shoulders=((4, -4), (0, -3))),
    "fighter-5": dict(neck=(122, 172), tip=(116, 218),
                      collar={(245, 232): (0.1, 1.15), (265, 231): (0.25, 1.1), (200, 283): (-0.25, 1.5)}),
    "bard-2": dict(shoulders=((0, -9), (0, -9)), neck=(120, 88)),
}

# The hair, and a hood of the figure's own, that the deep hood hides: all of the silhouette in this area but the head
# itself. The area ends at the shoulders.
HAIR = {
    "fighter-1": [(60, 60), (165, 60), (165, 140), (129, 140), (127.8, 119), (126, 110), (121, 106.5), (108, 102),
                  (91, 101.5), (60, 100)],
    "fighter-3": [(80, 0), (200, 0), (200, 112), (137, 112), (131, 92), (129.3, 82), (129, 67), (127, 60), (118, 53),
                  (88, 50), (87, 46), (80, 46)],
    "fighter-4": [(80, 20), (124, 20), (124, 52), (114, 60), (90, 53.5), (80, 53)],
    "fighter-5": [(112, 112), (175, 112), (175, 172), (142, 172), (137, 164), (136, 151), (130, 149.5), (124, 145),
                  (118, 142), (112, 140)],
    "sorcerer-1": [(20, 30), (100, 30), (100, 66), (80, 71), (77, 69), (64, 73), (53, 79), (53, 81), (49, 92),
                   (20, 100)],
    "sorcerer-3": [(50, 45), (115, 45), (115, 90), (101, 91), (95, 94), (70, 95), (63.5, 94), (50, 92)],
    "sorcerer-4": [(110, 40), (128, 40), (128, 84), (108, 82), (106, 78)],
    "sorcerer-5": [(80, 15), (150, 15), (150, 92), (127, 92), (122, 80), (118, 78), (117, 73), (105, 73), (95, 72),
                   (80, 72)],
    "bard-1": [(100, 3), (150, 3), (150, 33), (134, 35), (114, 35), (100, 33)],
    "bard-2": [(106, 30), (200, 30), (200, 120), (166, 118), (163.5, 108), (160, 104), (155, 98), (146, 92), (138, 86),
               (131, 78), (110, 70), (106, 62)],
    "bard-3": [(80, 3), (100, 3), (100, 30), (92, 36), (86, 36), (80, 33)],
    "bard-5": [(72, 28), (118, 28), (118, 66), (103, 67), (90, 67), (72, 66)],
}
# The head without its hair, in the same measure as the points of the hood.
FACE = [(0, -1), (0.5, -0.87), (0.84, -0.5), (0.93, -0.05), (0.88, 0.3), (0.7, 0.66), (0.4, 0.94), (0, 1.03),
        (-0.4, 0.94), (-0.7, 0.66), (-0.88, 0.3), (-0.93, -0.05), (-0.84, -0.5), (-0.5, -0.87)]

LINING = np.array([0x3A, 0x31, 0x4B], np.float32) / 255


def dark(shape):
    """{shape} in the figures' own black."""
    return np.array([*BLACK, 1], np.float32) * region(shape, empty().shape[:2], FINE, 3)


def bare_head(f):
    """The head and neck without the hair, any gap between the two closed."""
    h, ry = f.j["head"], f.head[1]
    face = Polygon([add(h, rot((x * ry, y * ry), f.j["head_tilt"])) for x, y in FACE]).buffer(2).buffer(-2)
    neck = LineString([h, f.j["S"]]).buffer(0.5 * ry)
    return unary_union([f.shape.intersection(unary_union([face, neck])).buffer(2.5).buffer(-2.5), hand_up(f)])


def hidden(f):
    """What of the silhouette is out of sight under the hood."""
    if f.name not in HAIR:
        return Polygon()
    return Polygon(HAIR[f.name]).difference(bare_head(f))


def lining(shape):
    """The inside of the hood: lightest by the rim and darker the deeper it is."""
    mask = region(shape, empty().shape[:2], FINE, 3)
    x0, y0, x1, y1 = shape.bounds
    ys, xs = np.mgrid[0:mask.shape[0], 0:mask.shape[1]].astype(np.float32) / FINE
    out = np.hypot((xs - (x0 + x1) / 2) / (x1 - x0), (ys - (y0 + y1) / 2) / (y1 - y0)) * 2
    light = np.clip(0.5 + 0.5 * out, 0, 1)[..., None]
    return np.concatenate([LINING * light * mask, mask], 2).astype(np.float32)


def deep_hood(f):
    img, own, j, ry = art("deep-hood"), OWN.get(f.name, {}), f.j, f.head[1]
    looks = own.get("looks", f.look)
    side = -1 if looks < 0 else 1
    low = min(1, (j["head"][1] - 1.5) / (1.95 * ry))   # a head close to the picture's upper edge has a flatter hood

    def at(p, side=side):
        return add(j["head"], rot((side * p[0] * ry, p[1] * ry * (low if p[1] < 0 else 1)), j["head_tilt"]))

    places = ASIDE if looks else AHEAD
    top = piece(img, TOP)
    hollow = without(top, OPENING)
    if looks:
        hood = bend(hollow, [(p, at(q)) for p, q in places.items()])
        inner = bend(piece(np.ones_like(img), OPENING), [(p, at(q)) for p, q in places.items()])
    else:
        half, gap = piece(hollow, LEFT), piece(np.ones_like(img), Polygon(OPENING).intersection(Polygon(LEFT)))
        sides = [[(p, at(q, s)) for p, q in places.items()] for s in (1, -1)]
        hood = np.maximum(*(bend(half, pins) for pins in sides))
        inner = np.maximum(*(bend(gap, pins) for pins in sides))
    inner = shape_of(inner).buffer(1.2)
    head = bare_head(f) if f.name in HAIR else f.body
    return Worn(front=outside(stack(lining(inner), dark(head.intersection(inner)), cape(f, img, own, at, side), hood),
                              hand_up(f)))


def cape(f, img, own, at, side):
    """What lies on the shoulders, its long point down the chest."""
    j = f.j
    ls, rs = (add(j[k], by) for k, by in zip(("ls", "rs"), own.get("shoulders", ((0, 0), (0, 0)))))
    neck, out = own.get("neck", j["S"]), mul(norm(way(ls, rs)), 5 * f.scale)
    down = norm(add(norm(way(j["S"], j["P"])), (0, 1)))   # between the way the trunk leans and straight down
    collar = {p: ASIDE[p] for p in ((77, 237), (145, 223), (245, 232), (265, 231))} | {(200, 283): (0.1, 1.52)}
    pins = [(p, at(q)) for p, q in (collar | own.get("collar", {})).items()]
    corners = [((0, 310), (18, 400)), ((341, 308), (323, 400))][::side]
    for (corner, below), to in zip(corners, (add(ls, mul(out, -1)), add(rs, out))):
        pins += [(corner, to), (below, add(to, mul(down, 16 * f.scale)))]
    tip = own.get("tip", add(neck, mul(down, 58 * f.scale)))
    pins += [((183, 655), tip), ((209, 440), lerp(add(neck, (0, 4)), tip, 0.42))]   # the point, the pendant
    return bend(without(img, Polygon(TOP).buffer(-3)), pins)


ITEMS = {"deep-hood": deep_hood}
