"""Effects: glowing eyes and runes, burning steps, drifting sparks. Each is cut from its picture into
its single signs, prints or shards, which are laid on the figure one by one."""
import base64
import math
import zlib
from functools import lru_cache

import cv2
import numpy as np
from shapely.geometry import LineString, Point

from geo import lerp, rot
from raster import FINE, H, OUT, W, art, empty, inside, shade, stack, webp
from worn import Worn
from worn.head import eye_level, faced, spot


@lru_cache(None)
def cut(name, x, y, w, h):
    """The one sign, print or shard of the picture {name} that fills the box at ({x}, {y}), without
    the crumbs of its neighbours."""
    img = art(name)[y:y + h, x:x + w]
    _, parts, stats, _ = cv2.connectedComponentsWithStats((img[..., 3] > 0.02).astype(np.uint8))
    return img * (parts == 1 + stats[1:, cv2.CC_STAT_AREA].argmax())[..., None]


def alight(canvas, k):
    """The canvas with its bright parts {k} times as bright and its dark ones as they are."""
    bright = np.clip((canvas[..., :3].max(2, keepdims=True) - 0.35) * 6, 0, 1)
    return np.concatenate([np.minimum(canvas[..., :3] * (1 + (k - 1) * bright), canvas[..., 3:]), canvas[..., 3:]], 2)


def lay(canvas, img, to, scale, turn=0.0, stretch=(1.0, 1.0), slant=1.0):
    """Paints {img} on the canvas, its middle on the point {to}: {scale} units to a pixel, stretched
    along its own axes, turned, and at last pressed flat to {slant} of its height. Only the part of
    the canvas under it is touched, which keeps effects made of many small pieces quick."""
    size = scale * FINE
    if size < 0.66:   # shrink the source first, so that its thin lines survive
        img = cv2.resize(img, None, fx=size, fy=size, interpolation=cv2.INTER_AREA)
        size = 1.0
    c, s = math.cos(math.radians(turn)), math.sin(math.radians(turn))
    m = np.array([[c * stretch[0], -s * stretch[1]], [s * stretch[0] * slant, c * stretch[1] * slant]]) * size
    half = np.array(img.shape[1::-1]) / 2
    middle = np.array(to) * FINE
    reach = np.abs(m) @ half + 2
    x0, y0 = np.maximum(np.floor(middle - reach), 0).astype(int)
    x1, y1 = np.minimum(np.ceil(middle + reach), (W * FINE, H * FINE)).astype(int)
    if x0 < x1 and y0 < y1:
        laid = cv2.warpAffine(img, np.column_stack([m, middle - (x0, y0) - m @ half]), (int(x1 - x0), int(y1 - y0)))
        under = canvas[y0:y1, x0:x1]
        under[:] = laid + under * (1 - laid[..., 3:])


def glow(canvas, wide, strong):
    """A soft light of the canvas's own colours, {wide} units wide, to lie under it."""
    light = cv2.resize(canvas, None, fx=0.25, fy=0.25, interpolation=cv2.INTER_AREA)
    light = cv2.GaussianBlur(light, (0, 0), wide * FINE / 4) * strong
    return np.clip(cv2.resize(light, (W * FINE, H * FINE), interpolation=cv2.INTER_LINEAR), 0, 1)


# ---------------------------------------------------------------- glowing eyes
EYES = 0.0146   # units to a pixel


def eyes(f):
    """The pair at the level every helmet and mask has its eye holes at (head.py)."""
    k = EYES * f.scale
    img = faced(f, art("glowing-eyes"), 700, 1040, k)
    c = empty()
    lay(c, img, spot(f, 0, eye_level(f) - 0.3 * f.scale), k, f.j["head_tilt"], (1, 1.2))
    bright = c * np.clip(c[..., :3].sum(2, keepdims=True) - 1.0, 0, 1)
    return Worn(front=stack(glow(bright, 1.6, 1.3), glow(bright, 0.5, 1.0), c))


# ---------------------------------------------------------------- glowing runes
# Each sign's box in the picture, and how far it leans from upright (degrees clockwise).
SIGNS = {"arrow": ((0, 173, 190, 276), 27), "claw": ((106, 386, 133, 275), -24), "star": ((50, 587, 160, 265), 0),
         "beak": ((41, 802, 146, 152), 0), "hook": ((23, 1024, 182, 376), 25)}

# The signs on the arms and down the trunk: from joint to joint, how far along, which one, how long in units.
RUNES = [("ls", "le", 0.55, "arrow", 17), ("le", "lw", 0.48, "hook", 20), ("rs", "re", 0.55, "claw", 18),
         ("re", "rw", 0.48, "hook", 20), ("S", "P", 0.2, "star", 20), ("S", "P", 0.56, "beak", 12)]

