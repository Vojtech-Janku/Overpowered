// Small DOM helpers shared by the pages.

import { api, ApiError } from "/js/api.js";
import { addCsrfField } from "/js/auth.js";
import { copy } from "/js/copy.js";

/**
 * Builds an element: el("li", { className: "habit" }, "Run 1 km", childElement).
 *
 * Strings become text nodes, never HTML. Habit titles, display names and guild names are
 * player input and are shown to other players; putting them into innerHTML would let a name
 * like <img src=x onerror=...> run a script in every guild member's browser (stored XSS).
 */
export function el(tag, props = {}, ...children) {
  const node = document.createElement(tag);
  for (const [key, value] of Object.entries(props)) {
    if (key === "dataset") Object.assign(node.dataset, value);
    else if (key === "style") node.style.cssText = value;
    else if (key.startsWith("on")) node.addEventListener(key.slice(2).toLowerCase(), value);
    else node[key] = value;
  }
  for (const child of children.flat()) {
    if (child === null || child === undefined || child === false) continue;
    node.append(child instanceof Node ? child : document.createTextNode(String(child)));
  }
  return node;
}

/** The places, in nav order. The Agora's lock and the Monastery's marker depend on the status. */
const PLACES = [
  ["dungeon", "/", "dungeon"],
  ["aura-farm", "/aura-farm.html", "auraFarm"],
  ["agora", "/agora.html", "agora"],
  ["monastery", "/monastery.html", "monastery"],
];

/**
 * Fills the page's <header class="topbar"> with the places, the player's Aura and gold, and
 * the logout form, then resolves to GET /api/me/status, which every page needs anyway.
 * {@code current} is the page's data-place value.
 *
 * Logout is a POST (a GET logout could be triggered by any <img> on another site), so the
 * form needs a CSRF field like the login form does.
 */
export async function mountNav(current) {
  const header = document.querySelector(".topbar");
  header.dataset.current = current;
  const logout = el("form", { method: "post", action: "/logout", className: "logout" },
    el("button", { type: "submit", className: "link" }, copy.header.logout));
  header.replaceChildren(el("div", { className: "topbar-inner" },
    el("a", { className: "brand", href: "/" }, copy.header.brand),
    el("nav", { className: "places", ariaLabel: copy.places.label }),
    el("div", { className: "purse" },
      el("span", { className: "pill aura-pill" },
        el("span", { className: "pill-label" }, copy.header.aura), " ",
        el("strong", { dataset: { aura: "" } }, "…")),
      el("span", { className: "pill gold-pill" },
        el("span", { className: "pill-label" }, copy.header.gold), " ",
        el("strong", { dataset: { gold: "" } }, "…")),
      logout)));
  renderPlaces(null);
  await addCsrfField(logout);
  const status = await api.get("/api/me/status");
  updateHeader(status);
  return status;
}

function renderPlaces(status) {
  const current = document.querySelector(".topbar").dataset.current;
  const links = PLACES.map(([key, href, label]) => {
    // After a fall the Monastery gets a dot, and its name says why. An aria-label, not hidden
    // text: the dot is positioned, and Chrome would read a stray space before the comma.
    const fallen = key === "monastery" && Boolean(status?.fallenDay);
    // The Agora (the market) is always in the bar, so a new player knows it exists, but locked
    // until it opens on the player's third day. Its page says when.
    const locked = key === "agora" && status != null && !status.marketOpen;
    const note = fallen ? copy.places.fallen : locked ? copy.places.locked : null;
    return el("a", {
      href,
      ...(key === current ? { ariaCurrent: "page" } : {}),
      ...(note ? { ariaLabel: `${copy.places[label]}, ${note}` } : {}),
      ...(locked ? { className: "locked" } : {}),
    }, copy.places[label],
    fallen ? el("span", { className: "marker", ariaHidden: "true" }) : null,
    locked ? el("span", { className: "lock", ariaHidden: "true" }) : null);
  });
  document.querySelector(".topbar .places").replaceChildren(...links);
}

