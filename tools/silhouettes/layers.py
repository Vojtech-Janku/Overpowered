"""The avatar in layers, and a picture of every item for the Agora.

Each pose is split into its bare body and its own pieces: the hat or hood, the cloak, the weapon.
Every item is drawn to fit the pose (items.py). The app stacks the layers a player wears into
one picture, so a bought helmet takes the place of the pose's own hat, and a bought sword that of
its own blade.

A pose is written as one JSON file, its layers in the order they are painted, the lowest first.
A layer is shown when one of the items in its "when" is worn (or always, when "when" is empty),
and hidden when one in its "unless" is worn. Layers with "fx" are effects: left out of the outline
the aura is cut to. A layer with "wrap" is drawn through the filter of that item: the weapon's
element.
"""
import json
import random

from shapely.geometry import LineString, Polygon, box
from shapely.ops import unary_union

import items
from geo import ell, outline
from render import content, fill_path, fmt, lines_path, wrap

# Where each kind of layer is painted, the lowest first.
BACK = {"CLOTHES": 10, "GEAR": 12, "SHIELD": 14, "WEAPON": 16, "HEAD": 18}
BODY = 20
SPARE = 21
FRONT = {"star-robes": 28, "ARMOUR": 30, "CLOTHES": 32, "deep-hood": 34, "HEAD": 38, "GEAR": 40, "SHIELD": 42,
         "WEAPON": 44, "EFFECT": 50}
OWN_HEAD = 36

# Each class's weapon element: fire, frost, lightning.
ELEMENT = {
    "fighter": dict(color="#ff7a26", core="#ffd27a", freq="0.09 0.05", scale=7, blur=1.6, grow=1.2),
    "sorcerer": dict(color="#8fdcff", core="#e8fbff", freq="0.05 0.05", scale=3, blur=1.3, grow=1.0),
    "bard": dict(color="#c9a6ff", core="#f2e8ff", freq="0.35 0.35", scale=5, blur=0.9, grow=0.6),
}


def element_filter(cls):
    """The filter a weapon is drawn through when its element is bought: a coloured flame around it."""
    e = ELEMENT[cls]
    return ('<defs><filter id="element" x="-40%" y="-40%" width="180%" height="180%" '
            'color-interpolation-filters="sRGB">'
            f'<feMorphology in="SourceAlpha" operator="dilate" radius="{e["grow"]}" result="grown"/>'
            f'<feTurbulence type="fractalNoise" baseFrequency="{e["freq"]}" numOctaves="2" seed="4" result="noise"/>'
            f'<feDisplacementMap in="grown" in2="noise" scale="{e["scale"]}" xChannelSelector="R" '
            'yChannelSelector="G" result="licked"/>'
            f'<feGaussianBlur in="licked" stdDeviation="{e["blur"]}" result="soft"/>'
            f'<feFlood flood-color="{e["color"]}"/><feComposite in2="soft" operator="in" result="flame"/>'
            f'<feGaussianBlur in="SourceAlpha" stdDeviation="0.6" result="inner"/>'
            f'<feFlood flood-color="{e["core"]}" flood-opacity="0.8"/><feComposite in2="inner" operator="in" result="core"/>'
            '<feMerge><feMergeNode in="flame"/><feMergeNode in="SourceGraphic"/><feMergeNode in="core"/></feMerge>'
            '</filter></defs>')


def sparks(cls, area, seed):
    """Sparks rising round the figure and fading, in the class's colour."""
    colour = items.CLASS_GLOW[cls]
    minx, miny, maxx, maxy = area.bounds
    rnd = random.Random(seed)
    out = []
    for k in range(12):
        x = rnd.uniform(minx - 10, maxx + 10)
        y0 = rnd.uniform(miny + (maxy - miny) * 0.35, maxy - 6)
        rise = rnd.uniform(40, 80)
        dur = rnd.uniform(2.6, 4.4)
        drift = rnd.uniform(-8, 8)
        begin = f'begin="-{fmt(rnd.uniform(0, dur))}s" dur="{fmt(dur)}s" repeatCount="indefinite"'
        out.append(f'<circle cx="{fmt(x)}" cy="{fmt(y0)}" r="{fmt(rnd.uniform(0.6, 1.2))}" fill="{colour}">'
                   f'<animate attributeName="cy" values="{fmt(y0)};{fmt(y0 - rise)}" {begin}/>'
                   f'<animate attributeName="cx" values="{fmt(x)};{fmt(x + drift)}" {begin}/>'
                   f'<animate attributeName="opacity" values="0;1;0" {begin}/></circle>')
    return "".join(out)


