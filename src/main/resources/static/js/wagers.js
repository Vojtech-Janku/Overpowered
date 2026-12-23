// Wagers: a quest dragged onto the coin, a stake paid, and the quest stands before the whole
// guild. They wait in a folded panel of their own; a dot on it says there is something new, and
// nothing more: whether to look is the player's choice.

import { api } from "/js/api.js";
import { copy } from "/js/copy.js";
import { difficultyTag, el, messageFor, refreshHeader, statChips, toast } from "/js/ui.js";

const t = copy.wagers;

/**
 * {@code panel} is the <details> with the list and the dot in it. {@code complete(button, url,
 * reload, errors)} finishes something and shows what it paid; {@code reloadQuests()} draws the
 * quest lists again. Resolves to { load, canPlace, ask }.
 */
export function wagerPanel({ panel, complete, reloadQuests }) {
  const list = panel.querySelector(".rows");
  const dot = panel.querySelector(".fresh-dot");
  dot.ariaLabel = t.fresh;
  dot.title = t.fresh;
  /** As last loaded: the rules the prompt shows and whether there is anyone to take a wager. */
  let view = null;

  async function load() {
    view = await api.get("/api/me/wagers");
    // Without a guildmate there is nothing to do here, unless something is still on the table.
    panel.hidden = !view.canPlace && view.wagers.length === 0;
    list.replaceChildren(...view.wagers.map(wagerRow));
    if (view.wagers.length === 0) list.append(el("li", { className: "empty" }, t.none));
    dot.hidden = !view.wagers.some((wager) => wager.fresh);
    if (panel.open) await seen();
  }

  /** The player has looked, so the dot goes; if saving that fails, it is back on the next load. */
  async function seen() {
    if (dot.hidden) return;
    dot.hidden = true;
    await api.post("/api/me/wagers/seen").catch(() => {});
  }

  panel.addEventListener("toggle", () => {
    if (panel.open) seen();
  });

  function wagerRow(wager) {
    const open = wager.status === "OPEN";
    return el("li", { className: "row wager", dataset: { status: wager.status } },
      el("span", { className: "main" },
        el("strong", {}, wager.title),
        el("span", { className: "meta" }, difficultyTag(wager.difficulty), statChips(wager.stats)),
        el("span", { className: "terms" },
          el("strong", { className: "stake" }, t.stake(wager.stake)),
          ` ${t.by(wager.by)}`, open && ` · ${copy.dungeon.daysLeft(wager.daysLeft)}`),
        !open && el("span", { className: "outcome" }, outcome(wager))),
      open && wager.mine && el("span", { className: "badge" }, t.yours),
      open && !wager.mine && el("button", {
        type: "button",
        className: "small",
        ariaLabel: copy.dungeon.questDoneLabel(wager.title),
        onclick: (event) => complete(event.currentTarget, `/api/wagers/${wager.id}/complete`, load, t.finishErrors),
      }, copy.dungeon.questDone));
  }

  function outcome(wager) {
    if (wager.status === "LAPSED") return wager.mine ? t.lapsedMine : t.lapsed;
    return wager.wonByMe ? t.wonByMe : t.won(wager.winner);
  }

  /**
   * Asks whether to make the quest a wager, and for how much. The purse is read first, so the
   * prompt offers no stake the player can't pay.
   */
  async function ask(questId, title) {
    const status = await refreshHeader();
    if (!status) {
      toast(copy.common.connectionLost, "error");
      return;
    }
    const affordable = status.gold >= view.minStake;
    const stake = el("input", {
      type: "number", name: "stake", required: true, min: view.minStake, max: status.gold, step: 1,
      value: view.minStake, inputMode: "numeric",
    });
    const box = el("dialog", { className: "ask", ariaLabel: t.ask, onclose: () => box.remove() },
      el("form", {
        method: "dialog",
        onsubmit: (event) => {
          // Cancel is a submit too, so that Enter in the field and the button go one way.
          if (event.submitter?.value === "cancel") return;
          place(questId, stake.valueAsNumber);
        },
      },
      el("strong", { className: "ask-title" }, t.ask),
      el("p", { className: "ask-quest" }, title),
      el("p", {}, t.terms(view.days, view.winnerAura)),
      affordable
        ? el("label", { className: "ask-stake" }, el("span", {}, t.stakeLabel), stake,
            el("small", {}, t.purse(status.gold)))
        : el("p", { className: "ask-poor" }, t.tooPoor(view.minStake, status.gold)),
      el("div", { className: "buttons" },
        affordable && el("button", { type: "submit", value: "place" }, t.place),
        el("button", { type: "submit", value: "cancel", className: "ghost", formNoValidate: true },
          affordable ? copy.dungeon.cancel : t.close))));
    document.body.append(box);
    box.showModal();
    if (affordable) stake.select();
  }

  async function place(questId, stake) {
    try {
      await api.post(`/api/me/quests/${questId}/wager`, { stake });
      toast(t.placed);
    } catch (error) {
      toast(messageFor(error), "error");
    }
    // Either way: after an error, the lists as they really are.
    await Promise.allSettled([reloadQuests(), load(), refreshHeader()]);
  }

  return { load, canPlace: () => view?.canPlace === true, ask };
}