/** Redraws the header numbers and places from a status the page already has. */
export function updateHeader(status) {
  document.querySelector("[data-aura]").textContent = status.aura;
  document.querySelector("[data-gold]").textContent = status.gold;
  renderPlaces(status);
}

/**
 * Loads the status again and redraws the header: after anything that pays Aura or gold.
 * A failure here is not the action's (that one is saved), so it is swallowed; the old numbers
 * stay until the next load.
 */
export async function refreshHeader() {
  try {
    const status = await api.get("/api/me/status");
    updateHeader(status);
    return status;
  } catch {
    return null;
  }
}

/** A labelled bar: <progress> has an accessible value for free. */
export function bar(value, max, label, className = "") {
  return el("progress", { value: Math.max(value, 0), max: Math.max(max, 1), ariaLabel: label, className });
}

/**
 * Copies {@code node}'s text; resolves to whether it worked. navigator.clipboard exists only
 * over HTTPS or on localhost (and may be refused), so without it this selects the text and uses
 * the old copy command. If that fails too, the text is left selected for the player.
 */
export async function copyTextOf(node) {
  try {
    await navigator.clipboard.writeText(node.textContent);
    return true;
  } catch {
    getSelection().selectAllChildren(node);
    return document.execCommand("copy");
  }
}

/**
 * Fills every [data-copy="key"] element inside {@code root} with copy[section][key], so the
 * HTML holds structure and copy.js holds the words. Put the attribute on a <span> inside a
 * <label>, never on the label itself: textContent would wipe the input inside it.
 */
export function applyCopy(section, root = document) {
  for (const node of root.querySelectorAll("[data-copy]")) {
    const text = copy[section][node.dataset.copy];
    if (typeof text === "string") node.textContent = text;
  }
}

/**
 * The message for a failed call: the page's own line for that status if copy.js has one,
 * otherwise the server's problem detail. Anything that is not an ApiError is fetch() failing
 * with no answer at all. {@code messages} maps a status to a string, e.g. { 404: "..." }.
 */
export function messageFor(error, messages = {}) {
  if (!(error instanceof ApiError)) return copy.common.connectionLost;
  return messages[error.status] ?? error.message;
}

let toastTimer;

/**
 * A short line at the bottom of the screen, read out by screen readers. Used for rewards and
 * for errors of an action, which the player would miss in a message at the top of a long page.
 * {@code kind} is "ok", "error" or "kill" (a killing blow).
 */
export function toast(text, kind = "ok") {
  let node = document.querySelector(".toast");
  if (!node) {
    node = el("div", { className: "toast", role: "status", ariaLive: "polite" });
    document.body.append(node);
  }
  node.textContent = text;
  node.dataset.kind = kind;
  node.hidden = false;
  clearTimeout(toastTimer);
  toastTimer = setTimeout(() => { node.hidden = true; }, kind === "error" ? 6000 : 4000);
}

/** "+13 STR +12 TEN · +11 gold · 28 damage · killing blow", from a Reward of the API. */
export function rewardText(reward) {
  const t = copy.reward;
  const parts = [];
  if (reward.xp?.length) parts.push(reward.xp.map((x) => t.xp(x.amount, x.stat)).join(" "));
  if (reward.aura) parts.push(t.aura(reward.aura));
  if (reward.gold) parts.push(t.gold(reward.gold));
  if (reward.damage) parts.push(t.damage(reward.damage));
  if (reward.killingBlow) parts.push(t.killingBlow);
  return parts.length ? parts.join(t.separator) : t.nothing;
}

/** Shows the reward of a completion as a toast. */
export function showReward(reward) {
  toast(rewardText(reward), reward.killingBlow ? "kill" : "ok");
}

/** The stat codes as small coloured chips. */
export function statChips(stats) {
  return el("span", { className: "chips" },
    stats.map((code) => el("span", { className: "chip", dataset: { stat: code } }, code)));
}

// ---- What a stat stands for ----
//
// Anything that carries a stat's code in data-stat (a chip, a toggle in a form, a row of the stat
// list) explains the stat in a small bubble: when the mouse rests on it, when it is tapped or
// clicked, and when a toggle gets the keyboard's focus. Nothing shows until then. One bubble for
// the page, moved to whatever asked for it.

