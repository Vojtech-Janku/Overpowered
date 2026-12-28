// The avatar on the Aura Farm: one of the class's five figures wearing what was bought in the
// Agora, and the class's aura around it.
//
// Spec, Aura: "Aura shows directly on your avatar: brighter flames around a Fighter, more
// rotating magic circles around a Sorcerer, cool illusions around a Bard." The effect is
// pure CSS animation (app.css, section Avatar); prefers-reduced-motion stops it but keeps it.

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

// The pose that stands for its class before a player has one: armour and sword, hood and staff, fiddle.
const CLASS_POSE = { FIGHTER: 4, SORCERER: 3, BARD: 5 };

const classPose = (classCode) => CLASS_POSE[classCode] ?? 1;

/** The one silhouette that stands for the class; its first pose for a class without a chosen one. */
export function classSilhouetteSrc(classCode) {
  return silhouetteSrc(classCode, classPose(classCode));
}

// What floats about the head reaches over the figure's own picture: wearing it, the avatar comes in
// a larger one with room round the figure, and .avatar.wide (app.css) shows it at the same scale.
const FLOATING = ["broken-clock-ring"];
const isWide = (equipped) => equipped.some((item) => FLOATING.includes(item.art));

/**
 * The avatar as one picture: the pose wearing the equipped items, put together by the server
 * (AvatarController). A bought weapon takes the place of the figure's own sword, staff or fiddle.
 * Without {@code effects}, the outline the aura is cut to; with {@code stone}, the statue of it.
 */
export function avatarSrc(classCode, silhouette, equipped = [], effects = true, stone = false) {
  // Item names are lower case words and hyphens: safe in a URL as they are.
  const wear = equipped.map((item) => item.art).filter(Boolean).sort();
  const query = [wear.length ? `wear=${wear.join(",")}` : "", effects ? "" : "effects=false",
    isWide(equipped) ? "wide=true" : "", stone ? "stone=true" : ""].filter(Boolean);
  return `/avatar/${classCode.toLowerCase()}-${silhouette}.svg${query.length ? `?${query.join("&")}` : ""}`;
}

/** An item's picture, as the Agora and the gear list show it; nothing for an item without one. */
export function itemPicture(item) {
  return item.art
    ? el("img", { className: "item-art", dataset: { slot: item.slot }, src: `/img/items/${item.art}.webp`, alt: "" })
    : null;
}

/** A number for a class's silhouette, so each of the fifteen gets its own aura. */
function seedOf(classCode, n) {
  return ["FIGHTER", "SORCERER", "BARD"].indexOf(classCode) * 5 + n;
}

/** A small seeded random generator (mulberry32): the same aura looks the same on every load. */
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
 * The stage of someone in the guild. Until they pick a silhouette, the pose that stands for their
 * class takes their place, faintly (.unpicked in app.css).
 */
export function memberStage(member, label) {
  if (member.silhouette != null) return avatarStage(member, label);
  const stage = avatarStage({ ...member, silhouette: classPose(member.classCode) }, label);
  stage.classList.add("unpicked");
  return stage;
}

/**
 * The avatar stage for a status: { classCode, silhouette, aura, equipped }, or for a guildmate.
 * {@code label} is what a screen reader hears instead of the picture. Someone petrified (a
 * petrifiedUntil of their own, or a guildmate's petrifiedReason) stands as a statue, without an aura.
 */
export function avatarStage({ classCode, silhouette, aura, equipped = [], petrifiedReason, petrifiedUntil }, label) {
  if (petrifiedReason || petrifiedUntil) {
    return el("div", {
      className: isWide(equipped) ? "avatar stone wide" : "avatar stone",
      role: "img",
      ariaLabel: label,
      dataset: { class: classCode },
    }, el("div", { className: "body" },
      el("img", { className: "figure", src: avatarSrc(classCode, silhouette, equipped, true, true), alt: "" })));
  }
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

  return el("div", {
    className: isWide(equipped) ? "avatar wide" : "avatar",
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
