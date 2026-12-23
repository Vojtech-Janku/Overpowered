// Wagers. In the Dungeon a quest is dragged onto the coin, and its player asked whether to stake
// gold on it (wagerPrompt). It then waits before the whole guild in the Aura Farm, in a folded
// panel (wagerPanel). A dot there and one by the place's name say there is something new, and
// nothing more: whether to look is the player's choice.

import { api } from "/js/api.js";
import { copy } from "/js/copy.js";
import { difficultyTag, el, messageFor, refreshHeader, showReward, statChips, toast } from "/js/ui.js";

const t = copy.wagers;

/**
 * Turning a quest into a wager. {@code reloadQuests()} draws the quest lists again once one has
 * left them. Call {@code load()} first: it brings the rules, and whether there is a guildmate.
 */
export function wagerPrompt({ reloadQuests }) {
  let rules = null;

  async function load() {
    rules = await api.get("/api/me/wagers");
  }

  /**
   * Asks whether to make the quest a wager. The stake is its difficulty's, so there is only yes
   * or no; the purse is read first, to say so when the player can't pay it.
   */
  async function ask(quest) {
    const status = await refreshHeader();
    if (!status) {
      toast(copy.common.connectionLost, "error");
      return;
    }
    const stake = rules.stakes[quest.difficulty];
    const affordable = status.gold >= stake;
    const box = el("dialog", { className: "ask", ariaLabel: t.ask, onclose: () => box.remove() },
      el("strong", { className: "ask-title" }, t.ask),
      el("p", { className: "ask-quest" }, quest.title, " ", difficultyTag(quest.difficulty)),
      el("p", {}, t.terms(rules.days, rules.winnerAura[quest.difficulty])),
      el("p", { className: affordable ? "ask-stake" : "ask-poor" },
        affordable ? t.cost(stake, status.gold) : t.tooPoor(stake, status.gold)),
      el("div", { className: "buttons" },
        affordable && el("button", {
          type: "button",
          onclick: () => {
            box.close();
            place(quest.id);
          },
        }, t.place(stake)),
        el("button", { type: "button", className: "ghost", onclick: () => box.close() },
          affordable ? copy.dungeon.cancel : t.close)));
    document.body.append(box);
    box.showModal();
  }

  async function place(questId) {
    try {
      await api.post(`/api/me/quests/${questId}/wager`);
      toast(t.placed);
    } catch (error) {
      toast(messageFor(error), "error");
    }
    // Either way: after an error, the lists as they really are.
    await Promise.allSettled([reloadQuests(), load(), refreshHeader()]);
  }

  return { load, canPlace: () => rules?.canPlace === true, ask };
}

/**
 * The guild's wagers. {@code panel} is the <details> with the list and the dot in it;
 * {@code onWin()} redraws the rest of the page after the player won one.
 */
export function wagerPanel({ panel, onWin }) {
  const list = panel.querySelector(".rows");
  const dot = panel.querySelector(".fresh-dot");
  dot.ariaLabel = t.fresh;
  dot.title = t.fresh;

  async function load() {
    const { canPlace, wagers, winnerAura } = await api.get("/api/me/wagers");
    // Without a guildmate there is nothing to do here, unless something is still on the table.
    panel.hidden = !canPlace && wagers.length === 0;
    list.replaceChildren(...wagers.map((wager) => wagerRow(wager, winnerAura[wager.difficulty])));
    if (wagers.length === 0) list.append(el("li", { className: "empty" }, t.none));
    dot.hidden = !wagers.some((wager) => wager.fresh);
    if (panel.open) await seen();
  }

  /** The player has looked, so both dots go; if saving that fails, they are back on the next load. */
  async function seen() {
    if (dot.hidden) return;
    dot.hidden = true;
    await api.post("/api/me/wagers/seen").then(refreshHeader).catch(() => {});
  }

  panel.addEventListener("toggle", () => {
    if (panel.open) seen();
  });

  function wagerRow(wager, aura) {
    const open = wager.status === "OPEN";
    return el("li", { className: "row wager", dataset: { status: wager.status } },
      el("span", { className: "main" },
        el("strong", {}, wager.title),
        el("span", { className: "meta" }, difficultyTag(wager.difficulty), statChips(wager.stats)),
        el("span", { className: "terms" },
          el("strong", { className: "stake" }, t.stake(wager.stake)),
          open && [" + ", el("strong", { className: "prize-aura" }, t.aura(aura))]),
        el("span", { className: "terms" },
          t.by(wager.by), open && ` · ${copy.dungeon.daysLeft(wager.daysLeft)}`),
        !open && el("span", { className: "outcome" }, outcome(wager))),
      open && wager.mine && el("span", { className: "badge" }, t.yours),
      open && !wager.mine && el("button", {
        type: "button",
        className: "small",
        ariaLabel: copy.dungeon.questDoneLabel(wager.title),
        onclick: (event) => finish(event.currentTarget, wager),
      }, copy.dungeon.questDone));
  }

  function outcome(wager) {
    if (wager.status === "LAPSED") return wager.mine ? t.lapsedMine : t.lapsed;
    return wager.wonByMe ? t.wonByMe : t.won(wager.winner);
  }

  /** Disabled while the request is in flight; the server is the real guard, and pays once. */
  async function finish(button, wager) {
    button.disabled = true;
    try {
      const { reward } = await api.post(`/api/wagers/${wager.id}/complete`);
      showReward(reward);
      await Promise.allSettled([load(), onWin()]);
    } catch (error) {
      toast(messageFor(error, t.finishErrors), "error");
      button.disabled = false;
      // Someone was faster, or it is over: the list on the screen is stale.
      if (error.status in t.finishErrors) await load().catch(() => {});
    }
  }

  return { load };
}