let statTip = null;
let statTipFor = null;

function showStatTip(target) {
  const info = copy.statInfo[target.dataset.stat];
  if (!info) return;
  if (!statTip) {
    statTip = el("div", { className: "stat-tip", role: "tooltip", id: "stat-tip" });
    document.body.append(statTip);
  }
  statTipFor = target;
  statTip.dataset.stat = target.dataset.stat;
  statTip.replaceChildren(el("strong", {}, info.name), el("span", {}, info.text));
  statTip.hidden = false;
  // Above the stat, or under it when there is no room; kept inside the window.
  const at = target.getBoundingClientRect();
  const tip = statTip.getBoundingClientRect();
  const left = Math.min(Math.max(8, at.left + at.width / 2 - tip.width / 2), innerWidth - tip.width - 8);
  const top = at.top - tip.height - 8 >= 8 ? at.top - tip.height - 8 : at.bottom + 8;
  statTip.style.left = `${left}px`;
  statTip.style.top = `${top}px`;
}

function hideStatTip() {
  if (statTip) statTip.hidden = true;
  statTipFor = null;
}

const statOf = (event) => event.target instanceof Element ? event.target.closest("[data-stat]:not(.stat-tip)") : null;

document.addEventListener("mouseover", (event) => {
  const target = statOf(event);
  if (target && target !== statTipFor) showStatTip(target);
});
document.addEventListener("mouseout", (event) => {
  if (statTipFor && !statTipFor.contains(event.relatedTarget)) hideStatTip();
});
document.addEventListener("focusin", (event) => {
  const target = statOf(event);
  if (target) showStatTip(target);
  else hideStatTip();
});
// A tap: a finger has no hover. A tap anywhere else puts the bubble away, and so does a tap on
// a stat inside a button (today's habit): that tap is the button's.
document.addEventListener("click", (event) => {
  const target = statOf(event);
  if (target && !target.closest("button")) showStatTip(target);
  else hideStatTip();
});
document.addEventListener("keydown", (event) => {
  if (event.key === "Escape") hideStatTip();
});
// The page moved under the bubble: it follows its stat, or goes when the stat is gone.
addEventListener("scroll", () => {
  if (!statTipFor) return;
  if (statTipFor.isConnected) showStatTip(statTipFor);
  else hideStatTip();
}, { passive: true, capture: true });

/** The difficulty as a small tag. */
export function difficultyTag(difficulty) {
  return el("span", { className: "tag", dataset: { difficulty } }, copy.difficulty[difficulty] ?? difficulty);
}

/** A local date as "2026-12-10", the form the API and a date input use. */
export function isoDay(date) {
  const pad = (n) => String(n).padStart(2, "0");
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}`;
}

/** "2026-12-10" plus some days (negative goes back), in the same form. */
export function plusDays(isoDate, days) {
  const [year, month, day] = isoDate.split("-").map(Number);
  return isoDay(new Date(year, month - 1, day + days));
}

/** "2026-12-10" (a local date from the API) as a short date in the player's language. */
export function formatDay(isoDate) {
  const [year, month, day] = isoDate.split("-").map(Number);
  return new Date(year, month - 1, day)
    .toLocaleDateString(undefined, { weekday: "short", day: "numeric", month: "short" });
}

/** An instant from the API as "5 min ago", or a date when it is older than a day. */
export function timeAgo(instant) {
  const then = new Date(instant);
  const minutes = Math.floor((Date.now() - then.getTime()) / 60000);
  if (minutes < 1) return copy.time.justNow;
  if (minutes < 60) return copy.time.minutes(minutes);
  if (minutes < 24 * 60) return copy.time.hours(Math.floor(minutes / 60));
  return then.toLocaleDateString(undefined, { day: "numeric", month: "short" });
}

/** Shows a load failure in the page's [data-message] element, unless it was a 401 redirect. */
export function showLoadFailure(error) {
  if (error?.status === 401) return;
  console.error(error);
  const node = document.querySelector("[data-message]");
  node.textContent = copy.common.loadFailed;
  node.dataset.kind = "error";
  node.hidden = false;
}
