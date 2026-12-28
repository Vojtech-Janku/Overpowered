"""Traces the owner's sheet of silhouettes (sheet.webp) into the app's fifteen figures.

Each figure is cut from the sheet by its box, its ground shadow left out, traced with potrace
(which must be installed: apt-get install potrace) and fitted into the avatar's 200 x 300 picture,
standing on the ground line. The outlines are written as static/img/silhouettes/<class>-<n>.svg,
which the silhouette picker shows and poses.py reads back to fit the items to.

Fighter 4 has a picture of his own (knight.webp), which the owner gave later: black, with a thin pale
line round him. Bard 5 holds an instrument on the sheet, which is cut out of her hand.
"""
import json
import subprocess
import tempfile
from pathlib import Path

import numpy as np
from PIL import Image
from scipy import ndimage
from shapely import affinity, contains_xy, transform
from shapely.geometry import Polygon, shape

from figure import GROUND
from render import fill_path, wrap

HERE = Path(__file__).resolve().parent
SHEET = HERE / "sheet.webp"
# Fighter 4's picture: its ground line, his height in the avatar's picture, and a box round his hair, whose
# strands are drawn in pale lines too.
KNIGHT, KNIGHT_GROUND, KNIGHT_HEIGHT = HERE / "knight.webp", 534, 262
KNIGHT_HAIR = (170, 35, 250, 78)
# In the avatar's picture: his sword arm and the sword, the height of the hilt, and the blade once it is moved.
ARM = Polygon([(0, 80), (70, 80), (70, 109), (66, 112), (57, 130), (56, 150), (40, 200), (25, 292), (0, 292)])
HILT = 134
BLADE = Polygon([(0, 162), (56, 162), (40, 205), (25, 292), (0, 292)])
# Bard 5: the area her instrument is in, and her hand, closed where the instrument was.
INSTRUMENT = Polygon([(5, 58), (50, 58), (50, 78), (39, 79.3), (34, 84), (34, 88), (37, 93), (39.6, 94.2), (42, 97),
                      (43, 101), (43, 113), (5, 113)])
FIST = Polygon([(41.6, 82.4), (39.9, 80), (37.6, 78.7), (34.6, 78.3), (31.8, 78.9), (29.9, 80.1), (29.9, 82),
                (28.6, 83.5), (29, 85.3), (28.4, 87), (29.5, 88.7), (29.6, 90.3), (31.4, 91.8), (34.4, 92.6),
                (37.2, 92.8), (40, 93.4), (44, 90)])
UP = 4  # traced at four times the sheet's size, for smooth curves

