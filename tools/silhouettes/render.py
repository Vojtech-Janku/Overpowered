"""Writing shapes as SVG: filled outlines, thin inner lines and coloured accents."""
from shapely.geometry import LineString, Polygon

FILL = "#0b0c12"
LINE = "#2c3141"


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


def fill_path(geom, color=FILL, hole=40.0):
    d = poly_path(geom, hole)
    return f'<path fill="{color}" d="{d}"/>' if d else ""


def lines_path(geom):
    d = line_path(geom)
    if not d:
        return ""
    return (f'<path fill="none" stroke="{LINE}" stroke-width="0.7" stroke-linecap="round" '
            f'stroke-linejoin="round" d="{d}"/>')


def accent(kind, c, r):
    """A touch of colour: a glowing shape, a coloured ring or line, or a smouldering ember."""
    if kind == "glow":
        color, opacity = r
        return f'<path fill="{color}" fill-opacity="{opacity}" d="{poly_path(c)}"/>'
    if kind == "ring":
        return f'<path fill="none" stroke="{r}" stroke-opacity="0.6" stroke-width="0.8" d="{poly_path(c)}"/>'
    if kind == "orb":
        return (f'<circle cx="{fmt(c[0])}" cy="{fmt(c[1])}" r="{fmt(r - 1.2)}" fill="none" '
                f'stroke="#8d6bff" stroke-opacity="0.55" stroke-width="0.8"/>')
    if kind == "stroke":
        color, width, opacity = r
        d = line_path(c)
        return (f'<path fill="none" stroke="{color}" stroke-opacity="{opacity}" stroke-width="{width}" '
                f'stroke-linecap="round" stroke-linejoin="round" d="{d}"/>') if d else ""
    if kind == "ember":
        # Glows and fades, each one a little after the one before.
        pulse = (f'<animate attributeName="fill-opacity" values="0.1;0.9;0.1" dur="2.4s" begin="-{fmt(r * 0.6)}s" '
                 f'repeatCount="indefinite"/>')
        return (f'<path fill="#ff8a3a" fill-opacity="0.5" d="{poly_path(c.buffer(1.6))}">{pulse}</path>'
                f'<path fill="#ffd27a" fill-opacity="0.5" d="{poly_path(c)}">{pulse}</path>')
    raise ValueError(kind)


def content(fill, lines, accents, hole=40.0):
    """A layer: the black shape, its thin inner lines, and its accents on top."""
    return fill_path(fill, hole=hole) + lines_path(lines) + "".join(accent(*a) for a in accents)


def wrap(body, view="0 0 200 300"):
    return f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="{view}">' + body + "</svg>\n"


def svg(fig, with_weapon=True):
    return wrap(content(fig.silhouette(with_weapon), fig.detail(with_weapon), fig.accents if with_weapon else []))
