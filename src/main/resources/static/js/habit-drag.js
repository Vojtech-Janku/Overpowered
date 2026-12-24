// Dragging a habit onto a questline: from then on it lasts as long as the questline does. Dragged
// from the questline back to either list of habits, it is a habit like any other again.
//
// From the keyboard: Q on a focused habit takes it to the next questline, and past the last one out.

import { dragCards } from "/js/drag.js";

/**
 * {@code root} holds it all. A habit is any {@code [data-habit]}, its id there: its row under
 * Today's habits (the button that ticks it), in the list of all habits, or in its questline.
 * A {@code .questline} has its id in data-id and takes habits unless it is data-overdue.
 * {@code panels} are where a habit is dropped to take it out.
 *
 * {@code questlineOf(habitId)} is the id of the questline it is in, or null.
 * {@code move(habitId, questlineId)} saves the move, null for out, and draws the lists again.
 */
export function habitDrag({ root, panels, questlineOf, move }) {
  const questlines = () => [...root.querySelectorAll(".questline:not([data-overdue='true'])")];
  const idOf = (card) => Number(card.dataset.habit);
  /** Where it would land: { node, questlineId }, or null for nowhere new. */
  let target = null;

  function aim(card, under) {
    const now = questlineOf(idOf(card));
    const line = questlines().find((node) => node.contains(under));
    if (line) return Number(line.dataset.id) === now ? null : { node: line, questlineId: Number(line.dataset.id) };
    const panel = now !== null && panels.find((node) => node.contains(under));
    return panel ? { node: panel, questlineId: null } : null;
  }

  function mark(next) {
    target?.node.classList.remove("drop-target");
    target = next;
    target?.node.classList.add("drop-target");
  }

  dragCards(root, {
    pick(pressed) {
      const card = pressed.closest("[data-habit]");
      // While it is edited its row is a form. Without a questline there is nowhere to take it.
      if (!card || card.matches(".editing") || questlines().length === 0) return null;
      // A press on a button is the button's, but under Today's habits the whole row is one.
      const control = pressed.closest("button, a, input, select");
      return control && !control.matches(".task") ? null : card;
    },
    // Every questline that takes it lights up: that is where a habit can go.
    start: () => root.classList.add("dragging-habit"),
    over: (card, under) => mark(aim(card, under)),
    end(card, dropped) {
      const landed = dropped && target;
      mark(null);
      root.classList.remove("dragging-habit");
      if (landed) move(idOf(card), landed.questlineId);
    },
  });

  root.addEventListener("keydown", (event) => {
    if (event.key.toLowerCase() !== "q" || event.ctrlKey || event.metaKey || event.altKey) return;
    const card = event.target.closest("[data-habit]");
    if (!card || (event.target !== card && !event.target.matches(".task"))) return;
    const stops = [null, ...questlines().map((node) => Number(node.dataset.id))];
    if (stops.length === 1) return;
    event.preventDefault();
    move(idOf(card), stops[(stops.indexOf(questlineOf(idOf(card))) + 1) % stops.length]);
  });
}
