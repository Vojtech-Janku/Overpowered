// The petrification chamber: a room behind a door in the Monastery, where a player who has to be away
// turns to stone before the head of Medusa.

import { api } from "/js/api.js";
import { copy } from "/js/copy.js";
import { el, formatDay, messageFor, toast } from "/js/ui.js";

const t = copy.petrification;

/**
 * Enters the room: it covers the page until the player leaves it. {@code onChange()} is called after
 * they turned to stone or woke, with the room already gone.
 */
export async function enterChamber({ onChange }) {
  let stone;
  try {
    stone = await api.get("/api/me/petrification");
  } catch (error) {
    toast(messageFor(error), "error");
    return;
  }
  const room = el("dialog", { className: "chamber", onclose: () => room.remove() },
    el("div", { className: "altar" }, el("img", { src: "/img/places/petrification.webp", width: 1681, height: 859, alt: "" })),
    el("div", { className: "chamber-text" },
      el("h2", { id: "chamber-title", tabIndex: -1, autofocus: true }, t.chamber),
      stone.until !== null ? wakeForm() : stone.availableFrom !== null
        ? el("p", { className: "state" }, t.notYet(formatDay(stone.availableFrom))) : petrifyForm(),
      el("button", { type: "button", className: "ghost", onclick: () => room.close() }, t.leave)));
  room.setAttribute("aria-labelledby", "chamber-title");
  document.body.append(room);
  room.showModal();

  /** Sends it, and leaves the room once it worked. */
  async function change(button, send) {
    button.disabled = true;
    try {
      await send();
      room.close();
      await onChange();
    } catch (error) {
      toast(messageFor(error), "error");
      button.disabled = false;
    }
  }

  function petrifyForm() {
    const reason = el("input", { name: "reason", required: true, maxLength: 200, autocomplete: "off" });
    const until = el("input", { type: "date", name: "until", required: true, min: stone.today, max: stone.latest });
    const button = el("button", { type: "submit" }, t.petrify);
    return el("form", {
      onsubmit: (event) => {
        event.preventDefault();
        reason.value = reason.value.trim();
        if (!reason.reportValidity()) return;
        change(button, () => api.post("/api/me/petrification", { until: until.value, reason: reason.value }));
      },
    }, el("div", { className: "lore" }, ...t.lore.map((line) => el("p", {}, line))),
      el("p", {}, t.effects),
      el("label", {}, t.reason, reason), el("label", {}, t.until, until), button);
  }

  function wakeForm() {
    return el("form", {
      onsubmit: (event) => {
        event.preventDefault();
        change(event.submitter, () => api.post("/api/me/petrification/wake"));
      },
    }, el("p", { className: "state" }, t.stone(formatDay(stone.until))), el("blockquote", {}, stone.reason),
      el("p", { className: "state" }, t.wakingCounts), el("button", { type: "submit" }, t.wake));
  }
}
