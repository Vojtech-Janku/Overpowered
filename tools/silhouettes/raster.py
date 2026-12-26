"""The owner's item pictures, bent to fit a figure.

An item is a cut-out in art/<item>.webp. The functions here lay it over the figure's 200 x 300
picture and return a "canvas": the whole picture as an array, {FINE} pixels to a unit, with nothing
but the item on it (colours multiplied by their alpha). Canvases are cut, stacked and at last
written as an <image> the avatar's layers carry inside them, since a picture shown with <img> may
not load another file.

Points on an item are pixels of its cut-out; points on a figure are units of the figure's picture.
"""
import base64
import io
import math
from functools import lru_cache
from pathlib import Path

import cv2
import numpy as np
from PIL import Image
from scipy import ndimage
from scipy.interpolate import PchipInterpolator, RBFInterpolator
from shapely.geometry import Polygon
from shapely.ops import unary_union

ART = Path(__file__).resolve().parent / "art"
W, H = 200, 300
OUT = 3.5   # pixels to a unit in the picture written: sharp on a phone's screen
FINE = 8    # pixels to a unit while working


# The figures' own black. The pictures are painted on a deeper black, which would look like holes in
# a figure, and in greys so dark that a small figure would lose them.
BLACK = np.array([0x0B, 0x0C, 0x12], np.float32) / 255
LIFT = 0.82


@lru_cache(None)
def art(name):
    """The cut-out of the item {name}: an array of red, green, blue and alpha, 0 to 1, the colours
    lifted to sit on the figures' black and multiplied by the alpha. Do not write into it."""
    a = np.array(Image.open(ART / f"{name}.webp").convert("RGBA")).astype(np.float32) / 255
    a[..., :3] = BLACK + (1 - BLACK) * a[..., :3] ** LIFT
    a[..., :3] *= a[..., 3:]
    return a


def empty():
    return np.zeros((H * FINE, W * FINE, 4), np.float32)


# ---------------------------------------------------------------- cutting an item apart
def region(shape, size, scale=1.0, soft=1.0):
    """{shape} as a mask of {size} (height, width), its edge {soft} pixels wide."""
    mask = np.zeros(size, np.uint8)
    for p in getattr(shape, "geoms", [shape]):
        if p.geom_type != "Polygon" or p.is_empty:
            continue
        part = np.zeros(size, np.uint8)
        cv2.fillPoly(part, [np.round(np.array(p.exterior.coords) * scale * 16).astype(np.int32)], 255, cv2.LINE_AA, 4)
        for hole in p.interiors:
            cv2.fillPoly(part, [np.round(np.array(hole.coords) * scale * 16).astype(np.int32)], 0, cv2.LINE_AA, 4)
        mask = np.maximum(mask, part)
    if soft > 1:
        mask = cv2.GaussianBlur(mask, (0, 0), soft / 2)
    return mask.astype(np.float32)[..., None] / 255


def piece(img, points, soft=2.0):
    """The part of a cut-out inside the polygon {points} (its pixels)."""
    shape = points if hasattr(points, "geom_type") else Polygon(points).buffer(0)
    return img * region(shape, img.shape[:2], 1.0, soft)


def without(img, points, soft=2.0):
    shape = points if hasattr(points, "geom_type") else Polygon(points).buffer(0)
    return img * (1 - region(shape, img.shape[:2], 1.0, soft))


def inside(canvas, shape, soft=0.3):
    """The part of a canvas inside {shape} (figure units), its edge {soft} units wide."""
    return canvas * region(shape, canvas.shape[:2], FINE, soft * FINE)


def outside(canvas, shape, soft=0.3):
    return canvas * (1 - region(shape, canvas.shape[:2], FINE, soft * FINE))


