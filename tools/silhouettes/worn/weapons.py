"""Weapons: held in the figure's weapon hand.

A blade or a lute is held at its grip and points where the figure's own weapon would. A pole (the
staff, the scythe) is held by the shaft, its head up and its foot on or near the ground: the hand
closes on it wherever that puts it, and the shaft is made longer or shorter to reach, so that the
head keeps its size. The tables give each figure its own way of holding each weapon.
"""
import math
from dataclasses import dataclass
from functools import lru_cache

import cv2
import numpy as np

from geo import add, angle_of, rot, v
from raster import art, place, without
from worn import Worn

# ---------------------------------------------------------------- blades and the lute
# On each picture: the middle of the grip, the end the weapon points to, and its length in units
# from the one to the other on a figure of scale 1.
GRIPS = {
    "dark-iron-greatsword": ((335, 90), (40, 680), 125),
    "broken-sword": ((80, 530), (395, 5), 105),
    "lute-of-light": ((275, 165), (135, 625), 74),
}

# How a figure holds one when the rule is not good enough: {angle} the way it points (degrees: 0
# right, 90 down), {length} in units, {to} the point of the figure's picture the grip is at, {flip}
# when it is mirrored, and {behind} when it is behind the body.
HOLDS = {
    "dark-iron-greatsword": {
        "fighter-1": dict(angle=117, length=118),
        "fighter-2": dict(angle=-91, length=122, to=(173, 194)),
        "fighter-3": dict(angle=4, length=150),
        "fighter-4": dict(angle=97, length=142),
        "fighter-5": dict(angle=-74, length=135),
        "sorcerer-1": dict(angle=84),
        "sorcerer-2": dict(angle=80, to=(20, 145)),
        "sorcerer-3": dict(angle=-83, length=108),
        "sorcerer-4": dict(length=112),
        "sorcerer-5": dict(angle=-83, length=112),
        "bard-3": dict(angle=86),
        "bard-4": dict(length=94),
        "bard-5": dict(angle=-66, length=88),
    },
    "broken-sword": {
        "fighter-2": dict(angle=-93, length=118, to=(177, 194), flip=True),
        "fighter-3": dict(angle=2, length=155),
        "fighter-5": dict(angle=-74, length=115),
        "sorcerer-2": dict(angle=80, to=(22, 145), flip=True),
        "sorcerer-3": dict(angle=-86),
        "sorcerer-5": dict(angle=-78),
        "bard-5": dict(angle=-66, length=90),
    },
    "lute-of-light": {
        "fighter-2": dict(angle=92),
        "fighter-3": dict(angle=38, behind=False),
        "fighter-5": dict(angle=88),
        "sorcerer-1": dict(angle=82),
        "sorcerer-2": dict(angle=74),
        "sorcerer-3": dict(angle=80),
        "sorcerer-5": dict(angle=85),
        "bard-3": dict(angle=82),
        "bard-4": dict(angle=172),
        "bard-5": dict(angle=-78, length=70),
    },
}


@dataclass
class Held:
    """A cut-out in the hand: its pixel {at} on the figure's point {to}."""
    img: np.ndarray
    at: tuple
    to: tuple
    scale: float
    turn: float
    flip: bool = False

    def canvas(self):
        return place(self.img, self.at, self.to, self.scale, self.turn, self.flip)

    def point(self, px):
        """Where a pixel of the cut-out is on the figure."""
        x, y = v(self.at, px)
        return add(self.to, rot(((-x if self.flip else x) * self.scale, y * self.scale), self.turn))


def by_grip(name, f):
    at, tip, length = GRIPS[name]
    own = HOLDS[name].get(f.name, {})
    scale = own.get("length", length * f.scale) / math.dist(at, tip)
    flip = own.get("flip", False)
    x, y = v(at, tip)
    turn = own.get("angle", f.grip["angle"]) - angle_of((-x if flip else x, y))
    return Held(art(name), at, own.get("to", (f.grip["x"], f.grip["y"])), scale, turn, flip)


