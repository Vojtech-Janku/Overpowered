"""Writing shapes as SVG."""
from shapely.geometry import Polygon

FILL = "#0b0c12"


def fmt(x):
    s = f"{x:.1f}"
    return s[:-2] if s.endswith(".0") else s


def poly_path(geom, hole=40.0):
    """{hole}: the smallest hole kept; smaller ones are gaps where two drawn parts nearly meet. The
    traced figures keep theirs, down to the gap between an arm and the body."""
    geom = geom.simplify(0.12)
    polys = [geom] if isinstance(geom, Polygon) else [g for g in getattr(geom, "geoms", []) if isinstance(g, Polygon)]
    out = []
    for p in polys:
        for ring in [p.exterior, *[r for r in p.interiors if Polygon(r).area > hole]]:
            pts = list(ring.coords)[:-1]
            out.append("M" + " ".join(f"{fmt(x)} {fmt(y)}" for x, y in pts) + "Z")
    return "".join(out)


def fill_path(geom, color=FILL, hole=40.0):
    d = poly_path(geom, hole)
    return f'<path fill="{color}" d="{d}"/>' if d else ""


def wrap(body, view="0 0 200 300"):
    return f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="{view}">' + body + "</svg>\n"
