// The avatar on the Aura Farm: one of the class's five figures wearing what was bought in the
// Agora, the class's aura around it, and the gilded cracks over its armour.
//
// Spec, Aura: "Aura shows directly on your avatar: brighter flames around a Fighter, more
// rotating magic circles around a Sorcerer, cool illusions around a Bard." The effect is
// pure CSS animation (app.css, section Avatar); prefers-reduced-motion stops it but keeps it.
//
// Cracks: every fall is a crack in the armour, every reflection fills one with gold.

import { el } from "/js/ui.js";

const SVG = "http://www.w3.org/2000/svg";

/**
 * How strong the aura looks, from 0 to 1. Logarithmic, so the first days show a change and a
 * veteran still has room to grow: Aura 10 is 0.35, 37 is 0.53, 100 is 0.67, 1000 and more 1.
 */
export function auraPower(aura) {
  return Math.min(1, Math.log10(1 + Math.max(0, aura)) / 3);
}

/** The file of a class's {@code n}-th silhouette, 1 to 5, as the pose picker shows it. */
export function silhouetteSrc(classCode, n) {
  return `/img/silhouettes/${classCode.toLowerCase()}-${n}.svg`;
}

/**
 * The avatar as one picture: the pose wearing the equipped items, put together by the server
 * (AvatarController). A bought weapon takes the place of the figure's own sword, staff or fiddle.
 * Without {@code effects}, the outline the aura and the cracks are cut to.
 */
export function avatarSrc(classCode, silhouette, equipped = [], effects = true) {
  // Item names are lower case words and hyphens: safe in a URL as they are.
  const wear = equipped.map((item) => item.art).filter(Boolean).sort();
  const query = [wear.length ? `wear=${wear.join(",")}` : "", effects ? "" : "effects=false"].filter(Boolean);
  return `/avatar/${classCode.toLowerCase()}-${silhouette}.svg${query.length ? `?${query.join("&")}` : ""}`;
}

/** An item's picture, as the Agora and the gear list show it; nothing for an item without one. */
export function itemPicture(item) {
  return item.art ? el("img", { className: "item-art", src: `/img/items/${item.art}.svg`, alt: "" }) : null;
}

/**
 * Where the chest and belly are on each silhouette, in the 200 x 300 viewBox the silhouette SVGs
 * share, measured from the figure's own shoulders and hips (torso.json from
 * tools/silhouettes/generate.py). The cracks are drawn inside this box, then clipped to the
 * figure's outline.
 */
const TORSO = {
  "fighter-1": { x: 84, y: 114, w: 32, h: 44 },
  "fighter-2": { x: 89, y: 94, w: 42, h: 63 },
  "fighter-3": { x: 81, y: 58, w: 31, h: 67 },
  "fighter-4": { x: 58, y: 82, w: 60, h: 78 },
  "fighter-5": { x: 103, y: 149, w: 26, h: 41 },
  "sorcerer-1": { x: 60, y: 77, w: 33, h: 53 },
  "sorcerer-2": { x: 71, y: 69, w: 31, h: 72 },
  "sorcerer-3": { x: 66, y: 100, w: 38, h: 47 },
  "sorcerer-4": { x: 76, y: 86, w: 38, h: 52 },
  "sorcerer-5": { x: 96, y: 90, w: 22, h: 52 },
  "bard-1": { x: 102, y: 49, w: 39, h: 83 },
  "bard-2": { x: 108, y: 97, w: 22, h: 54 },
  "bard-3": { x: 76, y: 50, w: 29, h: 71 },
  "bard-4": { x: 73, y: 126, w: 32, h: 46 },
  "bard-5": { x: 82, y: 81, w: 33, h: 60 },
};

/** A number for a class's silhouette, so each of the fifteen gets its own cracks and its own aura. */
function seedOf(classCode, n) {
  return ["FIGHTER", "SORCERER", "BARD"].indexOf(classCode) * 5 + n;
}

/** Drawn at most; the caption still says the real number. */
const MAX_CRACKS = 12;

/** A small seeded random generator (mulberry32): the same crack looks the same on every load. */
function seeded(seed) {
  let a = seed >>> 0;
  return () => {
    a = (a + 0x6d2b79f5) >>> 0;
    let t = a;
    t = Math.imul(t ^ (t >>> 15), t | 1);
    t ^= t + Math.imul(t ^ (t >>> 7), t | 61);
    return ((t ^ (t >>> 14)) >>> 0) / 4294967296;
  };
}