def gripped(name):
    def fit(f):
        canvas = by_grip(name, f).canvas()
        return Worn(back=canvas) if is_behind(f, name) else Worn(front=canvas)
    return fit


# ---------------------------------------------------------------- poles
@dataclass
class Pole:
    """A pole's picture, in its pixels."""
    middle: list     # along the middle of its shaft, from the foot to the neck
    top: tuple       # the middle of the head, on the line from the foot to the neck
    head: list       # an outline round the head

    @property
    def foot(self):
        return self.middle[0]

    @property
    def neck(self):
        """Below the head, where the shaft that can be made longer starts."""
        return self.middle[-1]


POLES = {
    "orbiting-stones-staff": Pole([(12, 688), (48, 555), (68, 495), (98, 405), (118, 345), (150, 240), (163, 195)],
                                  (192, 95), [(-9, -9), (330, -9), (330, 215), (175, 180), (-9, 200)]),
    "ice-scythe": Pole([(17, 675), (25, 610), (43, 550), (83, 430), (134, 310), (160, 250), (196, 160)],
                       (222, 85), [(120, -9), (540, -9), (540, 310), (225, 115), (120, 130)]),
}

# How each figure holds each pole: {angle} the way its head points, {size} units to a pixel of its
# head, {top} and {foot} how high up the picture the two ends are, {to} the point of the shaft the
# hand holds, {flip} for a scythe whose blade goes to the left, and {head} "back" when the head is
# behind the body, or {behind} when all of it is. {reach} is for a pole laid across the shoulders:
# how far it goes on each side of the hand, to its foot and to its head.
STANDS = {
    "orbiting-stones-staff": {
        "fighter-1": dict(angle=-101, size=0.28, top=88),
        "fighter-2": dict(angle=-97, size=0.26, top=122, to=(175, 194)),
        "fighter-3": dict(angle=1, size=0.26, reach=(33, 124), behind=True),
        "fighter-4": dict(angle=-92, size=0.27, top=48),
        "fighter-5": dict(angle=-80, size=0.27, top=78, to=(29, 158)),
        "sorcerer-1": dict(angle=-84, size=0.24, top=34, foot=245, to=(24, 150)),
        "sorcerer-2": dict(angle=-83, size=0.24, top=44, foot=250, to=(24, 143)),
        "sorcerer-3": dict(angle=-82, size=0.25, top=48, foot=275, to=(28, 118)),
        "sorcerer-4": dict(angle=-86, size=0.28, top=72),
        "sorcerer-5": dict(angle=-88, size=0.27, top=72, to=(162, 146)),
        "bard-1": dict(angle=-86, size=0.25, top=44, foot=280),
        "bard-2": dict(angle=-81, size=0.25, top=34),
        "bard-3": dict(angle=-83, size=0.25, top=32, foot=250, to=(31, 86)),
        "bard-4": dict(angle=-78, size=0.28, top=70, foot=283),
        "bard-5": dict(angle=-83, size=0.28, top=34, foot=240, to=(37, 87)),
    },
    "ice-scythe": {
        "fighter-1": dict(angle=-100, size=0.32, top=48),
        "fighter-2": dict(angle=-92, size=0.33, top=42, to=(176, 194), flip=True),
        "fighter-3": dict(angle=4, size=0.25, reach=(33, 130), behind=True),
        "fighter-4": dict(angle=-93, size=0.3, top=36, head="back"),
        "fighter-5": dict(angle=-90, size=0.33, top=52),
        "sorcerer-1": dict(angle=-88, size=0.28, top=34, head="back"),
        "sorcerer-2": dict(angle=-85, size=0.28, top=35, to=(21, 145), head="back"),
        "sorcerer-3": dict(angle=-88, size=0.28, top=34, to=(25, 118)),
        "sorcerer-4": dict(angle=-90, size=0.32, top=38, flip=True),
        "sorcerer-5": dict(angle=-90, size=0.3, top=35, flip=True, head="back"),
        "bard-1": dict(angle=-82, size=0.27, top=34, flip=True, head="back"),
        "bard-2": dict(angle=-81, size=0.26, top=34, flip=True, head="back"),
        "bard-3": dict(angle=-25, size=0.27, reach=(26, 132), behind=True),
        "bard-4": dict(angle=-86, size=0.32, top=68, foot=283, flip=True),
        "bard-5": dict(angle=-95, size=0.29, top=38, foot=240),
    },
}
FOOT = 288   # where a foot on the ground is
FINER = 2    # an upright pole has this many pixels to one of its cut-out