# ---------------------------------------------------------------- laying an item on the figure
def _remap(img, mx, my):
    # Shrinking an item a lot in one step would lose its thin lines: shrink the source first.
    step = np.median(np.abs(np.diff(mx, axis=1))[np.isfinite(np.diff(mx, axis=1))]) if mx.size else 1
    step = max(step, np.median(np.abs(np.diff(my, axis=0))))
    if step > 1.5:
        k = 1 / step
        img = cv2.resize(img, None, fx=k, fy=k, interpolation=cv2.INTER_AREA)
        mx, my = (mx + 0.5) * k - 0.5, (my + 0.5) * k - 0.5
    return np.clip(cv2.remap(img, mx.astype(np.float32), my.astype(np.float32), cv2.INTER_LINEAR,
                             borderMode=cv2.BORDER_CONSTANT, borderValue=0), 0, 1)


def place(img, at, to, scale, turn=0.0, flip=False, stretch=(1.0, 1.0)):
    """The cut-out moved as it is: its pixel {at} lands on the figure's point {to}, {scale} units to
    a pixel, turned {turn} degrees clockwise about it; {flip} mirrors it first, left to right, and
    {stretch} widens or lengthens it along its own axes."""
    r = math.radians(turn)
    c, s = math.cos(r), math.sin(r)
    sx, sy = scale * stretch[0] * (-1 if flip else 1), scale * stretch[1]
    m = np.array([[c * sx, -s * sy], [s * sx, c * sy]]) * FINE
    t = np.array([to[0] * FINE, to[1] * FINE]) - m @ np.array(at, float)
    inv = np.linalg.inv(m)
    ys, xs = np.mgrid[0:H * FINE, 0:W * FINE].astype(np.float32)
    dx, dy = xs - t[0], ys - t[1]
    size = min(abs(sx), abs(sy)) * FINE
    if size < 0.66:   # shrink the source first, so that its thin lines survive
        k = size
        img = cv2.resize(img, None, fx=k, fy=k, interpolation=cv2.INTER_AREA)
    else:
        k = 1.0
    mx = (inv[0, 0] * dx + inv[0, 1] * dy + 0.5) * k - 0.5
    my = (inv[1, 0] * dx + inv[1, 1] * dy + 0.5) * k - 0.5
    return np.clip(cv2.remap(img, mx.astype(np.float32), my.astype(np.float32), cv2.INTER_LINEAR,
                             borderMode=cv2.BORDER_CONSTANT, borderValue=0), 0, 1)


def bend(img, pairs, stiff=0.0):
    """The cut-out bent like a sheet of rubber (a thin-plate spline): each pair in {pairs} is a pixel
    of the item and the point of the figure it is pinned to. At least four, not all on one line.
    With {stiff} above 0 it bends less and meets the pins only nearly."""
    src = np.array([p[0] for p in pairs], float)
    dst = np.array([p[1] for p in pairs], float)
    f = RBFInterpolator(dst, src, kernel="thin_plate_spline", smoothing=stiff)
    step = 2.0
    gx, gy = np.meshgrid(np.arange(0, W + step, step), np.arange(0, H + step, step))
    grid = f(np.column_stack([gx.ravel(), gy.ravel()])).reshape(*gx.shape, 2).astype(np.float32)
    # Read the coarse grid at every fine pixel.
    ys, xs = np.mgrid[0:H * FINE, 0:W * FINE].astype(np.float32)
    ux, uy = (xs + 0.5) / FINE / step, (ys + 0.5) / FINE / step
    mx = cv2.remap(grid[..., 0], ux, uy, cv2.INTER_LINEAR, borderMode=cv2.BORDER_REPLICATE)
    my = cv2.remap(grid[..., 1], ux, uy, cv2.INTER_LINEAR, borderMode=cv2.BORDER_REPLICATE)
    return _remap(img, mx, my)


def along(line, n):
    """{n} points evenly spaced along the polyline {line}."""
    p = np.array(line, float)
    d = np.concatenate([[0], np.cumsum(np.hypot(*np.diff(p, axis=0).T))])
    t = np.linspace(0, d[-1], n)
    return np.column_stack([np.interp(t, d, p[:, 0]), np.interp(t, d, p[:, 1])])


def curve(points, n=30):
    """The points of a smooth line through {points}."""
    p = np.array(points, float)
    d = np.concatenate([[0], np.cumsum(np.hypot(*np.diff(p, axis=0).T))])
    t = np.linspace(0, d[-1], n)
    return np.column_stack([PchipInterpolator(d, p[:, k])(t) for k in (0, 1)])