/** One crack: a jagged line running down the armour, with a short branch. */
function crackPath(box, rand) {
  const clampX = (x) => Math.min(box.x + box.w, Math.max(box.x, x));
  let x = box.x + box.w * (0.15 + rand() * 0.7);
  let y = box.y + box.h * rand() * 0.45;
  const points = [[x, y]];
  const steps = 3 + Math.floor(rand() * 3);
  for (let i = 0; i < steps; i++) {
    x = clampX(x + (rand() - 0.5) * 16);
    y = Math.min(box.y + box.h, y + 5 + rand() * 9);
    points.push([x, y]);
  }
  const [bx, by] = points[1 + Math.floor(rand() * (points.length - 1))];
  const side = rand() < 0.5 ? -1 : 1;
  const branch = [[bx, by], [clampX(bx + side * (5 + rand() * 6)), by + 3 + rand() * 5],
    [clampX(bx + side * (9 + rand() * 7)), by + 8 + rand() * 6]];
  const line = (list) => list.map(([px, py], i) => `${i ? "L" : "M"}${px.toFixed(1)} ${py.toFixed(1)}`).join(" ");
  return `${line(points)} ${line(branch)}`;
}

function cracksLayer(classCode, silhouette, cracks, gilded, shape) {
  const box = TORSO[`${classCode.toLowerCase()}-${silhouette}`] ?? TORSO["fighter-1"];
  const svg = document.createElementNS(SVG, "svg");
  svg.setAttribute("viewBox", "0 0 200 300");
  svg.setAttribute("class", "cracks");
  // Clipped to the figure, so a crack never runs off into the air.
  svg.style.setProperty("--shape", `url("${shape}")`);
  const shown = Math.min(cracks, MAX_CRACKS);
  for (let i = 0; i < shown; i++) {
    const path = document.createElementNS(SVG, "path");
    path.setAttribute("d", crackPath(box, seeded(seedOf(classCode, silhouette) * 1000 + i * 7919 + 1)));
    path.setAttribute("class", i < gilded ? "crack gilded" : "crack");
    svg.append(path);
  }
  return svg;
}

/** A random number from {@code rand} between lo and hi, rounded for a tidy style attribute. */
const between = (rand, lo, hi) => Math.round((lo + rand() * (hi - lo)) * 100) / 100;

/**
 * Fighter: fire that wraps the whole body, the way an aura surrounds a figure that is all power.
 * Each layer is the figure's own silhouette grown on every side (and stretched upwards, so the
 * fire rises above the head), filled with streaks of flame that climb it. The figure on top
 * hides the middle, so what shows is fire along the whole outline. At Aura 0 it is only a faint
 * warm glow at the outline; the first Aura lights small flames, and more Aura makes them larger
 * and brighter, adds layers, embers, and a thin veil of fire over the body itself.
 */
function envelope(power, src, rand) {
  const shape = `--shape:url("${src}")`;
  const layer = ({ grow, ky, color, blur, opacity, tile, speed }) => el("div", {
    className: "cloak-wrap",
    style: `--b:${blur.toFixed(1)}px;--o:${opacity.toFixed(2)}`,
  }, el("div", {
    className: "cloak",
    style: `${shape};--r:${grow.toFixed(1)}px;--ky:${ky.toFixed(3)}`,
  }, el("div", {
    className: tile ? "tongues" : "cloak-fill",
    style: `--c:${color};--t:${tile ?? 0}%;--s:${speed ?? 0}s;--d:${between(rand, -2, 0)}s`,
  })));

  // grow: how far the fire reaches out from the body, in pixels; ky: how much higher it rises.
  const behind = el("div", { className: "envelope" },
    // A soft glow that hugs the body, under the flames: all there is at Aura 0.
    layer({ grow: 2 + power * 11, ky: 1.01 + power * 0.07, color: "#ff6a1a",
      blur: 3 + power * 9, opacity: 0.18 + power * 0.67 }));
  if (power > 0) {
    behind.append(layer({ grow: 2 + power * 21, ky: 1.02 + power * 0.24, color: "#ff4d12",
      blur: 2, opacity: Math.min(1, power * 1.5), tile: 60, speed: 1.8 }));
  }
  if (power >= 0.3) {
    behind.append(layer({ grow: 6 + power * 9, ky: 1.04 + power * 0.12, color: "#ff9a2e",
      blur: 1.5, opacity: Math.min(1, 0.3 + (power - 0.3) * 1.5), tile: 45, speed: 1.3 }));
  }
  if (power >= 0.6) {
    behind.append(layer({ grow: 3 + power * 4, ky: 1.02 + power * 0.05, color: "#ffe08a",
      blur: 1, opacity: 0.4 + (power - 0.6), tile: 35, speed: 1 }));
  }

  // A thin veil of fire over the body itself, so the fire wraps it rather than stands behind it.
  const front = el("div", { className: "envelope" },
    layer({ grow: 1, ky: 1.01, color: "#ff8a2a", blur: 3,
      opacity: power * 0.2, tile: 40, speed: 1.4 }));

  const embers = el("div", { className: "embers" });
  for (let i = 0; i < Math.round(power * 12); i++) {
    embers.append(el("span", {
      className: "ember",
      style: `--x:${between(rand, 25, 75)}%;--d:${between(rand, -4, 0)}s;--s:${between(rand, 2.5, 4.5)}s`,
    }));
  }
  return { behind: [behind, embers], inFront: [front] };
}

