"""Draws the twelve class silhouettes and writes them as SVG.

Not part of the app: the SVGs it writes are committed in src/main/resources/static/img/silhouettes/.
To change a pose, edit its function in poses.py and run, from the repository root:

    python3 -m venv /tmp/silhouettes-venv
    /tmp/silhouettes-venv/bin/pip install shapely==2.2.0 numpy==2.5.5
    /tmp/silhouettes-venv/bin/python tools/silhouettes/generate.py /tmp/figures

It writes <class>-<n>.svg for every pose, sheet.html to look at them side by side, and torso.json,
the box on each figure's chest where the aura's cracks are drawn. Copy the SVGs into the
silhouettes folder and the boxes into TORSO in static/js/avatar.js. With these versions (shapely
2.2.0 on GEOS 3.14.1, Python 3.13) it writes the committed files byte for byte.

The files: geo.py (vectors and curves), figure.py (a figure's parts and how they are joined),
kit.py (body parts with muscled contours), wear.py (armour, cloth, hats, weapons), poses.py.
"""
import json
import sys
from pathlib import Path

from shapely.geometry import LineString, Polygon

from poses import POSES

FILL = "#0b0c12"
LINE = "#2c3141"


def fmt(x):
    s = f"{x:.1f}"
    return s[:-2] if s.endswith(".0") else s


def poly_path(geom):
    geom = geom.simplify(0.12)
    polys = [geom] if isinstance(geom, Polygon) else [g for g in getattr(geom, "geoms", []) if isinstance(g, Polygon)]
    out = []
    for p in polys:
        # Small holes are gaps where two parts nearly meet, not holes in the figure.
        for ring in [p.exterior, *[r for r in p.interiors if Polygon(r).area > 40]]:
            pts = list(ring.coords)[:-1]
            out.append("M" + " ".join(f"{fmt(x)} {fmt(y)}" for x, y in pts) + "Z")
    return "".join(out)


def line_path(geom):
    lines = []

    def walk(g):
        if isinstance(g, LineString):
            if g.length > 1.2:
                lines.append(g)
        elif hasattr(g, "geoms"):
            for x in g.geoms:
                walk(x)

    walk(geom)
    out = []
    for ln in lines:
        pts = list(ln.simplify(0.1).coords)
        out.append("M" + " ".join(f"{fmt(x)} {fmt(y)}" for x, y in pts))
    return "".join(out)


def svg(fig, with_weapon=True):
    sil = fig.silhouette(with_weapon)
    det = fig.detail(with_weapon)
    parts = [f'<path fill="{FILL}" d="{poly_path(sil)}"/>']
    d = line_path(det)
    if d:
        parts.append(f'<path fill="none" stroke="{LINE}" stroke-width="0.7" stroke-linecap="round" '
                     f'stroke-linejoin="round" d="{d}"/>')
    for kind, c, r in fig.accents if with_weapon else []:
        if kind == "glow":
            color, opacity = r
            parts.append(f'<path fill="{color}" fill-opacity="{opacity}" d="{poly_path(c)}"/>')
        elif kind == "ring":
            parts.append(f'<path fill="none" stroke="{r}" stroke-opacity="0.6" stroke-width="0.8" d="{poly_path(c)}"/>')
        elif kind == "orb":
            parts.append(f'<circle cx="{fmt(c[0])}" cy="{fmt(c[1])}" r="{fmt(r - 1.2)}" fill="none" '
                         f'stroke="#8d6bff" stroke-opacity="0.55" stroke-width="0.8"/>')
    return ('<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 200 300">' + "".join(parts) + "</svg>\n")


def torso_box(fig):
    """The box for the cracks: across the chest between the shoulders, down to above the hips."""
    if hasattr(fig, "torso_box"):
        return fig.torso_box
    j = fig.j
    left, right = min(j["ls"][0], j["rs"][0]), max(j["ls"][0], j["rs"][0])
    top = min(j["ls"][1], j["rs"][1])
    hips = (j["lh"][1] + j["rh"][1]) / 2
    span = right - left
    return dict(x=round(left + span * 0.15), y=round(top + 2), w=round(span * 0.7), h=round((hips - top) * 0.7))


def main(out_dir):
    out = Path(out_dir)
    out.mkdir(parents=True, exist_ok=True)
    cells = []
    boxes = {}
    for cls, fns in POSES.items():
        for i, fn in enumerate(fns, 1):
            fig = fn()
            name = f"{cls}-{i}"
            (out / f"{name}.svg").write_text(svg(fig))
            boxes[name] = torso_box(fig)
            cells.append(f'<figure><img src="{name}.svg"><figcaption>{name}</figcaption></figure>')
    (out / "sheet.html").write_text(
        "<!doctype html><style>body{margin:0;background:#15131c;display:grid;grid-template-columns:repeat(4,200px);"
        "gap:6px;padding:8px}figure{margin:0;background:radial-gradient(ellipse 60% 55% at 50% 55%,#3a3248,#17151d);"
        "border-radius:6px}img{width:200px;height:300px;display:block;filter:drop-shadow(0 0 3px rgba(255,170,90,.55))"
        " drop-shadow(0 0 10px rgba(255,120,40,.25))}figcaption{color:#888;font:11px sans-serif;text-align:center;"
        "padding:2px}</style>" + "".join(cells))
    (out / "torso.json").write_text(json.dumps(boxes, indent=1) + "\n")


if __name__ == "__main__":
    main(sys.argv[1] if len(sys.argv) > 1 else "out")
