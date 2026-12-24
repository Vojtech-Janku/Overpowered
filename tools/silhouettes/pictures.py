"""The Agora's pictures: each item on its own, on a clear square, small enough for a market list."""
import cv2
import numpy as np
from scipy import ndimage

from raster import art, shade, webp

SIDE = 224      # pixels: a 72 pixel tile on a phone's sharp screen
MARGIN = 0.05


def cropped(img):
    ys, xs = np.where(img[..., 3] > 0.02)
    return img[ys.min():ys.max() + 1, xs.min():xs.max() + 1]


def beside(a, b, gap):
    """Two cut-outs side by side, the first on the left, both from the top."""
    out = np.zeros((max(a.shape[0], b.shape[0]), a.shape[1] + gap + b.shape[1], 4), np.float32)
    out[:a.shape[0], :a.shape[1]] = a
    out[:b.shape[0], -b.shape[1]:] = b
    return out


def gathered(img, k):
    """The loose pieces of a scattered picture {k} times as large, where they were."""
    h, w = img.shape[:2]
    out = np.zeros((int(h * 1.1), int(w * 1.1), 4), np.float32)
    labels, _ = ndimage.label(ndimage.binary_dilation(img[..., 3] > 0.1, iterations=4))
    for ys, xs in ndimage.find_objects(labels):
        part = cv2.resize(img[ys, xs], None, fx=k, fy=k, interpolation=cv2.INTER_CUBIC).clip(0, 1)
        ph, pw = part.shape[:2]
        cy, cx = (ys.start + ys.stop) / 2 / h * out.shape[0], (xs.start + xs.stop) / 2 / w * out.shape[1]
        y0 = int(np.clip(cy - ph / 2, 0, out.shape[0] - ph))
        x0 = int(np.clip(cx - pw / 2, 0, out.shape[1] - pw))
        spot = out[y0:y0 + ph, x0:x0 + pw]
        spot[:] = part + spot * (1 - part[..., 3:])
    return out


def subject(name):
    """What the picture shows: the whole item, except for the ones too long, or too scattered, for a
    small square."""
    img = art(name)
    h = img.shape[0]
    if name == "lantern-pole":
        return cropped(img[:int(h * 0.66)])
    if name == "glowing-runes":
        cut = int(h * 0.485)
        return shade(beside(cropped(img[:cut]), cropped(img[cut:]), 60), 1.8)
    if name == "drifting-sparks":
        return shade(gathered(img, 2.4), 1.4)
    if name == "smouldering-steps":
        return shade(cropped(img), 1.4)
    return cropped(img)


def picture(name):
    img = subject(name)
    h, w = img.shape[:2]
    k = SIDE * (1 - 2 * MARGIN) / max(h, w)
    small = cv2.resize(img, (max(1, round(w * k)), max(1, round(h * k))), interpolation=cv2.INTER_AREA)
    out = np.zeros((SIDE, SIDE, 4), np.float32)
    y, x = (SIDE - small.shape[0]) // 2, (SIDE - small.shape[1]) // 2
    out[y:y + small.shape[0], x:x + small.shape[1]] = small
    return webp(out, 86, 90)


def write(folder, names):
    folder.mkdir(parents=True, exist_ok=True)
    for name in names:
        (folder / f"{name}.webp").write_bytes(picture(name))