/** One magic circle: rings, a ring of ticks and a star of {@code points} points (an odd number). */
function magicCircle(points) {
  const svg = document.createElementNS(SVG, "svg");
  svg.setAttribute("viewBox", "-50 -50 100 100");
  const add = (tag, attrs) => {
    const node = document.createElementNS(SVG, tag);
    for (const [key, value] of Object.entries(attrs)) node.setAttribute(key, value);
    svg.append(node);
  };
  add("circle", { r: 48, class: "ring" });
  add("circle", { r: 43, class: "ticks" });
  add("circle", { r: 36, class: "ring thin" });
  // A star polygon {points/2}: every vertex joined to the next but one. With an odd number of
  // points that visits every vertex in one closed line.
  const step = 2;
  const vertex = (i) => {
    const angle = (i * 2 * Math.PI) / points - Math.PI / 2;
    return `${(36 * Math.cos(angle)).toFixed(2)},${(36 * Math.sin(angle)).toFixed(2)}`;
  };
  const order = [];
  for (let i = 0, k = 0; i < points; i++, k = (k + step) % points) order.push(vertex(k));
  add("polygon", { points: order.join(" "), class: "star" });
  add("circle", { r: 14, class: "ring thin" });
  return svg;
}

/**
 * Sorcerer: rotating magic circles, one more for every step of Aura, and one on the ground. At
 * Aura 0 a single faint circle sits close behind the figure.
 */
function circles(power) {
  const count = 1 + Math.round(power * 4);
  const halo = el("div", { className: "circles" });
  for (let i = 0; i < count; i++) {
    const ring = el("div", {
      className: "circle",
      style: `--size:${Math.round(34 + power * 8) + i * 20}%;--s:${14 + i * 6}s;--dir:${i % 2 ? "reverse" : "normal"}`,
    });
    ring.append(magicCircle(5 + 2 * i));
    halo.append(ring);
  }
  const ground = el("div", { className: "ground" });
  ground.append(magicCircle(5 + 2 * count));
  return { behind: [halo], inFront: [ground] };
}

/**
 * Bard: illusions of the figure drifting at its sides, and prisms. At Aura 0 one faint pair of
 * illusions barely leaves the body; with Aura they grow clearer, drift further out and multiply,
 * and the prisms appear.
 */
function illusions(power, src, rand) {
  const count = 1 + Math.floor(power * 2.5);
  const layer = el("div", { className: "illusions" });
  for (let i = 1; i <= count; i++) {
    const off = 3 + power * 7 + i * (3 + power * 9);
    for (const side of [-1, 1]) {
      layer.append(el("div", {
        className: "illusion",
        dataset: { side },
        style: `--shape:url("${src}");--off:${(side * off).toFixed(1)}%;` +
          `--o:${(0.5 / i).toFixed(2)};--d:${between(rand, -6, 0)}s;--s:${between(rand, 5, 8)}s`,
      }));
    }
  }
  const prisms = el("div", { className: "prisms" });
  for (let i = 0; i < Math.round(power * 14); i++) {
    prisms.append(el("span", {
      className: "prism",
      style: `--x:${between(rand, 8, 92)}%;--y:${between(rand, 10, 85)}%;` +
        `--d:${between(rand, -6, 0)}s;--s:${between(rand, 4, 7)}s;--z:${between(rand, 0.6, 1.4)}`,
    }));
  }
  return { behind: [layer, prisms], inFront: [] };
}

/**
 * The avatar stage for a status: { classCode, silhouette, aura, cracks, gilded, equipped }.
 * {@code label} is what a screen reader hears instead of the picture.
 */
export function avatarStage({ classCode, silhouette, aura, cracks, gilded, equipped = [] }, label) {
  const power = auraPower(aura);
  const src = avatarSrc(classCode, silhouette, equipped);
  // The aura follows the figure with what it wears, but not its glowing eyes or sparks.
  const shape = avatarSrc(classCode, silhouette, equipped, false);
  const rand = seeded(seedOf(classCode, silhouette) * 31 + 7);
  const effect = classCode === "SORCERER" ? circles(power)
    : classCode === "BARD" ? illusions(power, shape, rand)
    : envelope(power, shape, rand);

  const body = el("div", { className: "body" },
    el("img", { className: "figure", src, alt: "" }));
  body.append(cracksLayer(classCode, silhouette, cracks, gilded, shape));

  return el("div", {
    className: "avatar",
    role: "img",
    ariaLabel: label,
    dataset: { class: classCode },
    style: `--power:${power.toFixed(2)}`,
  },
  el("div", { className: "glow", ariaHidden: "true" }),
  el("div", { className: "fx", ariaHidden: "true" }, effect.behind),
  body,
  el("div", { className: "fx front", ariaHidden: "true" }, effect.inFront));
}
