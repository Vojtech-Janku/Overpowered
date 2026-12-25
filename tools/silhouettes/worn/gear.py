"""Gear: what hangs from the belt, and the lantern on its pole behind the shoulder."""
import math

from geo import add, lerp, rot
from raster import art, piece, place, stack, without
from worn import Worn

# ---------------------------------------------------------------- the lantern
LANTERN = [(0, 170), (134, 170), (134, 190), (140.5, 200), (140.5, 425), (0, 425)]   # its part of the picture
RING = (70, 166)     # where it hangs from the hook
POLE = 154           # the pole's middle, across
POLE_HEIGHT = 140    # on a figure of scale 1, in units

# The pole of a figure whose free shoulder is not a good place: {out} the side it leans and hangs its
# lantern to (-1 left, 1 right), {by} the point of the body it passes behind, {lean} in degrees, {top}
# how high its tip is, {size} against the others.
POLES = {
    "fighter-1": dict(top=8),
    "fighter-2": dict(out=-1),                                     # the head is on the other side
    "fighter-3": dict(by=(124, 88), lean=31, top=21, size=0.88),   # under the blade, beside the hair
    "fighter-5": dict(out=-1, by=(92, 146), top=42),               # the head is on the other side
    "sorcerer-1": dict(by=(101, 76), size=0.92),
    "sorcerer-2": dict(out=-1, by=(67, 74)),                       # a tall shield is on the other side
    "sorcerer-4": dict(out=1, by=(119, 92)),
    "bard-1": dict(out=1, by=(154, 66), lean=14),
    "bard-2": dict(out=1, by=(140, 70), lean=14, size=0.86),       # over the hair
    "bard-3": dict(by=(132, 72), lean=25),                         # behind the raised elbow
    "bard-4": dict(out=-1, by=(74, 126), top=32),
    "bard-5": dict(by=(117, 81), size=0.82),                       # between the head and the shield
}


def lantern_pole(f):
    """The pole strapped to the back: behind the free shoulder and leaning away from the head, as high
    as the picture lets it, so that the lantern hangs clear of the body."""
    img = art("lantern-pole")
    own = POLES.get(f.name, {})
    out = own.get("out", 1 if f.grip["hand"] == "l" else -1)
    lean = own.get("lean", 10)
    scale = POLE_HEIGHT * f.scale * own.get("size", 1) / img.shape[0]
    x, y = own.get("by", add(f.j["rs" if out > 0 else "ls"], (-3 * out, 0)))
    top = own.get("top", max(4, y - 88 * f.scale))
    down = (y - top) / math.cos(math.radians(lean)) / scale   # the pixel of the pole at that point
    pole = place(without(img, LANTERN), (POLE, down), (x, y), scale, lean * out, flip=out > 0)
    # The lantern hangs straight down from the hook, however the pole leans.
    hook = add((x, y), rot(((POLE - RING[0]) * scale * out, (RING[1] - down) * scale), lean * out))
    return Worn(back=stack(pole, place(piece(img, LANTERN), RING, hook, scale, flip=out > 0)))


# ---------------------------------------------------------------- what hangs from the belt
def lean_of(f):
    """How far the trunk leans to the right, in degrees."""
    (sx, sy), (px, py) = f.j["S"], f.j["P"]
    return math.degrees(math.atan2(sx - px, py - sy))


# The point of the belt things are tied to and the side of the hip (-1 left, 1 right).
HIPS = {
    "fighter-2": ((88, 166), -1),
    "sorcerer-3": ((73, 153), -1),
    "sorcerer-5": ((103, 142), 1),
    "bard-2": ((104, 156), -1),
}
# Each thing's height on a figure of scale 1, the pixel it is tied by, and its turn on the left hip.
HUNG = {"chained-spellbook": (40, (95, 8), 8), "scroll-satchel": (40, (150, 170), 0), "hip-drum": (30, (167, 60), 10)}


def hip(f):
    """Where gear is tied: the hip away from the shield, on the belt."""
    if f.name in HIPS:
        return HIPS[f.name]
    side = f.grip["hand"]
    return lerp(f.j[side + "h"], f.j[side + "s"], 0.2), -1 if side == "l" else 1


# Where the band of the scrolls is on a figure bent low, whose back shows: slung there, not at the hip.
SLUNG_SCROLLS = {"fighter-2": (87, 71), "fighter-5": (92, 128)}


def hung(name):
    height, tied, turn = HUNG[name]

    def fit(f):
        img = art(name)
        to, out = hip(f)
        return Worn(front=place(img, tied, to, height * f.scale / img.shape[0], -turn * out, out > 0))
    return fit


def scroll_satchel(f):
    if f.name not in SLUNG_SCROLLS:
        return hung("scroll-satchel")(f)
    img = art("scroll-satchel")
    height, tied, _ = HUNG["scroll-satchel"]
    return Worn(back=place(img, tied, SLUNG_SCROLLS[f.name], height * f.scale / img.shape[0], flip=True))


# The three bottles, the middle one last: the middle of each across, and where its loop is cut from
# the next one's, a little beyond the seam so that no gap opens between them.
BOTTLES = ((66, 0, 124), (290, 232, 358), (178, 113, 243))
LOOPS = 153           # the middle of the band that holds them, down
BELT_HEIGHT = 32      # the bottles', on a figure of scale 1

# The middle of the three bottles and the tilt of the belt, where the trunk does not tell them.
BELTS = {
    "fighter-5": ((86, 193), 12),
    "sorcerer-1": ((70, 137), 0),
    "sorcerer-3": ((84, 152), 0),
    "sorcerer-5": ((101, 143), 0),
    "bard-2": ((106, 158), 6),
}


def potion_belt(f):
    """The three bottles along the waist: the belt sags to its middle, as one round a body does, and
    each bottle hangs from it, the outer ones turned outwards with the hips."""
    img = art("potion-belt")
    to, tilt = BELTS.get(f.name, (lerp(f.j["P"], f.j["S"], 0.2), 0.6 * lean_of(f)))
    scale = BELT_HEIGHT * f.scale / img.shape[0]
    middle = BOTTLES[-1][0]
    bottles = []
    for across, x0, x1 in BOTTLES:
        out = (across > middle) - (across < middle)
        loop = add(to, rot(((across - middle) * 0.95 * scale, -14 * scale * abs(out)), tilt))
        one = piece(img, [(x0, -5), (x1, -5), (x1, 320), (x0, 320)])
        bottles.append(place(one, (across, LOOPS), loop, scale, tilt - 6 * out, stretch=(1 - 0.06 * abs(out), 1)))
    return Worn(front=stack(*bottles))


ITEMS = {"lantern-pole": lantern_pole, "potion-belt": potion_belt, "chained-spellbook": hung("chained-spellbook"),
         "scroll-satchel": scroll_satchel, "hip-drum": hung("hip-drum")}