# ---------------------------------------------------------------- lines between layers
def edges(pieces, below=None):
    """The thin lines of a layer: each piece's edge where it lies over what is painted before it,
    the pieces of the same layer or {below}, the shape under the whole layer."""
    if not pieces:
        return LineString()
    base = [below] if below is not None and not below.is_empty else []
    inside = unary_union(base + pieces).buffer(-1.0)
    out = []
    for i, p in enumerate(pieces):
        under = unary_union(base + pieces[:i])
        if under.is_empty:
            continue
        edge = p.boundary.intersection(under.buffer(-0.9))
        if i + 1 < len(pieces):
            edge = edge.difference(unary_union(pieces[i + 1:]).buffer(0.4))
        out.append(edge)
    out = [o for o in out if not o.is_empty]
    return unary_union(out).intersection(inside) if out else LineString()


def body_edge(over, body):
    """The line where the body's outline crosses a layer behind it, set just outside the outline so
    that the body, painted after, does not hide half of it."""
    return body.buffer(0.35).boundary.intersection(over.buffer(-0.9))


def hands(f, weapon, body, body_lines):
    """The hands that grip the weapon, painted again over it, with their fingers and their outline."""
    hs = [f.hand_shapes[s] for s in f.grip.get("hand", "l") if f.hand_shapes.get(s) is not None]
    if not hs:
        return None, LineString()
    h = unary_union(hs)
    lines = unary_union([body_lines.intersection(h.buffer(0.3)),
                         h.boundary.intersection(unary_union([weapon, body]).buffer(-0.9))])
    return h, lines


# ---------------------------------------------------------------- one pose
class Pose:
    def __init__(self, cls, n, f):
        self.cls, self.name, self.f = cls, f"{cls}-{n}", f
        self.bare = f.bare()
        self.body = self.bare.silhouette(False)
        self.body_lines = self.bare.detail(False)
        self.layers = []

    def add(self, z, name, svg, when=(), unless=(), fx=False, wrap_with=None):
        if svg:
            self.layers.append(dict(z=z, name=name, svg=svg, when=list(when), unless=list(unless), fx=fx,
                                    wrap=wrap_with))

    def back_layer(self, pieces, lines=(), accents=()):
        if not pieces:
            return ""
        shape = unary_union(pieces)
        return content(shape, unary_union([edges(pieces), body_edge(shape, self.body), *lines]), accents)

    def front_layer(self, pieces, lines=(), accents=(), weapon=False):
        if not pieces and not accents and not lines:
            return ""
        shape = unary_union(pieces) if pieces else Polygon()
        drawn = unary_union([edges(pieces, self.body), *lines])
        if weapon and pieces:
            h, hand_lines = hands(self.f, shape, self.body, self.body_lines)
            if h is not None:
                return content(shape, drawn.difference(h.buffer(0.4)), accents) + fill_path(h) + lines_path(hand_lines)
        return content(shape, drawn, accents)


def replaced_by(part):
    """The items that take the place of the pose's own {part}."""
    return [art for art, (slot, _) in items.ITEMS.items() if items.REPLACES.get(art, items.REPLACES.get(slot)) == part]