# The leg that bears two more, and how far down it they are; {None}: only the lower one.
LEG = {"bard-2": ("l", 0.13, 0.66), "bard-3": ("l", 0.16, 0.62), "bard-4": ("r", None, 0.5), "bard-5": ("r", 0.2, 0.62)}

# Joints the signs follow instead of the figure's own: limbs seen end on, or hidden by the body.
JOINTS = {"sorcerer-1": dict(P=(69, 151)),
          "bard-4": dict(ls=None, rs=(110, 126), re=(126, 154), rw=None, rh=(139, 162), ra=(147, 240))}


@lru_cache(None)
def sign(name):
    """The sign {name} upright: its picture, trimmed."""
    box, lean = SIGNS[name]
    img = np.pad(cut("glowing-runes", *box), ((90, 90), (90, 90), (0, 0)))
    h, w = img.shape[:2]
    img = cv2.warpAffine(img, cv2.getRotationMatrix2D((w / 2, h / 2), lean, 1), (w, h))
    ys, xs = np.where(img[..., 3] > 0.05)
    return img[ys.min():ys.max() + 1, xs.min():xs.max() + 1]


def on_limb(body, p, q, t, thick):
    """The middle of the limb from {p} to {q}, {t} of the way down, the way it points and its width."""
    x, y = lerp(p, q, t)
    angle = math.degrees(math.atan2(q[1] - p[1], q[0] - p[0]))
    side = rot((thick, 0), angle + 90)
    across = LineString([(x - side[0], y - side[1]), (x + side[0], y + side[1])]).intersection(body)
    across = min(getattr(across, "geoms", [across]), key=Point(x, y).distance)
    middle = across.centroid
    return (middle.x, middle.y), angle - 90, across.length


def runes(f):
    """The signs burnt into the body: along the arms and one leg and down the chest, as wide as the
    limb lets them be."""
    c = empty()
    leg, high, low = LEG.get(f.name, ("l", 0.25, 0.62))
    body = f.body
    j = f.j | JOINTS.get(f.name, {})
    on_leg = [(leg + "h", leg + "a", high, "arrow", 24), (leg + "h", leg + "a", low, "hook", 28)]
    for a, b, t, name, long in RUNES + on_leg:
        if j[a] and j[b] and t:
            to, turn, width = on_limb(body, j[a], j[b], t, 9 * f.scale)
            img = sign(name)
            lay(c, img, to, min(long * f.scale / img.shape[0], 0.85 * width / img.shape[1]), turn)
    c = inside(shade(c, 1.9), body.buffer(-0.4))   # dark on the picture: here they glow
    return Worn(front=stack(inside(stack(glow(c, 2.4, 1.1), glow(c, 0.7, 0.8)), body), c))


# ---------------------------------------------------------------- smouldering steps
# The boxes of the left and right print and of the embers in the picture.
PRINTS = [(34, 490, 372, 379), (510, 90, 332, 442)]
EMBERS = [(842, 71, 60, 61), (112, 407, 83, 86), (1, 660, 39, 44), (330, 738, 42, 54), (746, 496, 22, 34),
          (521, 88, 30, 28), (346, 438, 39, 33)]

# Over each print, five embers: how far before and above its middle, and how large.
RISING = [(-9, -9, 0.085), (5, -13, 0.075), (10, -7, 0.07), (-3, -20, 0.07), (3, -29, 0.055)]

# Which way the figure has come (1: to the right) and where the prints lie, the ground there being free.
STEPS = {
    "fighter-1": (-1, [177, 118, 90]), "fighter-2": (1, [44, 78, 112]), "fighter-3": (1, [22, 49]),
    "fighter-4": (-1, [152, 118, 84]), "fighter-5": (1, [46, 82, 118]),
    "sorcerer-1": (1, [22, 49]), "sorcerer-2": (-1, [178, 151, 124]), "sorcerer-3": (-1, [178, 151, 124]),
    "sorcerer-4": (1, [22, 84]), "sorcerer-5": (-1, [131, 82]),
    "bard-1": (1, [22, 78, 104]), "bard-2": (-1, [178, 152, 126]), "bard-3": (1, [22, 47]), "bard-4": (1, [22, 50, 78]),
    "bard-5": (-1, [178, 151, 124]),
}

# Rocks as wide as the picture leave no free ground: there the prints pass in front of the rock.
ON_ROCK = {"fighter-4", "bard-4"}


