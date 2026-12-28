// Small DOM helpers shared by the pages.

import { api, ApiError } from "/js/api.js";
import { copy } from "/js/copy.js";
import { countScreenTimeOf, trackScreenTime } from "/js/screen-time.js";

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

/** The places, in nav order. The Agora's lock and the dots of two others depend on the status. */
const PLACES = [
  ["dungeon", "/", "dungeon"],
  ["aura-farm", "/aura-farm.html", "auraFarm"],
  ["agora", "/agora.html", "agora"],
  ["monastery", "/monastery.html", "monastery"],
];

/**
 * Fills the page's <header class="topbar"> with the places, the player's Aura and gold, and the way
 * to their account, then resolves to GET /api/me/status, which every page needs anyway.
 * {@code current} is the page's data-place value, or "account".
 */
export async function mountNav(current) {
  const header = document.querySelector(".topbar");
  header.dataset.current = current;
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
      el("a", { className: "account", href: "/account.html", ...(current === "account" ? { ariaCurrent: "page" } : {}) },
        el("span", { className: "person", ariaHidden: "true" })))));
  renderPlaces(null);
  renderAccount(null);
  const status = await api.get("/api/me/status");
  updateHeader(status);
  trackScreenTime({ refresh: refreshHeader, remind: remindOfScreenTime });
  return status;
}

/** The page blurs, with a line to go and do something. Resolves once the player closes it. */
function remindOfScreenTime(minutes) {
  const t = copy.screenTime;
  const [spent, question] = t.text(minutes);
  return new Promise((closed) => {
    const box = el("dialog", {
      className: "screen-time",
      ariaLabel: t.title,
      onclose: () => {
        box.remove();
        closed();
      },
    },
      // The text takes the focus, not the button: a key pressed a moment too late must not close it.
      el("p", { tabIndex: -1, autofocus: true }, el("span", {}, spent), " ", el("span", {}, question)),
      el("button", { type: "button", onclick: () => box.close() }, t.close));
    document.body.append(box);
    box.showModal();
  });
}

function renderPlaces(status) {
  const current = document.querySelector(".topbar").dataset.current;
  const links = PLACES.map(([key, href, label]) => {
    // After a fall the Monastery gets a dot, and its name says why. An aria-label, not hidden
    // text: the dot is positioned, and Chrome would read a stray space before the comma.
    const fallen = key === "monastery" && Boolean(status?.fallenDay);
    // Something new among the guild's wagers: the same dot by the Aura Farm.
    const news = key === "aura-farm" && Boolean(status?.wagerNews);
    // The Agora (the market) is always in the bar, so a new player knows it exists, but locked
    // until it opens on the player's third day. Its page says when.
    const locked = key === "agora" && status != null && !status.marketOpen;
    const note = fallen ? copy.places.fallen : news ? copy.places.news : locked ? copy.places.locked : null;
    return el("a", {
      href,
      ...(key === current ? { ariaCurrent: "page" } : {}),
      ...(note ? { ariaLabel: `${copy.places[label]}, ${note}` } : {}),
      ...(locked ? { className: "locked" } : {}),
    }, copy.places[label],
    fallen || news ? el("span", { className: "marker", ariaHidden: "true" }) : null,
    locked ? el("span", { className: "lock", ariaHidden: "true" }) : null);
  });
  document.querySelector(".topbar .places").replaceChildren(...links);
}

/** While the player has no email, the person in the corner gets a dot, and its name says why. */
function renderAccount(status) {
  const link = document.querySelector(".topbar .account");
  const missing = Boolean(status?.emailMissing);
  link.ariaLabel = missing ? `${copy.header.account}, ${copy.header.addEmail}` : copy.header.account;
  link.querySelector(".marker")?.remove();
  if (missing) link.append(el("span", { className: "marker", ariaHidden: "true" }));
}

/** Redraws the header numbers and places from a status the page already has. */
export function updateHeader(status) {
  document.querySelector("[data-aura]").textContent = status.aura;
  document.querySelector("[data-gold]").textContent = status.gold;
  countScreenTimeOf(status);
  renderPlaces(status);
  renderAccount(status);
  showStone(status);
  showLoot(status.loot);
}

let petrified = false;

/**
 * A petrified player can do nothing: everything marked data-deeds goes grey and takes no click, no
 * key and no focus. For a page that has just drawn such a part again.
 */
export function restDeeds() {
  for (const node of document.querySelectorAll("[data-deeds]")) node.inert = petrified;
}

/**
 * The line in the page's [data-stone]: that the player is stone, and until when. After waking, once,
 * the reason they gave on going in, until they close it.
 */