def own_layers(p):
    f = p.f
    z_grip = f.grip.get("z", "front")
    for part in ("cloak", "head", "weapon"):
        sub = f.only(part)
        back = list(sub.back)
        front = list(sub.body) + list(sub.front)
        if part == "weapon":
            (back if z_grip == "back" else front).extend(sub.weapon)
        lines = list(sub.lines) + list(sub.weapon_lines)
        unless = replaced_by(part)
        element = "element-weapon" if part == "weapon" else None
        back_z = {"cloak": BACK["CLOTHES"], "head": BACK["HEAD"], "weapon": BACK["WEAPON"]}[part]
        front_z = {"cloak": FRONT["CLOTHES"], "head": OWN_HEAD, "weapon": FRONT["WEAPON"]}[part]
        p.add(back_z, f"own-{part}-back", p.back_layer(back, [] if front else lines, [] if front else sub.accents),
              unless=unless, wrap_with=element)
        p.add(front_z, f"own-{part}", p.front_layer(front, lines if front else [], sub.accents if front else [],
                                                     weapon=part == "weapon"),
              unless=unless, wrap_with=element)
    if not f.only("weapon").weapon:
        # Bare-handed, the element takes the hands: claws that burn, freeze or crackle.
        bare_hands = unary_union([h for h in f.hand_shapes.values() if h is not None])
        p.add(FRONT["WEAPON"], "own-hands", content(bare_hands, p.body_lines.intersection(bare_hands.buffer(0.3)), []),
              when=["element-weapon"], unless=replaced_by("weapon"), wrap_with="element-weapon")
    spare = f.only("spare")
    if spare.body or spare.front:
        pieces = list(spare.body) + list(spare.front)
        p.add(SPARE, "spare-head", p.front_layer(pieces), when=replaced_by("head"))


def item_layers(p):
    for art, (slot, how) in items.ITEMS.items():
        a = items.draw(p.f, art, p.cls)
        if a is None:
            continue
        on = a.accent_layer or ("front" if a.front else "back")
        element = "element-weapon" if slot == "WEAPON" else None
        fx = slot == "EFFECT"
        p.add(BACK.get(slot, 18), f"{art}-back",
              p.back_layer(a.back, a.lines if on == "back" else [], a.accents if on == "back" else []),
              when=[art], wrap_with=element)
        p.add(FRONT.get(art, FRONT[slot]), art,
              p.front_layer(a.front, a.lines if on == "front" else [], a.accents if on == "front" else [],
                            weapon=slot == "WEAPON"),
              when=[art], fx=fx, wrap_with=element)


def pose_layers(cls, n, f):
    p = Pose(cls, n, f)
    p.add(0, "element", element_filter(cls), when=["element-weapon"], fx=True)
    p.add(BODY, "body", content(p.body, p.body_lines, p.bare.accents))
    own_layers(p)
    item_layers(p)
    p.add(FRONT["EFFECT"], "drifting-sparks", sparks(cls, p.body, seed=n * 31 + len(cls)),
          when=["drifting-sparks"], fx=True)
    p.layers.sort(key=lambda layer: layer["z"])
    return [{k: v for k, v in layer.items() if k != "z"} for layer in p.layers]


def compose(layers, wear=(), effects=True):
    """The SVG of the figure wearing {wear}: what the app does, here to look at the result."""
    wear = set(wear)
    out = []
    for layer in layers:
        if layer["when"] and not wear.intersection(layer["when"]):
            continue
        if wear.intersection(layer["unless"]) or (layer["fx"] and not effects):
            continue
        body = layer["svg"]
        if effects and layer["wrap"] in wear:
            body = f'<g filter="url(#element)">{body}</g>'
        out.append(f'<g class="{layer["name"]}">{body}</g>')
    return wrap("".join(out))


def write(out_dir, figures):
    """Writes avatar/<pose>.json for every pose in {figures}: (class, n, figure)."""
    out_dir.mkdir(parents=True, exist_ok=True)
    result = {}
    for cls, n, f in figures:
        layers = pose_layers(cls, n, f)
        (out_dir / f"{cls}-{n}.json").write_text(json.dumps({"layers": layers}, separators=(",", ":")) + "\n")
        result[f"{cls}-{n}"] = layers
    return result


# ---------------------------------------------------------------- the Agora's pictures
CONTEXT = "#2a2e3c"  # the dim body behind an item that needs one: a head under a hat


def accent_shapes(accents):
    return [c for kind, c, _ in accents if hasattr(c, "bounds")]


