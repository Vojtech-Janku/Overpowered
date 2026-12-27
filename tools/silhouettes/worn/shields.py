"""Shields: strapped to the free forearm. Where that arm is raised or held out, the shield stands on the ground and
leans on a leg, and one who sits has it slung on the back. The clock ring has no handle: it floats behind the head."""
import math

import numpy as np
from shapely.geometry import box

from figure import GROUND
from geo import lerp, mul, rot
from raster import FINE, W, art, outside, place
from worn import Worn

# The height of each on a figure of scale 1, in units, and its middle in its own pixels.
SHIELDS = {"slit-tower-shield": (98, (134, 280)), "sunburst-shield": (48, (160, 169)),
           "skull-tower-shield": (98, (146, 285)), "spiked-buckler": (39, (149, 169)),
           "white-kite-shield": (72, (137, 235))}

# Moved from where the rule puts it: across and down, in units.
MOVED = {
    "sorcerer-5": (-4, 0),   # clear of the belt
}
# Standing on the ground: where its side by the leg is, across, and how far it leans: above 0 to a leg on its right,
# below 0 to one on its left.
STANDING = {
    "fighter-5": (171, 8),
    "sorcerer-1": (92, -8),
    "sorcerer-2": (113, -8),
    "sorcerer-4": (64, 9),
    "bard-1": (58, 10),
    "bard-2": (98, 8),
    "bard-3": (112, -8),
    "bard-5": (97, -9),
}
# Slung on the back: where the shield's middle is, its turn, and its width, narrower seen from the side.
SLUNG = {
    "bard-4": {"slit-tower-shield": ((33, 165), 18, 0.9), "skull-tower-shield": ((35, 166), 18, 0.9),
               "sunburst-shield": ((39, 157), 0, 0.92), "spiked-buckler": ((43, 151), 0, 1),
               "white-kite-shield": ((37, 165), 18, 0.9)},
}


def strapped(f, side):
    """Where the middle of a shield on the forearm is, and how far it is turned."""
    e, w = f.j[side + "e"], f.j[side + "w"]
    # The way the forearm goes: 0 hanging down, 90 level.
    lean = math.degrees(math.atan2(w[0] - e[0], w[1] - e[1]))
    x, y = lerp(e, w, 0.55)
    dx, dy = MOVED.get(f.name, (0, 0))
    # A shield hangs nearly upright, whatever the arm does.
    return (x + dx, y + dy), -0.3 * lean if abs(lean) < 50 else 0


def stood(img, middle, scale, side, turn, flip):
    """The shield on the ground, the side it leans to at {side} across."""
    at = (100, 200)   # laid down here first, to find its lowest point and that side
    solid = place(img, middle, at, scale, turn, flip)[..., 3] > 0.5
    low, across = np.flatnonzero(solid.any(1))[-1], np.flatnonzero(solid.any(0))[-1 if turn > 0 else 0]
    return place(img, middle, (at[0] + side - across / FINE, at[1] + GROUND - low / FINE), scale, turn, flip)


def carried(name):
    height, middle = SHIELDS[name]

    def fit(f):
        img = art(name)
        scale = height * f.scale / img.shape[0]
        # The buckler's long spike points away from the body.
        spike = name == "spiked-buckler"
        if f.name in SLUNG:
            to, turn, wide = SLUNG[f.name][name]
            return Worn(back=place(img, middle, to, scale, turn, spike, (wide, 1)))
        if f.name in STANDING:
            side, turn = STANDING[f.name]
            return Worn(front=stood(img, middle, scale, side, turn, spike and turn > 0))
        side = "r" if f.grip["hand"] == "l" else "l"
        to, turn = strapped(f, side)
        return Worn(front=place(img, middle, to, scale, turn, spike and side == "l"))
    return fit


# ---------------------------------------------------------------- the clock ring
DIAL, DIAL_RADIUS = (420, 420), 306   # the middle of its picture, and its rim, without what sticks out
TIPS = [(-62, -376), (62, -376), (0, -392), (-327, -323), (327, 309), (-342, 158), (-356, 0), (356, 0)]   # how far that is
HALO = 53                             # its radius on a figure of scale 1

# Figures that need their own: {r} the ring's radius, {turn} in degrees, and {hide}, a part of the picture where it does
# not show: a gap between the arms and the body with only its lowest tip in it. The tallest figures leave no room for
# the XII above the head, so there the ring is turned until it stands beside it.
HALOS = {
    "fighter-2": dict(hide=(110, 135, 150, 170)), "fighter-3": dict(turn=-35),
    "fighter-4": dict(r=56, hide=(95, 125, 130, 150)), "bard-1": dict(turn=-35, hide=(102, 95, 121, 141)), "bard-3": dict(turn=-35),
}


def clock_ring(f):
    """The broken ring floats behind the head and shoulders like a halo, all of it inside the picture."""
    own = HALOS.get(f.name, {})
    turn, k = own.get("turn", 0), own.get("r", HALO * f.scale) / DIAL_RADIUS
    tips = [rot(mul(tip, k), turn) for tip in TIPS]
    x = min(max(f.j["head"][0], 1 - min(t[0] for t in tips)), W - 1 - max(t[0] for t in tips))
    y = max(f.j["head"][1] + 6, 2 - min(t[1] for t in tips))
    ring = place(art("broken-clock-ring"), DIAL, (x, y), k, turn)
    return Worn(back=outside(ring, box(*own["hide"])) if "hide" in own else ring)


ITEMS = {name: carried(name) for name in SHIELDS} | {"broken-clock-ring": clock_ring}
