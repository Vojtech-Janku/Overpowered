"""A sheet to look at: some items on some figures, as the app shows them.

    python tools/silhouettes/check.py sheet.html --items gold-trim-plate,wolf-pelt --poses fighter
    python tools/silhouettes/check.py sheet.html --poses bard-1 --wear ice-scythe,deep-hood --wear hip-drum

{--poses} are names or the beginnings of names. A row is a figure, and a column one item of
{--items} (one alone in each column) or one whole outfit, a {--wear}. {--bare} adds the bare figure.
"""
import argparse
from concurrent.futures import ProcessPoolExecutor

import layers
from poses import NAMES, figure

STYLE = """body{margin:0;background:#15131c;display:grid;gap:4px;font:11px sans-serif;color:#aaa}
figure{margin:0;position:relative;background:radial-gradient(ellipse 60% 55% at 50% 55%,#4a4160,#17151d)}
img{display:block;filter:drop-shadow(0 0 2px rgba(255,170,90,.5))}
figcaption{position:absolute;left:4px;top:3px}"""


def row(job):
    name, outfits = job
    only = {art for o in outfits for art in o}
    pose = layers.pose_layers(figure(name), only)
    return [(name, o, layers.compose(pose, o)) for o in outfits]


def main():
    p = argparse.ArgumentParser()
    p.add_argument("out")
    p.add_argument("--items", default="")
    p.add_argument("--wear", action="append", default=[])
    p.add_argument("--poses", default="")
    p.add_argument("--bare", action="store_true")
    p.add_argument("--height", type=int, default=450)
    a = p.parse_args()
    outfits = ([[]] if a.bare else []) + [[i] for i in a.items.split(",") if i] + [w.split(",") for w in a.wear]
    names = [n for n in NAMES if any(n.startswith(x) for x in a.poses.split(","))]
    w = a.height * 224 // 348
    with ProcessPoolExecutor(2) as pool:
        rows = list(pool.map(row, [(n, outfits) for n in names]))
    cells = []
    for r in rows:
        for name, o, svg in r:
            svg = svg.replace("<svg ", f'<svg width="{w}" height="{a.height}" ', 1)
            cells.append(f'<figure style="width:{w}px">{svg}<figcaption>{name} {" ".join(o)}</figcaption></figure>')
    with open(a.out, "w") as out:
        out.write(f'<!doctype html><meta charset="utf-8"><style>{STYLE}body{{grid-template-columns:repeat({len(outfits)},{w}px)}}'
                  f'svg{{display:block;filter:drop-shadow(0 0 2px rgba(255,170,90,.6))}}</style>' + "".join(cells))


if __name__ == "__main__":
    main()
