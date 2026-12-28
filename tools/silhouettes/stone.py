"""The stone a petrified player is made of: one picture of rough, cracked rock.

Not part of the app: it writes src/main/resources/avatar/stone.webp, which is committed. AvatarArt
cuts every statue out of it, each figure from another place, so the picture meets itself at its
edges. Run it with the Python of generate.py:

    /tmp/silhouettes-venv/bin/python tools/silhouettes/stone.py
"""
from pathlib import Path

import cv2
import numpy as np
from PIL import Image

W, H = 240, 360     # in units of the figure's picture; AvatarArt has the same numbers
OUT = 3             # pixels to a unit in the picture written
S = OUT * 2         # and while working
LIGHT = np.array([-0.56, -0.60, 0.57])
RANDOM = np.random.default_rng(7)


def wrapped(a, sigma):
    """A soft blur that goes on over the edges."""
    n = int(sigma * 3) + 1
    return cv2.GaussianBlur(np.pad(a, n, "wrap"), (0, 0), sigma)[n:-n, n:-n]


def noise(across, down):
    """Smooth noise about 0, its spots {across} by {down} units large."""
    small = RANDOM.standard_normal((round(H / down), round(W / across))).astype(np.float32)
    pad = 4
    big = cv2.resize(np.pad(small, pad, "wrap"), None, fx=W * S / small.shape[1], fy=H * S / small.shape[0],
                     interpolation=cv2.INTER_CUBIC)
    x, y = round(pad * W * S / small.shape[1]), round(pad * H * S / small.shape[0])
    return big[y:y + H * S, x:x + W * S]


def fractal(across, down, octaves, fall=0.55):
    return sum(noise(across / 2 ** i, down / 2 ** i) * fall ** i for i in range(octaves))


def crack(x, y, angle, length, width, lines):
    """A crack wanders from (x, y), splitting as it goes and growing thin; its pieces go to {lines}."""
    left = length
    while left > 0:
        step = RANDOM.uniform(1.0, 5.5)
        angle += RANDOM.normal(0, 0.10)
        turn = angle + RANDOM.normal(0, 0.48)      # jagged, but it keeps its way
        nx, ny = x + step * np.cos(turn), y + step * np.sin(turn)
        thick = width * (0.25 + 0.75 * left / length) * RANDOM.uniform(0.7, 1.25)
        lines.append((x, y, nx, ny, thick))
        x, y, left = nx, ny, left - step
        if RANDOM.random() < 0.10 and left > 8:
            crack(x, y, angle + RANDOM.choice([-1, 1]) * RANDOM.uniform(0.5, 1.1), left * RANDOM.uniform(0.3, 0.8), thick * 0.75, lines)


def drawn(lines, widen=1.0, add=0.0):
    out = np.zeros((H * S, W * S), np.uint8)
    for x, y, nx, ny, thick in lines:
        for dx in (-W, 0, W):
            for dy in (-H, 0, H):
                a = (round((x + dx) * S * 16), round((y + dy) * S * 16))
                b = (round((nx + dx) * S * 16), round((ny + dy) * S * 16))
                cv2.line(out, a, b, 255, max(1, round((thick * widen + add) * S)), cv2.LINE_AA, 4)
    return out.astype(np.float32) / 255


def surface():
    """The rock: its height in units, and how deep its cracks are, 0 to 1."""
    lumps = fractal(24, 17, 3)                                    # big swellings, wider than high
    ledges = -np.abs(fractal(17, 10, 4))                           # hollows with ridges between them
    chips = np.minimum(fractal(7, 5, 4, 0.6) - 0.55, 0) * -1      # flat places where a flake came off
    pits = np.minimum(fractal(1.9, 1.6, 2, 0.6) + 1.15, 0)
    grain = fractal(0.8, 0.8, 3, 0.75)
    height = 1.15 * lumps + 1.15 * ledges - 0.45 * np.minimum(chips, 1.2) + 0.50 * pits + 0.05 * grain

    big, hair = [], []
    for i in range(22):
        crack(RANDOM.uniform(0, W), H * (i + RANDOM.random()) / 22, RANDOM.uniform(0, 2 * np.pi), RANDOM.uniform(40, 120),
              RANDOM.uniform(0.45, 0.95), big)
    for i in range(46):
        crack(RANDOM.uniform(0, W), H * (i + RANDOM.random()) / 46, RANDOM.uniform(0, 2 * np.pi), RANDOM.uniform(8, 38),
              RANDOM.uniform(0.18, 0.32), hair)
    deep = np.maximum(wrapped(drawn(big), 0.10 * S), 0.75 * wrapped(drawn(hair), 0.06 * S))
    # The rock crumbles beside a wide crack.
    crumbs = wrapped(drawn(big, 2.2, 0.7), 0.35 * S) * np.clip(0.4 + 0.8 * fractal(2.6, 2.6, 2), 0, 1)
    return height - 1.5 * deep - 0.55 * crumbs, deep


def picture():
    height, deep = surface()
    gx = (np.roll(height, -1, 1) - np.roll(height, 1, 1)) * S / 2
    gy = (np.roll(height, -1, 0) - np.roll(height, 1, 0)) * S / 2
    lit = np.clip((-gx * LIGHT[0] - gy * LIGHT[1] + LIGHT[2]) / np.sqrt(gx ** 2 + gy ** 2 + 1), 0, 1)
    hollow = np.clip((height - wrapped(height, 1.6 * S)) * 0.30, -0.5, 0.35)
    stains = 1 + 0.10 * fractal(34, 40, 4) + 0.12 * np.minimum(fractal(9, 14, 4) + 0.3, 0)
    v = (0.10 + 0.86 * lit) * stains * (1 + hollow) * (1 - 0.88 * np.clip(deep * 1.25, 0, 1))
    v = np.clip(v, 0.015, 1)
    return cv2.resize(v.astype(np.float32), (W * OUT, H * OUT), interpolation=cv2.INTER_AREA)


if __name__ == "__main__":
    path = Path(__file__).resolve().parents[2] / "src/main/resources/avatar/stone.webp"
    v = picture()[..., None] * np.array([0.98, 0.985, 1.0])
    Image.fromarray(np.uint8(np.clip(v, 0, 1) * 255)).save(path, quality=55, method=6)
    print(f"{path.name}: {path.stat().st_size // 1024} kB")
