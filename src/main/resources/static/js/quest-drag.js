// Dragging quest cards: into a questline, out of one, to sleep and awake again, and into an order.
// How a card is picked up and carried is in drag.js; here is where a quest can go. A slot shows
// where it would land.
//
// From the keyboard: focus the card, then arrow up and down, through the questlines, on to the
// loose list and into the dormant quests.
//
// Besides the lists there are spots (the wager's coin, the moon): hidden until a card is in the
// air, and a card dropped on one is handed over instead of moved. From the keyboard: its key.
//
// A folded questline (data-folded="true") and the closed dormant quests show their head alone: a
// card dropped on it goes in last, and the keyboard passes it by, as its cards can't be seen.

import { dragCards } from "/js/drag.js";

/**
 * {@code panel} holds the questlines ({@code .questline > ul.rows}, the questline's id in its
 * data-id), {@code loose}, the list of quests in no questline, and {@code dormant}, a <details>
 * with the list of dormant ones. A card is a {@code .row[data-drag]} with its quest's id in
 * data-id and its status in data-status.
 *
 * {@code move(questId, to, beforeQuestId)} saves the move and draws the lists again; {@code to}
 * is { questlineId } (null for the loose list) or { dormant: true }, beforeQuestId null for "last".
 *
 * {@code spots} are { node, key, ready, drop }: the element to drop on, its key, whether it is
 * offered for a card of this status now, and {@code drop(questId)}, called with the quest dropped
 * on it.
 */
export function questDrag({ panel, loose, dormant, move, spots }) {
  const dormantList = dormant.querySelector(":scope > ul.rows");
  const lists = () => [...panel.querySelectorAll(".questline:not([data-folded='true']) > ul.rows"), loose,
    ...(dormant.open && !dormant.hidden ? [dormantList] : [])];
  const homeOf = (list) => (list === dormantList ? { dormant: true }
    : { questlineId: list === loose ? null : Number(list.closest(".questline").dataset.id) });
  const isFolded = (box) => (box === dormant ? !dormant.open : box?.dataset.folded === "true");
  /**
   * The cards a dragged one can sit between. On the loose list the done quests come after the
   * open ones whatever their order, so only the open ones count.
   */
  const cardsOf = (list, except) => [...list.children].filter((row) => row !== except
    && row.matches(".row[data-id]") && (list !== loose || row.dataset.status === "OPEN"));
  /** Where a card "before nothing" goes: the end, or on the loose list the end of the open ones. */
  const endOf = (list) => (list === loose ? list.querySelector(":scope > .row[data-status='DONE']") : null);

  /** Where the card in the air would land: a spot, or a target in a list, shown by the slot. */
  let spot;
  let target;
  const slot = document.createElement("li");
  slot.className = "drop-slot";

  const isDragging = dragCards(panel, {
    // On a button, a press is the button's.
    pick: (pressed) => (pressed.closest("button, a, input, select") ? null : pressed.closest(".row[data-drag]")),

    start(card) {
      spot = undefined;
      target = null;
      for (const { node, ready } of spots) node.hidden = !ready(card.dataset.status);
      slot.style.height = `${card.getBoundingClientRect().height}px`;
      panel.classList.add("dragging-quest");
    },

    over(card, under, y) {
      spot = spots.find(({ node }) => node.contains(under));
      for (const each of spots) each.node.classList.toggle("drop-target", each === spot);
      aim(card, under, y);
      return spot !== undefined;
    },

    end(card, dropped) {
      // The card takes the slot's place at once, so it doesn't jump back while the move is saved.
      if (dropped && target && slot.parentNode) slot.replaceWith(card);
      slot.remove();
      for (const { node } of spots) {
        node.hidden = true;
        node.classList.remove("drop-target");
      }
      panel.classList.remove("dragging-quest");
      for (const marked of panel.querySelectorAll(".drop-target")) marked.classList.remove("drop-target");
      if (dropped && spot) spot.drop(Number(card.dataset.id));
      else if (dropped && target) move(Number(card.dataset.id), target.home, target.beforeId);
    },
  });

  /** Finds the list under the pointer and moves the slot to where the card would land in it. */
  function aim(card, under, y) {
    // Over a questline or the dormant quests: into them. Anywhere else in the panel: the loose
    // list. Outside: nowhere.
    const inPanel = under !== null && panel.contains(under);
    const box = inPanel ? under.closest(".questline, .dormant") : null;
    const list = box ? box.querySelector(":scope > ul.rows") : inPanel ? loose : null;
    for (const marked of panel.querySelectorAll(".drop-target")) marked.classList.remove("drop-target");
    if (!list) {
      slot.remove();
      target = null;
      return;
    }
    (box ?? loose).classList.add("drop-target");

    // Before the first card whose middle is below the pointer. The slot is in the list while this
    // is measured, which is what keeps it still: a card pushed down by the slot stays below it.
    // In a folded box the cards are hidden: the card goes last.
    const cards = isFolded(box) ? [] : cardsOf(list, card);
    const before = cards.find((row) => {
      const { top, height } = row.getBoundingClientRect();
      return y < top + height / 2;
    }) ?? null;
    // Dropped right where it already is: nothing to show, nothing to save.
    const own = cardsOf(card.parentNode, null);
    const same = list === card.parentNode && before === (own[own.indexOf(card) + 1] ?? null);
    if (same) {
      slot.remove();
      target = null;
      return;
    }
    const at = before ?? endOf(list);
    if (slot.parentNode !== list || slot.nextElementSibling !== at) list.insertBefore(slot, at);
    target = { home: homeOf(list), beforeId: before ? Number(before.dataset.id) : null };
  }

  // The keyboard's way: arrows on a focused card step it through its list, then into the next one.
  panel.addEventListener("keydown", async (event) => {
    const card = event.target;
    if (!card.matches?.(".row[data-drag]") || isDragging()) return;
    const byKey = !event.ctrlKey && !event.metaKey && !event.altKey
      && spots.find(({ key, ready }) => key === event.key.toLowerCase() && ready(card.dataset.status));
    if (byKey) {
      event.preventDefault();
      byKey.drop(Number(card.dataset.id));
      return;
    }
    if (event.key !== "ArrowUp" && event.key !== "ArrowDown") return;
    event.preventDefault();
    const all = lists();
    const list = card.parentNode;
    const cards = cardsOf(list, null);
    const at = cards.indexOf(card);
    let to = list;
    let before;
    if (event.key === "ArrowDown") {
      if (at < cards.length - 1) {
        before = cards[at + 2] ?? null;
      } else {
        to = all[all.indexOf(list) + 1];
        before = to && (cardsOf(to, null)[0] ?? null);
      }
    } else if (at > 0) {
      before = cards[at - 1];
    } else {
      to = all[all.indexOf(list) - 1];
      before = null;
    }
    if (!to) return;
    const id = card.dataset.id;
    await move(Number(id), homeOf(to), before ? Number(before.dataset.id) : null);
    panel.querySelector(`.row[data-id="${id}"]`)?.focus();
  });
}