# Each figure's box on the sheet: left, top, right, bottom, in the sheet's pixels.
BOXES = {
    "fighter-1": (150, 20, 425, 332), "fighter-2": (440, 55, 685, 332), "fighter-3": (715, 25, 925, 332),
    "fighter-5": (1228, 80, 1508, 330),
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
    return potrace((big < np.where(rows < ground - 3, 128, 60)) & (rows < ground)), ground


def knight():
    """Fighter 4's outline in his picture's pixels, and its ground line: the black inside the pale line
    and half of that line, with the strands of his hair."""
    px = np.asarray(Image.open(KNIGHT).convert("RGBA"))
    px = Image.fromarray(np.where(px[..., 3] > 128, px[..., :3].max(axis=2), 255).astype("uint8"))
    big = np.asarray(px.resize((px.width * UP, px.height * UP), Image.LANCZOS))
    black = big < 7
    black[(KNIGHT_GROUND - 1) * UP:] = False
    spots, _ = ndimage.label(black)
    inside = ndimage.distance_transform_edt(spots != np.bincount(spots[black]).argmax()) / UP
    x0, y0, x1, y1 = (n * UP for n in KNIGHT_HAIR)
    hair = np.zeros_like(black)
    hair[y0:y1, x0:x1] = big[y0:y1, x0:x1] > 22
    ink = (inside < 1.3) | (hair & (inside < 5))
    gaps = ndimage.binary_fill_holes(ink) & ~ink
    # Nicks where two of the pale lines meet are closed, and the edge is smoothed.
    ink = ndimage.distance_transform_edt(~ink) < 1.4 * UP
    ink = (ndimage.distance_transform_edt(ink) > 1.4 * UP) & ~ndimage.binary_opening(gaps, iterations=2)
    ink = ndimage.gaussian_filter(ink.astype(float), 1.6) > 0.5
    ink[KNIGHT_GROUND * UP:] = False
    return potrace(ink), KNIGHT_GROUND


def potrace(ink):
    """The outline of the black in a picture {UP} times too large."""
    with tempfile.TemporaryDirectory() as tmp:
        pbm, out = Path(tmp) / "in.pbm", Path(tmp) / "out.json"
        Image.fromarray(np.where(ink, 0, 255).astype("uint8")).convert("1").save(pbm)
        subprocess.run(["potrace", "-b", "geojson", "-t", "30", "-a", "1.0", "-O", "0.2", "-o", str(out), str(pbm)],
                       check=True)
        features = json.loads(out.read_text())["features"]
    # potrace counts y upwards; its shapes nest, each one inside the one before is a hole.
    pieces = sorted((affinity.translate(affinity.scale(shape(f["geometry"]), 1 / UP, -1 / UP, origin=(0, 0)),
                                        0, ink.shape[0] / UP).buffer(0) for f in features), key=lambda p: -p.area)
    result = Polygon()
    for p in pieces:
        result = result.symmetric_difference(p)
    return result.buffer(0)


def fit(outline, ground, width=194.0, height=282.0):
    """The outline as large as the picture allows, centred, its feet on the ground line."""
    minx, miny, maxx, maxy = outline.bounds
    k = min(width / (maxx - minx), height / (ground - miny))
    g = affinity.translate(outline, -(minx + maxx) / 2, -ground)
    g = affinity.scale(g, k, k, origin=(0, 0))
    return affinity.translate(g, 100, GROUND).simplify(0.05)


def mended(outline, by=10.0):
    """Fighter 4 with his sword arm as long as his other one, which it is not in the picture: the arm is
    drawn out from the shoulder down, so that the hand and the hilt lie {by} lower, and the blade is as
    much shorter. The blade's edges are made straight."""
    def drawn_out(points):
        x, y = points.T
        t = np.clip((y - 84) / (HILT - 84), 0, 1)
        down = np.where(y < HILT, t * t * (3 - 2 * t), np.clip((GROUND - y) / (GROUND - HILT), 0, 1))
        return np.column_stack([x, y + by * down * np.clip((68 - x) / 7, 0, 1) * contains_xy(ARM, x, y)])
    outline = transform(outline.segmentize(0.8), drawn_out).buffer(0)
    blade = outline.intersection(BLADE)
    whole = outline.difference(BLADE).union(blade.simplify(0.7))
    return whole.buffer(0.2, join_style="mitre").buffer(-0.2, join_style="mitre").simplify(0.05)   # no seam


def empty_handed(outline):
    """Bard 5 without her instrument."""
    return outline.difference(INSTRUMENT).union(FIST.buffer(0.5).buffer(-1).buffer(0.5)).simplify(0.05)


def main():
    out = HERE.parents[1] / "src/main/resources/static/img/silhouettes"
    sheet = gray()
    for old in out.glob("*.svg"):
        old.unlink()
    figures = {name: fit(*trace(sheet, name)) for name in BOXES}
    figures["fighter-4"] = mended(fit(*knight(), height=KNIGHT_HEIGHT))
    figures["bard-5"] = empty_handed(figures["bard-5"])
    for name, figure in figures.items():
        (out / f"{name}.svg").write_text(wrap(fill_path(figure, hole=1.0)))


if __name__ == "__main__":
    main()