def steps(f):
    """A trail of burning footprints on the ground, seen flat from the side."""
    way, along = STEPS[f.name]
    c = empty()
    for i, x in enumerate(along):
        foot = cut("smouldering-steps", *PRINTS[i % 2])[:, ::way]
        lay(c, foot, (x, 290 if i % 2 else 284.5), 0.068, 45 * way, slant=0.55)
        for n, (dx, dy, k) in enumerate(RISING):
            ember = EMBERS[(i * len(RISING) + n) % len(EMBERS)]
            lay(c, cut("smouldering-steps", *ember), (x + way * dx, 286 + dy), k)
    c = alight(c, 1.5)
    bright = c * np.clip(c[..., :3].sum(2, keepdims=True) - 0.5, 0, 1)
    c = stack(glow(bright, 2.5, 1.6), c)
    return Worn(front=c) if f.name in ON_ROCK else Worn(back=c)


# ---------------------------------------------------------------- drifting sparks
# The light round a shard, so that the black ones show on the dark: the purple of their hearts, made purer.
LIGHT = np.array([0.62, 0.3, 0.72, 1], np.float32)

# The shards' boxes in the picture.
SHARDS = {"long": (759, 0, 208, 234), "broad": (0, 227, 163, 261), "thin": (776, 608, 135, 213),
          "star": (444, 258, 36, 57), "star2": (209, 515, 36, 46),
          "chip": (210, 56, 46, 64), "chip2": (915, 318, 57, 78), "chip3": (294, 676, 61, 69)}

# Those that drift round a figure and how long they are, in units: the largest first, to find room first.
SPARKS = [("long", 26), ("broad", 25), ("thin", 22), ("long", 16), ("broad", 15), ("chip2", 11), ("thin", 13),
          ("star", 9), ("chip3", 9), ("star2", 8), ("chip", 8), ("star", 6)]


def places(f):
    """The sparks with a place for each: round the figure, clear of its body and its face, far from
    one another. The same for a figure each time."""
    rng = np.random.default_rng(zlib.crc32(f.name.encode()))
    body = f.shape.union(Point(f.j["head"]).buffer(2 * f.head[1]))
    chosen = []
    for kind, long in SPARKS:
        near, edge = long * 0.45 + 1, long * 0.5 + 5
        best = None
        for x, y in zip(rng.uniform(edge, W - edge, 160), rng.uniform(edge + 4, 282 - edge, 160)):
            away = body.distance(Point(x, y))
            if near < away < 26:
                room = min((math.hypot(x - a, y - b) for _, _, a, b in chosen), default=50) * rng.uniform(0.8, 1)
                if best is None or room > best[0]:
                    best = room, x, y
        if best:
            chosen.append((kind, long, *best[1:]))
    return chosen


@lru_cache(None)
def spark(kind, long):
    """The picture of a shard {long} units long with a little glow round it, as the text of a webp, and
    the picture's width and height in units."""
    img = cut("drifting-sparks", *SHARDS[kind])
    k = long * OUT / math.hypot(*img.shape[:2])
    img = cv2.resize(img, None, fx=k, fy=k, interpolation=cv2.INTER_AREA)
    img = alight(np.pad(img, ((8, 8), (8, 8), (0, 0))), 1.6)
    img = img + cv2.GaussianBlur(img[..., 3:] * LIGHT, (0, 0), 3.5) * 1.1 * (1 - img[..., 3:])
    data = base64.b64encode(webp(img, 55)).decode()
    return data, img.shape[1] / OUT, img.shape[0] / OUT


def sparks(f):
    """The shards, each floating at its own pace: the large ones up and down, the small ones rising and
    fading. All begin in the middle of their way, so that they show from the first moment."""
    out = []
    for i, (kind, long, x, y) in enumerate(places(f)):
        data, w, h = spark(kind, long)
        seconds = 5 + i * 1.7 % 3
        timing = f'dur="{seconds:.1f}s" begin="-{seconds * (0.3 + 0.13 * i % 0.4):.1f}s" repeatCount="indefinite"'
        sway = (-1) ** i * 2
        if long > 8:
            drift = (f'<animateTransform attributeName="transform" type="translate" values="0 3;{sway} -3;0 3" '
                     f'calcMode="spline" keyTimes="0;.5;1" keySplines=".4 0 .6 1;.4 0 .6 1" {timing}/>')
        else:
            drift = (f'<animateTransform attributeName="transform" type="translate" values="0 9;{sway} -9" {timing}/>'
                     f'<animate attributeName="opacity" values="0;1;1;0" keyTimes="0;.25;.7;1" {timing}/>')
        out.append(f'<g>{drift}<image x="{x - w / 2:.1f}" y="{y - h / 2:.1f}" width="{w:g}" height="{h:g}" '
                   f'href="data:image/webp;base64,{data}"/></g>')
    return Worn(svg="".join(out))


ITEMS = {"glowing-eyes": eyes, "glowing-runes": runes, "smouldering-steps": steps, "drifting-sparks": sparks}
