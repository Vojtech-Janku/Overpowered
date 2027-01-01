// Dragging a habit: up and down its list, into an order of the player's own; or onto a questline,
// and from then on it lasts as long as the questline does. Dragged from the questline back to
// either list of habits, it is a habit like any other again.
//
// From the keyboard: Alt and an arrow move a focused habit up or down. Not the arrow alone: a
// habit just clicked has the focus, and there the arrows scroll the page. Q takes it to the next
// questline, and past the last one out.

import { dragCards } from "/js/drag.js";

/**
 * {@code root} holds it all. A habit is any {@code [data-habit]}, its id there: its row under
 * Today's habits (the button that ticks it), in the list of all habits, or in its questline.
 * A {@code .questline} has its id in data-id and takes habits unless it is data-overdue.
 * {@code lists} are the lists put in order, each in its {@code .panel}: the same order, though one
 * may show fewer habits. A habit from a questline is dropped on such a panel to take it out.
 *
 * {@code questlineOf(habitId)} is the id of the questline it is in, or null.
 * {@code move(habitId, questlineId)} saves the move, null for out, and draws the lists again.
 * {@code place(habitId, beforeHabitId)} saves its new place, null for last, and draws them again.
 */
export function habitDrag({ root, lists, questlineOf, move, place }) {
  const questlines = () => [...root.querySelectorAll(".questline:not([data-overdue='true'])")];
  const idOf = (card) => Number(card.dataset.habit);
  const rowsOf = (list) => [...list.querySelectorAll(":scope > [data-habit]")];
  const slot = document.createElement("li");
  slot.className = "drop-slot";
  /**
   * Where it would land: { node, questlineId }, the questline or panel that lights up; or
   * { list, row, before }, its row in that list and the one it goes before, null for last. Null
   * for nowhere new.
   */
  let target = null;

  function aim(card, under, y) {
    const id = idOf(card);
    const now = questlineOf(id);
    const line = questlines().find((node) => node.contains(under));
    if (line) return Number(line.dataset.id) === now ? null : { node: line, questlineId: Number(line.dataset.id) };
    const list = lists.find((each) => each.closest(".panel").contains(under));
    if (!list) return null;
    if (card.closest(".questline")) return { node: list.closest(".panel"), questlineId: null };
    // A habit that isn't due today has no place in today's list, and a folded list shows none.
    const rows = rowsOf(list);
    const at = rows.findIndex((row) => idOf(row) === id);
    if (at < 0 || list.closest("details:not([open])")) return null;
    // Before the first row whose middle is below the pointer. The slot is in the list while this
    // is measured, which is what keeps it still: a row pushed down by the slot stays below it.
    const before = rows.find((row, i) => {
      const { top, height } = row.getBoundingClientRect();
      return i !== at && y < top + height / 2;
    }) ?? null;
    return before === (rows[at + 1] ?? null) ? null : { list, row: rows[at], before };
  }

  function mark(next) {
    target?.node?.classList.remove("drop-target");
    target = next;
    target?.node?.classList.add("drop-target");
    if (!target?.list) {
      slot.remove();
    } else if (slot.parentNode !== target.list || slot.nextElementSibling !== target.before) {
      target.list.insertBefore(slot, target.before);
    }
  }

  dragCards(root, {
    pick(pressed) {
      const card = pressed.closest("[data-habit]");
      // While it is edited its row is a form.
      if (!card || card.matches(".editing")) return null;
      // A press on a button is the button's, but under Today's habits the whole row is one.
      const control = pressed.closest("button, a, input, select");
      return control && !control.matches(".task") ? null : card;
    },
    // Every questline that takes it lights up: that is where a habit can go.
    start(card) {
      slot.style.height = `${card.getBoundingClientRect().height}px`;
      root.classList.add("dragging-habit");
    },
    over: (card, under, y) => mark(aim(card, under, y)),
    end(card, dropped) {
      const landed = dropped && target;
      // The row takes the slot's place at once, so it doesn't jump back while the move is saved.
      if (landed?.list) slot.replaceWith(landed.row);
      mark(null);
      root.classList.remove("dragging-habit");
      if (landed?.list) place(idOf(card), landed.before && idOf(landed.before));
      else if (landed) move(idOf(card), landed.questlineId);
    },
  });

  root.addEventListener("keydown", (event) => {
    const card = event.target.closest("[data-habit]");
    if (!card || card.matches(".editing") || event.ctrlKey || event.metaKey) return;
    if (event.altKey && (event.key === "ArrowUp" || event.key === "ArrowDown")) {
      const list = lists.find((each) => each === card.parentNode);
      if (!list) return;
      event.preventDefault();
      const rows = rowsOf(list);
      const at = rows.indexOf(card);
      const to = event.key === "ArrowUp" ? at - 1 : at + 1;
      if (to < 0 || to >= rows.length) return;
      const before = event.key === "ArrowUp" ? rows[to] : rows[to + 1];
      place(idOf(card), before ? idOf(before) : null);
      return;
    }
    if (event.key.toLowerCase() !== "q" || event.altKey) return;
    if (event.target !== card && !event.target.matches(".task")) return;
    const stops = [null, ...questlines().map((node) => Number(node.dataset.id))];
    if (stops.length === 1) return;
    event.preventDefault();
    move(idOf(card), stops[(stops.indexOf(questlineOf(idOf(card))) + 1) % stops.length]);
  });
}
