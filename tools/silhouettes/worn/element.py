"""The weapon's element: black flames and lightning along whatever the figure fights with.

The picture is one long run of flame with lightning in it and splinters of ice about it. A stretch
of it, stood upright, is laid along the weapon: the flames behind it, licking out on both sides, and
the lightning in front."""
import math
from functools import lru_cache

import cv2
import numpy as np
from shapely.geometry import Point

from figure import GROUND
from geo import add, angle_of, dist, lerp, rot, v
from raster import W, art, outside, piece, place, stack
from worn import Worn, weapons

# Stretches of the picture: the pixels its run starts and ends at, and an outline round it.
RUNS = {
    "long": ((180, 800), (900, 40), [(-9, -9), (960, -9), (960, 640), (480, 840), (340, 870), (90, 860), (90, 480)]),
    "blade": ((519, 552), (929, 52), [(425, 420), (600, 390), (520, 270), (600, 140), (680, -9), (960, -9),
                                      (960, 440), (700, 480), (640, 640), (430, 610)]),
    # "blade" without the splinters of ice, which would end up in a face under the scythe's blade.
    "edge": ((519, 552), (929, 52), [(425, 420), (590, 390), (598, 290), (640, 170), (700, -9), (960, -9), (960, 440),
                                     (700, 480), (630, 500), (612, 610), (430, 610)]),
    "short": ((40, 1290), (440, 790), [(-9, 1100), (-9, 1390), (120, 1390), (480, 1100), (480, 770), (300, 770),
                                       (290, 860), (190, 860), (90, 860)]),
    "fist": ((765, 420), (890, 20), [(600, 290), (630, 165), (690, -9), (960, -9), (960, 440), (722, 470), (706, 436),
                                     (690, 474), (672, 428), (640, 462), (628, 412), (590, 440), (600, 395)]),
}


@lru_cache(None)
def upright(run):
    """The stretch {run}, turned so that it runs straight up: its flames, its lightning, the pixels
    it starts and ends at, and an outline of it all."""
    a, b, outline = RUNS[run]
    img = piece(art("element-weapon"), outline)
    h, w = img.shape[:2]
    turn = -90 - angle_of(v(a, b))
    corners = np.array([rot(c, turn) for c in ((0, 0), (w, 0), (0, h), (w, h))])
    x0, y0 = corners.min(0) - 2
    cols, rows = (int(n) + 4 for n in np.ptp(corners, 0))
    c, s = math.cos(math.radians(turn)), math.sin(math.radians(turn))
    img = np.clip(cv2.warpAffine(img, np.array([[c, -s, -x0], [s, c, -y0]]), (cols, rows), flags=cv2.INTER_CUBIC), 0, 1)
    # The lightning is what is near white, with a little of its glow.
    white = np.clip((img[..., :3].min(2, keepdims=True) - 0.55) / 0.3, 0, 1)
    ys, xs = np.where(img[..., 3] > 0.1)
    edge = cv2.convexHull(np.column_stack([xs, ys]).astype(np.int32))[:, 0].astype(float)
    return img * (1 - white), img * white, *(add(rot(p, turn), (-x0, -y0)) for p in (a, b)), edge


def room(edge, a, turn, across, along):
    """Whether an outline laid from the point {a} is inside the picture."""
    x, y = np.array([add(a, rot((p[0] * across, p[1] * along), turn)) for p in edge]).T
    return x.min() > 1 and x.max() < W - 1 and y.min() > 1 and y.max() < GROUND + 4