def drape(img, lines, to, deep=1.0, rows=24, across=4):
    """The cut-out hung like cloth: its {lines}, polylines of its pixels from the top down, come to lie
    on the smooth lines {to} of the figure's picture. At least two, the cloth's left edge first; keep
    the outer ones just outside the art. With {deep} below 1 only that much of the cloth, from the
    top, is hung in the same place."""
    src = np.stack([along(line, 60)[np.linspace(0, 59 * deep, rows).astype(int)] for line in lines], 1)
    dst = np.stack([curve(line, rows) for line in to], 1) * FINE
    at = np.linspace(0, len(lines) - 1, (len(lines) - 1) * across + 1)
    k = np.minimum(at.astype(int), len(lines) - 2)
    u = (at - k)[None, :, None]
    src, dst = (a[:, k] * (1 - u) + a[:, k + 1] * u for a in (src, dst))
    mx = np.full((H * FINE, W * FINE), -10.0, np.float32)
    my = mx.copy()
    for r in range(rows - 1):
        for c in range(len(at) - 1):
            for tri in (((r, c), (r, c + 1), (r + 1, c)), ((r, c + 1), (r + 1, c + 1), (r + 1, c))):
                _fill(mx, my, np.array([dst[t] for t in tri]), np.array([src[t] for t in tri]))
    return _remap(img, mx, my)


def _fill(mx, my, d, s):
    """Writes into the maps where each pixel of the triangle {d} comes from in the triangle {s}."""
    x0, y0 = np.maximum(np.floor(d.min(0)).astype(int), 0)
    x1, y1 = np.minimum(np.ceil(d.max(0)).astype(int) + 1, (mx.shape[1], mx.shape[0]))
    if x0 >= x1 or y0 >= y1:
        return
    (ax, ay), (bx, by), (cx, cy) = d
    area = (bx - ax) * (cy - ay) - (cx - ax) * (by - ay)
    if abs(area) < 1e-6:
        return
    ys, xs = np.mgrid[y0:y1, x0:x1]
    b = ((xs - ax) * (cy - ay) - (cx - ax) * (ys - ay)) / area
    c = ((bx - ax) * (ys - ay) - (xs - ax) * (by - ay)) / area
    a = 1 - b - c
    hit = (a >= -1e-3) & (b >= -1e-3) & (c >= -1e-3)
    mx[y0:y1, x0:x1][hit] = (a * s[0, 0] + b * s[1, 0] + c * s[2, 0])[hit]
    my[y0:y1, x0:x1][hit] = (a * s[0, 1] + b * s[1, 1] + c * s[2, 1])[hit]


def turned(img, centre, radius, by):
    """The cut-out of a thing seen from the front, turned a little to the side: its middle line, at
    pixel {centre} across, moves by {by} of its {radius} (to the right when {by} is above 0) while
    its two edges stay. {by} at most 0.4."""
    h, w = img.shape[:2]
    x = np.arange(w, dtype=np.float32)
    u = (x - centre) / radius
    src = u.copy()
    # x = s + by * (1 - s^2) inside the radius, solved for s.
    inner = np.abs(u) < 1
    if abs(by) > 1e-3:
        src[inner] = (1 - np.sqrt(np.maximum(0, 1 - 4 * by * (u[inner] - by)))) / (2 * by)
    mx = np.repeat((src * radius + centre)[None], h, 0)
    my = np.repeat(np.arange(h, dtype=np.float32)[:, None], w, 1)
    return cv2.remap(img, mx.astype(np.float32), my, cv2.INTER_LINEAR, borderMode=cv2.BORDER_CONSTANT, borderValue=0)


# ---------------------------------------------------------------- stacking, writing
def stack(*canvases):
    """Canvases painted one over the other, the first the lowest."""
    out = canvases[0]
    for c in canvases[1:]:
        out = c + out * (1 - c[..., 3:])
    return out


