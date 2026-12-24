"""Helmets, masks and crowns: laid on the head, tilted with it and turned the way the face looks.

All of them, and the glowing eyes (effects.py), share one place for the eyes, so that they glow in
the eye holes of whatever is worn. A helmet's scarf is cut from it and laid round the neck, which on
a head pushed forward is not straight below the chin.
"""
import math

import numpy as np
from shapely.geometry import LineString, Point, Polygon
from shapely.ops import unary_union

from geo import add, mul, rot, v
from raster import art, bend, inside, piece, stack, turned, without
from worn import Worn

# How far the middle line of the face lies beside the middle of the head: units, for a head 13 high.
TURN = {"fighter-2": 3.2, "fighter-4": -2, "fighter-5": 3, "sorcerer-1": 3, "sorcerer-3": 2.5, "sorcerer-4": 3,
        "sorcerer-5": -3, "bard-3": 2.5, "bard-4": 3, "bard-5": -2.5}

# The eyes lie a little below the middle of the head; lower on a head close to the picture's upper edge.
EYES = 1.0
LOW = {"bard-1": 2.0, "bard-3": 1.8}


def spot(f, x, y):
    """The point of the picture {x} to the right of and {y} below the middle of the head, tilted with it."""
    return add(f.j["head"], rot((x, y), f.j["head_tilt"]))


def eye_level(f):
    return LOW.get(f.name, EYES) * f.scale


def faced(f, img, middle, radius, k):
    """The cut-out, {k} units to a pixel, turned the way the face looks."""
    by = TURN.get(f.name, 0) * f.scale / (radius * k)
    return turned(img, middle, radius, by) if by else img


# ---------------------------------------------------------------- helmets and the mask
# In pixels of each picture: the point between the eyes, how far from it the turn reaches ({radius}),
# points of the helmet itself ({head}) and its {crest}, the outline of its scarf, and the scarf's two
# corners and its tip. {horn}: the root of the left horn, its tip and more points on it; the right one
# is its mirror image about {middle}. {size}: units to a pixel, for a head 13 high.
HELMETS = {
    "horned-helmet": dict(
        eyes=(214, 352), radius=212, size=0.105,
        head=[(118, 215), (310, 215), (165, 185), (263, 185), (95, 300), (335, 300), (100, 400), (325, 400),
              (214, 365), (214, 500), (130, 270), (300, 270)],
        crest=(214, 125), middle=212,
        horn=[(100, 250), (122, 3), (88, 72), (117, 72), (32, 138), (92, 145), (4, 232), (60, 235)],
        scarf=[(90, 425), (122, 408), (118, 424), (150, 452), (218, 497), (290, 450), (320, 424), (303, 408),
               (336, 425), (330, 455), (365, 486), (300, 570), (285, 620), (221, 700), (150, 605), (55, 490)],
        corners=[(68, 484), (354, 486), (221, 693)]),
    "beast-skull-helmet": dict(
        eyes=(243, 245), radius=195, size=0.105,
        head=[(143, 132), (308, 132), (138, 195), (322, 195), (60, 180), (386, 180), (248, 414), (20, 280), (415, 293),
              (3, 385), (418, 390), (243, 245)],
        crest=(230, 78), middle=224,
        horn=[(128, 170), (149, 4), (75, 70), (113, 90), (58, 140), (112, 150)],
        scarf=[(84, 432), (116, 402), (115, 370), (127, 368), (182, 407), (245, 437), (292, 408), (306, 383),
               (327, 392), (322, 412), (342, 452), (328, 472), (232, 638), (94, 443)],
        corners=[(88, 432), (339, 452), (232, 630)]),
    "faceless-mask": dict(
        eyes=(158, 203), radius=122, size=0.11,
        head=[(158, 0), (32, 155), (275, 155), (50, 300), (250, 300), (158, 355)],
        scarf=[(30, 318), (50, 300), (58, 320), (108, 357), (165, 387), (212, 362), (246, 318), (252, 302), (272, 322),
               (265, 345), (295, 376), (168, 578), (-6, 378), (34, 340)],
        corners=[(3, 376), (283, 376), (166, 568)]),
}