def lay(run, a, b, wide=1.4, flip=False):
    """The stretch {run} from the point {a} of the figure to {b}: its flames and its lightning. They
    are {wide} times as wide as drawn, less on a side where they would leave the picture, and stop
    short of {b} where that is not enough."""
    flames, light, start, end, edge = upright(run)
    turn = angle_of(v(a, b)) + 90
    length = dist(a, b) / dist(start, end)
    halves = [edge[(edge[:, 0] - start[0]) * side > 0] - start for side in (-1, 1)]
    widths = [wide * k for k in (1, 0.9, 0.8, 0.7, 0.6, 0.5)]
    for scale in np.linspace(length, length * 0.6, 9):
        fit = [next((w for w in widths if room(half, a, turn, -w * scale if flip else w * scale, scale)), None)
               for half in halves]
        if None not in fit:
            break
    fit = [w or widths[-1] for w in fit]
    cut = round(start[0])
    out = []
    for img in (flames, light):
        sides = [cv2.resize(half, (round(half.shape[1] * w), half.shape[0]), interpolation=cv2.INTER_CUBIC)
                 for half, w in zip((img[:, :cut], img[:, cut:]), fit)]
        out.append(place(np.clip(np.hstack(sides), 0, 1), (sides[0].shape[1], start[1]), a, scale, turn, flip))
    return out


# The flames on each weapon held at a grip: the stretch, the pixels of the weapon's picture they start
# and end at, and how wide they are.
LINES = {
    "dark-iron-greatsword": ("blade", (300, 170), (20, 690), 1.4),
    "broken-sword": ("blade", (125, 440), (400, -10), 1.4),
    "lute-of-light": ("blade", (285, 130), (105, 700), 1.4),
}

# The same on a figure's own weapon, in units of the figure's picture.
OWN = {
    "fighter-1": ("blade", (56, 191), (4, 284), 1.3),
    "fighter-3": ("blade", (62, 40), (190, 59), 1.0),
    "fighter-4": ("blade", (39, 145), (9, 284), 1.2),
    "sorcerer-3": ("long", (33, 185), (13, 42), 1.0),
    "sorcerer-5": ("blade", (150, 160), (190, 84), 1.3),
    "bard-5": ("blade", (15, 115), (50, 56), 1.7),
}


def on_staff(f):
    """The flames along the shaft, up to the stones."""
    _, spot = weapons.by_shaft("orbiting-stones-staff", f)
    top, foot = spot((180, 135)), spot((12, 688))
    if f.name == "fighter-3":   # most of the shaft is behind her neck: along the end in her hand
        return lay("blade", lerp(foot, top, 0.12), lerp(foot, top, 0.7), 1.3)
    return lay("long", lerp(top, foot, 150 / dist(top, foot)), top, 1)


def on_scythe(f, body):
    """The flames along the blade, and a few along the shaft below it. Those along the blade stay off
    the figure, and behind the blade even where the whole head of the scythe is behind the figure."""
    held, spot = weapons.by_shaft("ice-scythe", f)
    flames, light = (outside(c, body) for c in lay("edge", spot((235, 40)), spot((535, 280)), 1.3))
    flames = flames * (1 - held.canvas()[..., 3:])
    if weapons.is_behind(f, "ice-scythe"):
        return flames, light   # its shaft is hidden by the body
    top, foot = spot((205, 130)), spot((17, 675))
    shaft = lay("short", lerp(top, foot, 100 / dist(top, foot)), top, 1)
    return stack(shaft[0], flames), stack(shaft[1], light)


def element(f, weapon):
    """The flames along the bought weapon {weapon}, along the figure's own, or round its bare fist.
    They pass behind the figure's head."""
    body = f.body
    clear = body.intersection(Point(f.j["head"]).buffer(1.7 * f.head[1]))
    if weapon == "orbiting-stones-staff":
        back, front = on_staff(f)
    elif weapon == "ice-scythe":
        back, front = on_scythe(f, body)
    elif weapon:
        held = weapons.by_grip(weapon, f)
        run, a, b, wide = LINES[weapon]
        back, front = lay(run, held.point(a), held.point(b), wide)
    elif f.name in OWN:
        back, front = lay(*OWN[f.name])
        if f.grip["z"] == "back":
            back, clear = outside(back, f.shape.buffer(0.3)), body
    else:
        x, y = f.grip["x"], f.grip["y"]
        # The larger flames on the side with more room.
        back, front = lay("fist", (x, y + 18), (x, y - 40), 1, flip=x < W / 4)
    return Worn(back=outside(back, clear), front=outside(front, clear))