def shade(canvas, k):
    """The canvas darker ({k} below 1) or lighter, its outline as it was."""
    out = canvas.copy()
    out[..., :3] = np.minimum(out[..., :3] * k, out[..., 3:])
    return out


def untrimmed(img, bright=0.3, wide=3):
    """A cut-out without its gold and other bright trimmings: the cloth beside them goes on over them."""
    trim = ndimage.binary_dilation(img[..., 1] > bright, iterations=wide) & (img[..., 3] > 0)
    near = ndimage.distance_transform_edt(trim | (img[..., 3] < 0.9), return_distances=False, return_indices=True)
    cloth = img[near[0], near[1]]
    return np.where(trim[..., None], cloth * img[..., 3:], img)


def spread(canvas, soft=1.2, dark=0.27):
    """The canvas's dark colours (its cloth, not its trimmings) carried on past its edges, over the whole
    picture, blurred by {soft} units."""
    small = cv2.resize(canvas, (W * 4, H * 4), interpolation=cv2.INTER_AREA)
    trim = ndimage.binary_dilation(small[..., 1] > dark, iterations=4)
    near = ndimage.distance_transform_edt((small[..., 3] < 0.95) | trim, return_distances=False, return_indices=True)
    out = cv2.GaussianBlur(small[near[0], near[1]], (0, 0), soft * 4)
    out[..., 3] = 1
    return cv2.resize(out, (canvas.shape[1], canvas.shape[0]), interpolation=cv2.INTER_LINEAR)


def shape_of(canvas, solid=0.45, least=0.8):
    """The outline of what is on the canvas, in figure units: where it is at least {solid} opaque."""
    a = cv2.resize(canvas[..., 3], (int(W * OUT), int(H * OUT)), interpolation=cv2.INTER_AREA)
    mask = cv2.copyMakeBorder((a > solid).astype(np.uint8), 1, 1, 1, 1, cv2.BORDER_CONSTANT)
    found, tree = cv2.findContours(mask, cv2.RETR_CCOMP, cv2.CHAIN_APPROX_NONE)
    solid_parts, holes = [], []
    for i, c in enumerate(found):
        if len(c) < 4:
            continue
        p = Polygon(((c[:, 0] - 0.5) / OUT).tolist()).buffer(0)
        if p.area > least:
            (solid_parts if tree[0][i][3] < 0 else holes).append(p)
    return unary_union(solid_parts).difference(unary_union(holes)).simplify(0.2).buffer(0) if solid_parts else Polygon()


def blank(canvas):
    return canvas is None or canvas[..., 3].max() < 0.02


def webp(pixels, quality=60, edge=40):
    """An array of colours multiplied by alpha as the bytes of a webp picture; {edge} is the quality of
    its alpha. The art is dark and flat: more quality doubles the size and cannot be seen."""
    a = pixels[..., 3:]
    rgb = np.where(a > 1e-3, pixels[..., :3] / np.maximum(a, 1e-3), 0)
    data = (np.clip(np.concatenate([rgb, a], 2), 0, 1) * 255).round().astype(np.uint8)
    out = io.BytesIO()
    Image.fromarray(data, "RGBA").save(out, "WEBP", quality=quality, alpha_quality=edge, method=6)
    return out.getvalue()


def image(canvas):
    """The canvas as an SVG <image> with the picture inside it, trimmed to what is on it."""
    if blank(canvas):
        return ""
    small = cv2.resize(canvas, (int(W * OUT), int(H * OUT)), interpolation=cv2.INTER_AREA)
    ys, xs = np.where(small[..., 3] > 0.012)
    x0, x1, y0, y1 = xs.min(), xs.max() + 1, ys.min(), ys.max() + 1
    data = base64.b64encode(webp(small[y0:y1, x0:x1])).decode()
    n = lambda v: f"{v:.4g}"
    return (f'<image x="{n(x0 / OUT)}" y="{n(y0 / OUT)}" width="{n((x1 - x0) / OUT)}" height="{n((y1 - y0) / OUT)}" '
            f'href="data:image/webp;base64,{data}"/>')