# The feather of the beast's mane that hangs over the scarf: it would dangle without it.
FEATHER = [(310, 392), (349, 402), (352, 470), (336, 525), (318, 470)]

# Larger, and wider still, where hair would stand out round the helmet.
SIZE = {"fighter-3": (1.03, 1.02), "fighter-4": (1.05, 1.06), "sorcerer-2": (1.05, 1.05), "bard-1": (1.03, 1.1),
        "bard-5": (1.05, 1.08)}

# Heads close to the picture's upper edge: how far the horns swing outwards (degrees), how long they
# are then, and how much lower the crest is (pixels).
HORNS = {
    "fighter-3": {"horned-helmet": (40, 0.54, 17), "beast-skull-helmet": (25, 0.85, 0)},
    "sorcerer-2": {"horned-helmet": (32, 0.8, 0)},
    "bard-1": {"horned-helmet": (40, 0.53, 17), "beast-skull-helmet": (32, 0.8, 0)},
    "bard-3": {"horned-helmet": (44, 0.55, 17), "beast-skull-helmet": (32, 0.8, 0)},
}

# Where the scarf's corners and tip lie on necks that are not straight below the head.
SCARF = {
    "fighter-2": ((113, 95), (140.5, 104.5), (120, 123)),
    "fighter-5": ((123, 159), (143, 169), (128, 187)),
    "sorcerer-4": ((87, 78), (110, 84), (97, 103)),
    "bard-3": ((82, 38), (101, 45), (92, 63)),
    "bard-4": ((79, 131), (102, 134), (87, 155)),
}

# Where it would hang into the air, the scarf ends with the neck.
CLOSE = {"fighter-2", "fighter-5", "bard-3", "bard-4"}


def swung(horn, angle, short):
    """The points of a left {horn} swung outwards by {angle} degrees and {short} times as long, its
    root staying where it is: pairs of old and new places."""
    root, tip = horn[:2]
    out = []
    for p in horn[1:]:
        t = min(1, math.dist(root, p) / math.dist(root, tip)) ** 0.5
        reach = mul(v(root, p), 1 - (1 - short) * t)
        out.append((p, add(root, rot(reach, -angle * t))))
    return out


def horns(f, name):
    """The pairs of pixels that bend the helmet's horns, for the heads that need it."""
    h = HELMETS[name]
    if "horn" not in h:
        return []
    angle, short, lower = HORNS.get(f.name, {}).get(name, (0, 1, 0))
    left = swung(h["horn"], angle, short)
    right = [tuple((2 * h["middle"] - x, y) for x, y in pair) for pair in left]
    return left + right + [(h["crest"], (h["crest"][0], h["crest"][1] + lower))]


def helmet(name):
    """The function that fits the helmet {name} to a figure."""
    h = HELMETS[name]
    x0, y0 = h["eyes"]

    def fit(f):
        size, wide = SIZE.get(f.name, (1, 1))
        k = h["size"] * f.scale * size

        def on(p):
            return spot(f, (p[0] - x0) * k * wide, eye_level(f) + (p[1] - y0) * k)
        pins = [(p, on(p)) for p in h["head"] + h["corners"]] + [(p, on(q)) for p, q in horns(f, name)]
        if f.name not in SCARF:
            return Worn(front=bend(faced(f, art(name), x0, h["radius"], k), pins))
        cuts = [h["scarf"], FEATHER] if name == "beast-skull-helmet" else [h["scarf"]]
        head = without(art(name), unary_union([Polygon(c) for c in cuts]))
        scarf = spread(piece(art(name), Polygon(h["scarf"]).buffer(3)), h["corners"], SCARF[f.name])
        if f.name in CLOSE:
            scarf = inside(scarf, f.body.buffer(0.8))
        return Worn(front=stack(scarf, bend(faced(f, head, x0, h["radius"], k), pins)))
    return fit


