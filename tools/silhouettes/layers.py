"""The avatar in layers.

Each figure is split into its body and the weapon or instrument it holds, if any. Every item is
fitted to the figure (worn/). The app stacks the layers a player wears into one picture, so a bought
sword takes the place of the figure's own blade.

A pose is written as one JSON file, its layers in the order they are painted, the lowest first.
A layer is shown when one of the items in its "when" is worn (or always, when "when" is empty) and
all the items in its "also" are, and hidden when one in its "unless" is worn. {svg} is the layer's
picture and {shape} its plain outline, which the aura is cut to (without it, {svg} is its own
outline). Layers with "fx" are effects: left out of that outline.
"""
import json

from shapely.geometry import Polygon

from raster import blank, image, shape_of
from render import fill_path, fmt, wrap
from worn import armour, clothes, effects, element, gear, head, hood, shields, weapons

# The Agora's items by the slot they are worn in.
SLOTS = {"WEAPON": weapons.ITEMS, "SHIELD": shields.ITEMS, "ARMOUR": armour.ITEMS, "HEAD": head.ITEMS,
         "CLOTHES": clothes.ITEMS | hood.ITEMS, "GEAR": gear.ITEMS, "EFFECT": effects.ITEMS}
WIDE = "-12 -48 224 348"   # the app's frame with room round the figure (AvatarArt)
ELEMENT = "element-weapon"
SLOT_OF = {art: slot for slot, arts in SLOTS.items() for art in arts}

# Where each kind of layer is painted, the lowest first.
BACK = {"broken-clock-ring": 6, "EFFECT": 8, "CLOTHES": 10, "GEAR": 12, "SHIELD": 14, "WEAPON": 16, "HEAD": 18}
BODY = 20
COAT = 22
FRONT = {"star-robes": 28, "ARMOUR": 30, "CLOTHES": 32, "deep-hood": 34, "glowing-runes": 36, "HEAD": 38, "GEAR": 40,
         "SHIELD": 42, "WEAPON": 44, "EFFECT": 50}


class Pose:
    def __init__(self, f):
        self.f = f
        self.body = f.body
        self.layers = []

    def add(self, z, name, svg, shape=None, when=(), also=(), unless=(), fx=False):
        if svg:
            layer = dict(z=z, name=name, svg=svg, when=list(when), also=list(also), unless=list(unless), fx=fx)
            if shape is not None:
                layer["shape"] = shape
            self.layers.append(layer)

    def canvas(self, z, name, canvas, over="", move=None, **rule):
        """A layer painted from a canvas, with {over}, plain SVG shapes, on top, all of it moved by {move}."""
        if not blank(canvas):
            outline = "" if rule.get("fx") else fill_path(shape_of(canvas), hole=2.0)
            put = "{}" if move is None else f'<g transform="translate({fmt(move[0])} {fmt(move[1])})">{{}}</g>'
            self.add(z, name, put.format(image(canvas) + over), shape=put.format(outline + over), **rule)


def at_hand(behind):
    """Where a weapon is painted, held before the body or {behind} it."""
    return BACK["WEAPON"] if behind else FRONT["WEAPON"]


def own_weapon(p):
    held = p.f.weapon
    if not held.is_empty:
        # It reaches a hair into the body, or a thin line shows where the two only touch.
        held = held.union(held.buffer(0.4).intersection(p.body))
        if p.f.grip["z"] == "back":   # a blade behind the head goes on under the hair that a hood hides
            held = held.union(held.convex_hull.intersection(p.body).intersection(hood.hidden(p.f)))
        p.add(at_hand(p.f.grip["z"] == "back"), "own-weapon", fill_path(held, hole=1.0), unless=list(weapons.ITEMS))


def body(p):
    """The figure without its weapon, and what its own weapon hides, painted once a bought one takes its place.
    The hair is a layer of its own: a hood hides it."""
    hair = hood.hidden(p.f)
    for name, shape, rule in (("body", p.body, {}), ("mended", p.f.mend, dict(when=list(weapons.ITEMS)))):
        rest, loose = shape.difference(hair), shape.intersection(hair)
        loose = loose.union(loose.buffer(0.4).intersection(shape))   # the two overlap, as with the weapon
        for part, name, off in ((rest, name, ()), (loose, f"{name}-hair", list(hood.ITEMS))):
            if not part.is_empty:
                p.add(BODY, name, fill_path(part, hole=1.0), unless=off, **rule)


def gripping_hand(f):
    """The hand that holds the weapon, painted again over it."""
    h = f.hands.get(f.grip["hand"], Polygon())
    return fill_path(h) if not h.is_empty else ""


def item(p, art):
    slot = SLOT_OF[art]
    w = SLOTS[slot][art](p.f)
    front = FRONT.get(art, FRONT[slot])
    fx = slot == "EFFECT"
    p.canvas(BACK.get(art, BACK.get(slot, 18)), f"{art}-back", w.back, move=w.move, when=[art], fx=fx)
    p.canvas(COAT, f"{art}-coat", w.coat, when=[art], fx=fx)
    p.canvas(front, art, w.front, gripping_hand(p.f) if slot == "WEAPON" else "", when=[art], fx=fx)
    if w.svg:
        p.add(front, art, w.svg, shape="", when=[art], fx=fx)


def element_layers(p, arts=weapons.ITEMS):
    """The weapon's element: flames along whichever weapon is in hand, or round a bare fist."""
    def layers(w, z, **rule):
        p.canvas(z - 0.5, ELEMENT, w.back, fx=True, **rule)
        p.canvas(z + 0.5, ELEMENT, w.front, fx=True, **rule)
    layers(element.element(p.f, None), at_hand(p.f.grip["z"] == "back"), when=[ELEMENT], unless=list(weapons.ITEMS))
    for art in arts:
        layers(element.element(p.f, art), at_hand(weapons.is_behind(p.f, art)), when=[art], also=[ELEMENT])


def pose_layers(f, only=None):
    """The layers of the figure {f}; {only} some items, to try them out."""
    p = Pose(f)
    body(p)
    own_weapon(p)
    for art in SLOT_OF:
        if only is None or art in only:
            item(p, art)
    if only is None or ELEMENT in only:
        element_layers(p, [a for a in weapons.ITEMS if only is None or a in only])
    p.layers.sort(key=lambda layer: layer["z"])
    return [{k: v for k, v in layer.items() if k != "z"} for layer in p.layers]


def compose(layers, wear=(), effects=True):
    """The SVG of the figure wearing {wear} in the wide frame: what the app does, here to look at the result."""
    wear = set(wear)
    out = []
    for layer in layers:
        if layer["when"] and not wear.intersection(layer["when"]):
            continue
        if not wear.issuperset(layer["also"]) or wear.intersection(layer["unless"]) or (layer["fx"] and not effects):
            continue
        out.append(f'<g class="{layer["name"]}">{layer["svg"] if effects else layer.get("shape", layer["svg"])}</g>')
    return wrap("".join(out), WIDE)


def write(path, f):
    layers = pose_layers(f)
    path.write_text(json.dumps({"layers": layers}, separators=(",", ":")) + "\n")
    return layers
