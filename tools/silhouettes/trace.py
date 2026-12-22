"""Traces the owner's sheet of silhouettes (sheet.webp) into the app's fifteen figures.

Each figure is cut from the sheet by its box, its ground shadow left out, traced with potrace
(which must be installed: apt-get install potrace) and fitted into the avatar's 200 x 300 picture,
standing on the ground line. The outlines are written as static/img/silhouettes/<class>-<n>.svg,
which the silhouette picker shows and poses.py reads back to fit the items to.
"""
import json
import subprocess
import tempfile
from pathlib import Path

import numpy as np
from PIL import Image
from shapely import affinity
from shapely.geometry import Polygon, shape

from figure import GROUND
from render import fill_path, wrap

HERE = Path(__file__).resolve().parent
SHEET = HERE / "sheet.webp"
UP = 4  # traced at four times the sheet's size, for smooth curves

# Each figure's box on the sheet: left, top, right, bottom, in the sheet's pixels.
BOXES = {
    "fighter-1": (150, 20, 425, 332), "fighter-2": (440, 55, 685, 332), "fighter-3": (715, 25, 925, 332),
    "fighter-4": (982, 22, 1218, 332), "fighter-5": (1228, 80, 1508, 330),
    "sorcerer-1": (208, 365, 440, 666), "sorcerer-2": (466, 356, 694, 672), "sorcerer-3": (732, 351, 980, 671),
    "sorcerer-4": (979, 366, 1226, 671), "sorcerer-5": (1255, 342, 1494, 669),
    "bard-1": (183, 686, 385, 998), "bard-2": (475, 684, 678, 999), "bard-3": (749, 691, 955, 1001),
    "bard-4": (968, 730, 1250, 1001), "bard-5": (1271, 696, 1501, 1000),
}
# Parts of a box that belong to the sheet's labels, not the figure.
LABELS = {"fighter-1": (150, 20, 178, 240)}


def gray():
    im = Image.open(SHEET).convert("RGBA")
    white = Image.new("RGBA", im.size, (255, 255, 255, 255))
    white.alpha_composite(im)
    return white.convert("L")


def trace(sheet, name):
    """The figure's outline in the sheet's pixels, measured from its box, and its ground line."""
    x0, y0, x1, y1 = BOXES[name]
    px = np.asarray(sheet.crop(BOXES[name])).astype(int)
    if name in LABELS:
        lx0, ly0, lx1, ly1 = LABELS[name]
        px[ly0 - y0:ly1 - y0, lx0 - x0:lx1 - x0] = 255
    # The ground shadow is a thin dark smear under the feet: the ground is set just above its
    # darkest row, and the rows just above that are read with a darker threshold, so the shadow's
    # paler rim does not stick to the soles.
    darkest = [i for i, n in enumerate((px < 60).sum(axis=1)) if n >= 3][-1]
    ground = darkest - 4
    big = np.asarray(Image.fromarray(px.astype("uint8")).resize((px.shape[1] * UP, px.shape[0] * UP), Image.LANCZOS))
    rows = np.arange(big.shape[0])[:, None] / UP
    ink = (big < np.where(rows < ground - 3, 128, 60)) & (rows < ground)
    with tempfile.TemporaryDirectory() as tmp:
        pbm, out = Path(tmp) / "in.pbm", Path(tmp) / "out.json"
        Image.fromarray(np.where(ink, 0, 255).astype("uint8")).convert("1").save(pbm)
        subprocess.run(["potrace", "-b", "geojson", "-t", "30", "-a", "1.0", "-O", "0.2", "-o", str(out), str(pbm)],
                       check=True)
        features = json.loads(out.read_text())["features"]
    # potrace counts y upwards; its shapes nest, each one inside the one before is a hole.
    pieces = sorted((affinity.translate(affinity.scale(shape(f["geometry"]), 1 / UP, -1 / UP, origin=(0, 0)),
                                        0, big.shape[0] / UP).buffer(0) for f in features), key=lambda p: -p.area)
    result = Polygon()
    for p in pieces:
        result = result.symmetric_difference(p)
    return result.buffer(0), ground


def fit(outline, ground, width=194.0, height=282.0):
    """The outline as large as the picture allows, centred, its feet on the ground line."""
    minx, miny, maxx, maxy = outline.bounds
    k = min(width / (maxx - minx), height / (ground - miny))
    g = affinity.translate(outline, -(minx + maxx) / 2, -ground)
    g = affinity.scale(g, k, k, origin=(0, 0))
    return affinity.translate(g, 100, GROUND).simplify(0.05)


def main():
    out = HERE.parents[1] / "src/main/resources/static/img/silhouettes"
    sheet = gray()
    for old in out.glob("*.svg"):
        old.unlink()
    for name in BOXES:
        outline, ground = trace(sheet, name)
        (out / f"{name}.svg").write_text(wrap(fill_path(fit(outline, ground), hole=1.0)))


if __name__ == "__main__":
    main()