def spread(img, corners, to):
    """The cut-out laid flat so that its three {corners} come to the points {to}."""
    m = np.linalg.solve(np.column_stack([corners, np.ones(3)]), np.array(to))
    middle = np.mean(corners, axis=0)
    return bend(img, list(zip(corners, to)) + [(middle, np.append(middle, 1) @ m)])


# ---------------------------------------------------------------- crowns
# The two ends of the band, the stone in its middle, how high the stone sits above the middle of the
# head and how tall the crown is (units to a pixel), the points of the band and the tips of the spikes.
CROWNS = {
    "iron-spike-crown": dict(
        ends=(32, 328), stone=(180, 247), high=7, tall=0.078, radius=178,
        band=[(30, 295), (330, 295), (180, 335), (180, 247), (75, 345), (285, 345), (110, 235), (250, 235)],
        spikes=[(180, 0), (66, 82), (293, 82), (2, 140), (357, 140), (130, 182), (230, 182), (148, 165), (212, 165)]),
    "silver-circlet": dict(
        ends=(10, 332), stone=(171, 74), high=5.5, tall=0.074, radius=170,
        band=[(5, 85), (337, 85), (171, 0), (171, 165), (171, 74), (100, 90), (240, 90)], spikes=[]),
}
SPIKES_FROM = 215   # the crown's spikes begin above this row

# The half of the circlet's ring that goes round the back of the head.
BEHIND = [(0, 85), (0, 40), (163, 40), (157, 57), (137, 62), (100, 62), (60, 68), (35, 77), (24, 87), (12, 85)]
BEHIND = unary_union([Polygon(BEHIND), Polygon([(342 - x, y) for x, y in BEHIND])])

# Shorter spikes on the heads close to the picture's upper edge.
SPIKES = {"fighter-3": 0.7, "sorcerer-2": 0.95, "bard-1": 0.5, "bard-3": 0.6}

# How far the head reaches left and right at the brow where a hand in the hair hides it.
BROW = {"bard-3": (16.5, 12.5)}


def brow(f):
    """How far the head reaches at the brow, hair and all, to the left and right of its middle."""
    if f.name in BROW:
        return BROW[f.name]
    y = -5 * f.scale
    line = LineString([spot(f, -40, y), spot(f, 40, y)]).intersection(f.body)
    middle, most = Point(spot(f, 0, y)), f.head[0] * 1.55
    across = min(getattr(line, "geoms", [line]), key=middle.distance)
    return [min(most, middle.distance(Point(end))) for end in (across.coords[0], across.coords[-1])]


def crown(name):
    """The function that fits the crown {name} round a figure's brow, hair and all."""
    c = CROWNS[name]
    x0, y0 = c["stone"]

    def fit(f):
        left, right = brow(f)
        k = (left + right) / (c["ends"][1] - c["ends"][0])

        def on(p, short=1.0):
            y = SPIKES_FROM - (SPIKES_FROM - p[1]) * short
            return spot(f, (right - left) / 2 + (p[0] - x0) * k, ((y - y0) * c["tall"] - c["high"]) * f.scale)
        pins = [(p, on(p)) for p in c["band"]] + [(p, on(p, SPIKES.get(f.name, 1))) for p in c["spikes"]]

        def laid(img):
            return bend(faced(f, img, x0, c["radius"], k), pins)
        if name == "silver-circlet":
            return Worn(back=laid(piece(art(name), BEHIND)), front=laid(without(art(name), BEHIND)))
        return Worn(front=laid(art(name)))
    return fit


ITEMS = {name: helmet(name) for name in HELMETS} | {name: crown(name) for name in CROWNS}