def square(shapes, pad=0.1, least=26.0):
    """A square viewBox round {shapes}, with a margin."""
    minx, miny, maxx, maxy = unary_union([s for s in shapes if not s.is_empty]).bounds
    side = max(maxx - minx, maxy - miny, least) * (1 + 2 * pad)
    cx, cy = (minx + maxx) / 2, (miny + maxy) / 2
    return f"{fmt(cx - side / 2)} {fmt(cy - side / 2)} {fmt(side)} {fmt(side)}"


def bust(f):
    """A plain head and shoulders, to show a hat or a mask on."""
    hx, hy = f.j["head"]
    rx, ry = f.b["head"]
    head = ell((hx, hy), rx, ry, f.j["head_tilt"])
    neck = box(hx - rx * 0.5, hy, hx + rx * 0.5, hy + ry * 2)
    shoulders = outline([(hx - 3.0 * rx, hy + 3.6 * ry), (hx - 2.7 * rx, hy + 2.4 * ry), (hx - 0.9 * rx, hy + 1.75 * ry),
                         (hx + 0.9 * rx, hy + 1.75 * ry), (hx + 2.7 * rx, hy + 2.4 * ry), (hx + 3.0 * rx, hy + 3.6 * ry)])
    return unary_union([head, neck, shoulders])


def picture(f, art):
    """The item {art} on its own, as the Agora shows it."""
    slot, how = items.ITEMS[art]
    if art == "element-weapon":
        g = f.keep(lambda i: True)
        g.grip = dict(x=60, y=230, angle=-58, z="front", hand="l")
        a = items.Art(g)
        items.dark_iron_greatsword(a)
        a.front = [unary_union(a.front).intersection(box(0, 60, 200, 300))]
        body = content(unary_union(a.front), edges(a.front), [])
        view = square(a.front, pad=0.18)
        return wrap(element_filter("fighter") + f'<g filter="url(#element)">{body}</g>', view)
    if art == "drifting-sparks":
        rnd = random.Random(12)
        dots = []
        for _ in range(14):
            x, y, r = rnd.uniform(10, 90), rnd.uniform(10, 90), rnd.uniform(1.2, 3.2)
            dots.append(f'<circle cx="{fmt(x)}" cy="{fmt(y)}" r="{fmt(r * 2.4)}" fill="#ff9a3a" fill-opacity="0.18"/>'
                        f'<circle cx="{fmt(x)}" cy="{fmt(y)}" r="{fmt(r)}" fill="#ffd27a"/>')
        return wrap("".join(dots), "0 0 100 100")
    g = f
    if slot == "WEAPON":
        g = f.keep(lambda i: True)
        g.grip = dict(x=60, y=236, angle=-58, z="front", hand="l")
    a = items.draw(g, art, "fighter")
    context = []
    shapes = list(a.back) + list(a.front) + accent_shapes(a.accents)
    if slot == "HEAD" or art in ("glowing-eyes", "deep-hood"):
        context = [bust(f)]
    elif art == "glowing-runes":
        le, lw = f.j["le"], f.j["lw"]
        focus = box(min(le[0], lw[0]) - 9, min(le[1], lw[1]) - 9, max(le[0], lw[0]) + 9, max(le[1], lw[1]) + 9)
        context = [f.bare().silhouette(False).intersection(focus)]
        a.accents = [x for x in a.accents if x[1].intersects(focus)]
        shapes = [focus]
    on = a.accent_layer or ("front" if a.front else "back")
    out = "".join(fill_path(c, CONTEXT) for c in context)
    if a.back:
        out += content(unary_union(a.back), unary_union([edges(a.back), *(a.lines if on == "back" else [])]),
                       a.accents if on == "back" else [])
    under = unary_union(a.back) if a.back else None
    front_shape = unary_union(a.front) if a.front else Polygon()
    out += content(front_shape, unary_union([edges(a.front, under), *(a.lines if on == "front" else [])]),
                   a.accents if on == "front" else [])
    return wrap(out, square(shapes + context))


def pictures(out_dir, f):
    out_dir.mkdir(parents=True, exist_ok=True)
    for art in items.ITEMS:
        (out_dir / f"{art}.svg").write_text(picture(f, art))
