// Small DOM helpers shared by the pages.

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
    else if (key.startsWith("on")) node.addEventListener(key.slice(2).toLowerCase(), value);
    else node[key] = value;
  }
  for (const child of children.flat()) {
    if (child === null || child === undefined || child === false) continue;
    node.append(child instanceof Node ? child : document.createTextNode(String(child)));
  }
  return node;
}

const PAGES = [
  ["/", "status"],
  ["/habits.html", "habits"],
  ["/guild.html", "guild"],
];

/**
 * Puts the navigation at the top of the page's <main>: a link per page and the logout form.
 * Logout is a POST (a GET logout could be triggered by any <img> on another site), so the
 * form needs a CSRF field like the login form does.
 */
export async function mountNav(current) {
  const logout = el("form", { method: "post", action: "/logout", className: "logout" },
    el("button", { type: "submit", className: "link" }, copy.nav.logout));
  const nav = el("nav", { className: "nav" },
    PAGES.map(([href, key]) => el("a", {
      href,
      ...(key === current ? { ariaCurrent: "page" } : {}),
    }, copy.nav[key])),
    logout);
  document.querySelector("main").prepend(nav);
  await addCsrfField(logout);
}

/** A labelled bar: <progress> has an accessible value for free. */
export function bar(value, max, label) {
  return el("progress", { value, max: Math.max(max, 1), ariaLabel: label });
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
 * The message for a failed call: the page's own line for that status if copy.js has one
 * (in the narrator's voice), otherwise the server's problem detail. {@code messages} maps a
 * status to a string, e.g. { 404: "...", 409: "..." }.
 */
export function messageFor(error, messages = {}) {
  return messages[error.status] ?? error.message;
}
