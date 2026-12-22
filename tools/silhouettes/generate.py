"""Fits the items to the fifteen traced figures: the avatar's layers and the Agora's pictures.

Not part of the app: it writes files the app serves, which are committed. The figures come from
the owner's sheet: trace.py traces them into static/img/silhouettes once. To change where an item
sits on a figure, edit the figure's joints in poses.py or the item in items.py, and run from the
repository root:

    python3 -m venv /tmp/silhouettes-venv
    /tmp/silhouettes-venv/bin/pip install shapely==2.2.0 numpy==2.5.5 pillow==13.0.0
    /tmp/silhouettes-venv/bin/python tools/silhouettes/generate.py /tmp/figures

It writes, in place under src/main/resources:
- avatar/<class>-<n>.json, each figure in layers with every item fitted to it (layers.py), which
  AvatarArt stacks into the picture of a dressed avatar;
- static/img/items/<item>.svg, each item's picture for the Agora.
And into the folder it is given: dressed.html (every figure in a few outfits), items.html (the
pictures), and torso.json, the box on each figure's chest where the cracks are drawn: copy it into
TORSO in static/js/avatar.js when a figure's joints change.

The files: trace.py (the sheet into outlines), poses.py (each figure's joints), figure.py,
geo.py (vectors and curves), items.py (the Agora's items, drawn to fit any figure), layers.py (the
avatar in layers, and the item pictures), render.py (SVG).
"""
import json
import sys
from pathlib import Path

import layers
from poses import NAMES, figure


def torso_box(fig):
    """The box for the cracks: across the chest between the shoulders, down to above the hips."""
    j = fig.j
    left, right = min(j["ls"][0], j["rs"][0]), max(j["ls"][0], j["rs"][0])
    top = min(j["ls"][1], j["rs"][1])
    hips = (j["lh"][1] + j["rh"][1]) / 2
    span = right - left
    return dict(x=round(left + span * 0.15), y=round(top + 2), w=round(span * 0.7), h=round((hips - top) * 0.7))


# Outfits for the check sheet: each pose dressed in each, to see every item fit every pose.
OUTFITS = [
    [],
    ["dark-iron-greatsword", "horned-helmet", "gold-trim-plate", "crimson-cloak"],
    ["broken-sword", "beast-skull-helmet", "obsidian-armour", "slit-tower-shield", "element-weapon"],
    ["orbiting-stones-staff", "faceless-mask", "star-robes", "potion-belt", "glowing-runes"],
    ["ice-scythe", "deep-hood", "silver-scale-armour", "feather-cloak", "chained-spellbook", "glowing-eyes"],
    ["lute-of-light", "silver-circlet", "wolf-pelt", "torn-cloak", "hip-drum", "sunburst-shield"],
    ["iron-spike-crown", "beast-bone-armour", "skull-tower-shield", "scroll-satchel", "smouldering-steps"],
    ["lantern-pole", "spiked-buckler", "white-kite-shield", "drifting-sparks"],
]


def sheet(cells, columns):
    return ("<!doctype html><style>body{margin:0;background:#15131c;display:grid;"
            f"grid-template-columns:repeat({columns},200px);"
            "gap:6px;padding:8px}figure{margin:0;background:radial-gradient(ellipse 60% 55% at 50% 55%,#3a3248,#17151d);"
            "border-radius:6px}img{width:200px;height:300px;display:block;filter:drop-shadow(0 0 3px rgba(255,170,90,.55))"
            " drop-shadow(0 0 10px rgba(255,120,40,.25))}figcaption{color:#888;font:11px sans-serif;text-align:center;"
            "padding:2px}</style>" + "".join(cells))


def main(out_dir):
    """Writes the app's files in place and, into {out_dir}, the sheets to look at them."""
    out = Path(out_dir)
    out.mkdir(parents=True, exist_ok=True)
    root = Path(__file__).resolve().parents[2] / "src/main/resources"
    boxes, posed = {}, []
    for name in NAMES:
        cls, n = name.rsplit("-", 1)
        fig = figure(name)
        boxes[name] = torso_box(fig)
        posed.append((cls, int(n), fig))
    (out / "torso.json").write_text(json.dumps(boxes, indent=1) + "\n")

    # The avatar in layers, and the Agora's pictures, drawn on the sorcerer in the high collar.
    all_layers = layers.write(root / "avatar", posed)
    layers.pictures(root / "static/img/items", figure("sorcerer-2"))
    dressed = out / "dressed"
    dressed.mkdir(exist_ok=True)
    cells = []
    for name, pose_layers in all_layers.items():
        for k, wear in enumerate(OUTFITS):
            (dressed / f"{name}-{k}.svg").write_text(layers.compose(pose_layers, wear))
            cells.append(f'<figure><img src="dressed/{name}-{k}.svg"><figcaption>{name} {k}</figcaption></figure>')
    (out / "dressed.html").write_text(sheet(cells, len(OUTFITS)))
    pics = [f'<figure><img style="width:100px;height:100px" src="{(root / "static/img/items").as_uri()}/{art}.svg">'
            f'<figcaption>{art}</figcaption></figure>' for art in layers.items.ITEMS]
    (out / "items.html").write_text(sheet(pics, 5).replace("200px", "110px"))


if __name__ == "__main__":
    main(sys.argv[1] if len(sys.argv) > 1 else "out")
