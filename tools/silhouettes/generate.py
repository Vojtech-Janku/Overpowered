"""Fits the owner's item pictures to the fifteen traced figures: the avatar's layers and the Agora's
pictures.

Not part of the app: it writes files the app serves, which are committed. The figures come from the
owner's pictures, which trace.py traced into static/img/silhouettes; the items are the owner's
pictures too, cut out in art/. To change how an item sits on a figure, edit the item's module in
worn/ or the figure's joints in poses.py, look at it with check.py, and run from the repository root:

    python3 -m venv /tmp/silhouettes-venv
    /tmp/silhouettes-venv/bin/pip install shapely==2.2.0 numpy==2.5.5 pillow==13.0.0 scipy==1.18.1 \\
        opencv-python-headless==5.1.0.95
    /tmp/silhouettes-venv/bin/python tools/silhouettes/generate.py

It writes, in place under src/main/resources:
- avatar/<class>-<n>.json, each figure in layers with every item fitted to it (layers.py), which
  AvatarArt stacks into the picture of a dressed avatar;
- static/img/items/<item>.webp, each item's picture for the Agora (pictures.py).

The files: trace.py (the pictures into outlines), poses.py (each figure's joints), figure.py, geo.py
(vectors), raster.py (bending a picture to a figure), worn/ (how each item is worn),
layers.py (the avatar in layers), pictures.py, render.py (SVG), check.py (sheets to look at).
"""
from concurrent.futures import ProcessPoolExecutor
from pathlib import Path

import layers
import pictures
from poses import NAMES, figure

RESOURCES = Path(__file__).resolve().parents[2] / "src/main/resources"


def dress(name):
    """Writes the layers of the figure {name} and returns the size of the file."""
    path = RESOURCES / "avatar" / f"{name}.json"
    layers.write(path, figure(name))
    return path.stat().st_size


if __name__ == "__main__":
    pictures.write(RESOURCES / "static/img/items", [*layers.SLOT_OF, layers.ELEMENT])
    with ProcessPoolExecutor() as pool:
        for name, size in zip(NAMES, pool.map(dress, NAMES)):
            print(f"{name}: {size // 1024} kB")