function showStone({ petrifiedUntil, woken }) {
  petrified = petrifiedUntil !== null;
  restDeeds();
  const line = document.querySelector("[data-stone]");
  if (!line) return;
  const t = copy.petrification;
  line.hidden = !petrified && woken === null;
  if (petrified) {
    line.replaceChildren(el("p", {}, t.line(formatDay(petrifiedUntil))),
      document.body.dataset.place === "monastery" ? ""
        : el("a", { href: "/monastery.html#chamber" }, t.toChamber));
  } else if (woken !== null) {
    line.replaceChildren(el("p", {}, t.awake, el("strong", {}, woken)), el("button", {
      type: "button",
      className: "small ghost",
      onclick: async (event) => {
        event.currentTarget.disabled = true;
        try {
          await api.post("/api/me/petrification/seen");
          line.hidden = true;
        } catch (error) {
          toast(messageFor(error), "error");
          line.querySelector("button").disabled = false;
        }
      },
    }, t.close));
  }
}

/**
 * The card about what a boss dropped, at the bottom of whichever page is open. It stays, and comes
 * back with the next page, until the player puts the item on or closes the card. After a killing blow
 * it waits for the toast to go: first the boss falls, then what it leaves behind.
 */
function showLoot(loot) {
  if (loot && document.querySelector('.toast[data-kind="kill"]:not([hidden])')) {
    setTimeout(() => showLoot(loot), 300);
    return;
  }
  const shown = document.querySelector(".loot");
  if (shown?.dataset.item === String(loot?.itemId)) return;
  shown?.remove();
  if (!loot) return;
  const t = copy.loot;
  const act = async (button, action) => {
    button.disabled = true;
    try {
      await api.post(`/api/market/items/${loot.itemId}/${action}`);
      card.remove();
      const status = await refreshHeader();
      // A page that shows the avatar or the items draws them again.
      if (action === "equip") document.dispatchEvent(new CustomEvent("equipped", { detail: status }));
    } catch (error) {
      toast(messageFor(error), "error");
      button.disabled = false;
    }
  };
  const card = el("section", { className: "loot", role: "status", dataset: { item: loot.itemId } },
    el("img", { className: "item-art", dataset: { slot: loot.slot }, src: `/img/items/${loot.art}.webp`, alt: "" }),
    el("div", {},
      el("p", { className: "loot-from" }, t.droppedBy(loot.bossName)),
      el("p", { className: "item-name" }, loot.name),
      el("p", { className: "desc" }, loot.description),
      el("div", { className: "loot-actions" },
        el("button", { type: "button", className: "small", onclick: (event) => act(event.currentTarget, "equip") }, t.equip),
        el("button", { type: "button", className: "small ghost", onclick: (event) => act(event.currentTarget, "seen") }, t.later))));
  document.body.append(card);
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
  if (error.message === copy.petrification.refused) return `${error.message}.`;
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
  if (reward.damage) parts.push(t.damage(reward.damage, reward.streakDamage));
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

// ---- What the stats and Aura mean ----
//
// A "?" by a stat list, a stat picker or the player's Aura opens a box that explains it. Nothing
// pops up over a stat by itself any more: that got in the way, worst on a phone. The box is a
// modal dialog, so the page behind it can't be pressed while it is open: the tap that puts it
// away, anywhere outside it, does nothing else, and Escape closes it without reaching a form
// underneath.

/** The box, added to the page: it opens with showModal(). */
function helpBox(label, ...content) {
  const box = el("dialog", {
    className: "help-box",
    ariaLabel: label,
    // A tap on the dim around the box lands on the dialog itself; one in the box, on its content.
    onclick: (event) => {
      if (event.target === box) box.close();
    },
  }, el("div", { className: "help-body" }, ...content));
  document.body.append(box);
  return box;
}

/** The "?" that opens it. */
function helpButton(label, box) {
  return el("button", {
    type: "button",
    className: "help-open",
    ariaLabel: label,
    onclick: () => box.showModal(),
  }, "?");
}

let statHelpBox = null;

/** A "?" button that opens the box explaining every stat. One box per page, shared by every "?". */
export function statHelpButton() {
  const t = copy.statHelp;
  statHelpBox ??= helpBox(t.title,
    el("strong", { className: "help-title" }, t.title),
    Object.entries(copy.statInfo).map(([code, info]) =>
      el("p", { dataset: { stat: code } }, el("strong", {}, info.name), el("span", {}, info.text))));
  return helpButton(t.button, statHelpBox);
}

/**
 * A "?" button that opens the box explaining Aura: what it is, what earns it and what costs it.
 * {@code rules} come from GET /api/aura-rules; the ones that cost Aura have a negative amount.
 */
export function auraHelpButton(rules) {
  const t = copy.auraHelp;
  const list = (title, listed) => [
    el("h3", {}, title),
    el("ul", {}, listed.map((rule) => el("li", {},
      el("span", {}, t.rules[rule.code](rule.paidPerDay)),
      el("strong", {}, t.amount(rule.amounts, rule.percent))))),
  ];
  return helpButton(t.button, helpBox(t.button,
    el("strong", { className: "help-title" }, t.title),
    el("p", {}, t.what),
    list(t.earned, rules.filter((rule) => rule.amounts[0] > 0)),
    list(t.lost, rules.filter((rule) => rule.amounts[0] < 0))));
}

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