@lru_cache(8)
def upright(name, longer, headless=False):
    """The cut-out turned so that the pole stands straight up, its shaft below the neck {longer}
    times as long. Returns the picture and a function that finds a pixel of the cut-out on it."""
    p, img = POLES[name], art(name)
    if headless:
        img = without(img, p.head)
    h, w = img.shape[:2]
    turn = -90 - angle_of(v(p.foot, p.neck))
    corners = np.array([rot(c, turn) for c in ((0, 0), (w, 0), (0, h), (w, h))])
    x0, y0 = corners.min(0) - 2
    cols, rows = (int(n) for n in (np.ptp(corners, 0) + 4) * FINER)
    c, s = math.cos(math.radians(turn)) * FINER, math.sin(math.radians(turn)) * FINER
    m = np.array([[c, -s, -x0 * FINER], [s, c, -y0 * FINER]])
    img = cv2.warpAffine(img, m, (cols, rows), flags=cv2.INTER_CUBIC)
    neck = round((rot(p.neck, turn)[1] - y0) * FINER)
    shaft = cv2.resize(img[neck:], (cols, round((rows - neck) * longer)), interpolation=cv2.INTER_CUBIC)

    def spot(px):
        x, y = rot(px, turn)
        x, y = (x - x0) * FINER, (y - y0) * FINER
        return (x, y if y < neck else neck + (y - neck) * longer)
    return np.clip(np.vstack([img[:neck], shaft]), 0, 1), spot


def by_shaft(name, f, headless=False):
    """The pole in the hand, and a function that finds a pixel of its cut-out on the figure."""
    own, p = STANDS[name][f.name], POLES[name]
    x, y = to = own.get("to", (f.grip["x"], f.grip["y"]))
    if "reach" in own:
        below, above = own["reach"]
    else:
        rise = -math.sin(math.radians(own["angle"]))
        above, below = (y - own["top"]) / rise, (own.get("foot", FOOT) - y) / rise
    size = own["size"]
    longer = ((above + below) / size - math.dist(p.neck, p.top)) / math.dist(p.foot, p.neck)
    img, spot = upright(name, round(longer, 3), headless)
    row = spot(p.top)[1] + above / size * FINER
    xs, ys = zip(*(spot(px) for px in reversed([*p.middle, p.top])))
    at = (np.interp(row, ys, xs), row)
    held = Held(img, at, to, size / FINER, own["angle"] + 90, own.get("flip", False))
    return held, lambda px: held.point(spot(px))


def stood(name):
    def fit(f):
        whole = by_shaft(name, f)[0].canvas()
        if is_behind(f, name):
            return Worn(back=whole)
        if STANDS[name][f.name].get("head") == "back":
            # All of it behind and the shaft again in front, so that no seam shows where they part.
            return Worn(back=whole, front=by_shaft(name, f, headless=True)[0].canvas())
        return Worn(front=whole)
    return fit


def is_behind(f, name):
    """Whether the figure holds the weapon behind its body."""
    own = (HOLDS | STANDS)[name].get(f.name, {})
    return own.get("behind", f.grip["z"] == "back")


ITEMS = {name: gripped(name) for name in GRIPS} | {name: stood(name) for name in POLES}
