"""Shields: strapped to the free forearm, or slung on the back of one whose free arm is busy."""
import math

from geo import lerp
from raster import art, place
from worn import Worn

# The height of each on a figure of scale 1, in units, and its middle in its own pixels.
SHIELDS = {"slit-tower-shield": (98, (134, 280)), "sunburst-shield": (48, (160, 169)),
           "skull-tower-shield": (98, (146, 285)), "spiked-buckler": (39, (149, 169)),
           "white-kite-shield": (72, (137, 235))}

# Moved from where the rule puts it: across and down, in units.
MOVED = {
    "sorcerer-5": (-4, 0),   # clear of the belt
    "bard-2": (6, 0),        # more of the hand thrown up shows
    "bard-3": (9, 6),        # clear of the face
    "bard-5": (3, 6),        # hung from the arm held out
}
# Slung on the back: where the shield's middle is, its turn, and its width, narrower seen from the side.
SLUNG = {
    "bard-4": {"slit-tower-shield": ((33, 165), 18, 0.9), "skull-tower-shield": ((35, 166), 18, 0.9),
               "sunburst-shield": ((39, 157), 0, 0.92), "spiked-buckler": ((43, 151), 0, 1),
               "white-kite-shield": ((37, 165), 18, 0.9)},
}


def strapped(f, side, height):
    """Where the middle of a shield {height} units tall is on the forearm, and how far it is turned."""
    e, w = f.j[side + "e"], f.j[side + "w"]
    # The way the forearm goes: 0 hanging down, 90 level, 180 straight up.
    lean = math.degrees(math.atan2(w[0] - e[0], w[1] - e[1]))
    x, y = lerp(e, w, 0.55)
    if abs(lean) > 120:   # hung from a raised forearm, so the hand shows over its rim
        y = max(y, lerp(e, w, 0.85)[1] + height / 2)
    dx, dy = MOVED.get(f.name, (0, 0))
    # A shield hangs nearly upright, whatever the arm does.
    return (x + dx, y + dy), -0.3 * lean if abs(lean) < 50 else 0


def carried(name):
    height, middle = SHIELDS[name]

    def fit(f):
        img = art(name)
        side = "r" if f.grip["hand"] == "l" else "l"
        tall = height * f.scale
        back = f.name in SLUNG
        to, turn, wide = SLUNG[f.name][name] if back else (*strapped(f, side, tall), 1)
        # The buckler's long spike points away from the body.
        flip = name == "spiked-buckler" and (side == "l" or back)
        canvas = place(img, middle, to, tall / img.shape[0], turn, flip, (wide, 1))
        return Worn(back=canvas) if back else Worn(front=canvas)
    return fit


ITEMS = {name: carried(name) for name in SHIELDS}
