// Dragging quest cards: into a questline, out of one, to sleep and awake again, and into an order.
//
// Pointer events, not the HTML drag-and-drop API: that one doesn't work under a finger. The card
// itself is the handle, with nothing drawn on it: a mouse just drags it; a finger presses and
// holds it for a moment first, because a finger that moves at once is scrolling the page. While
// it is dragged the card stays where it was, dimmed; a copy follows the pointer and a slot shows where
// it would land. Nothing in the list moves until the drop: a finger's pointer events belong to
// the element it went down on, and moving that element mid-drag can end the drag.
//
// From the keyboard: focus the card, then arrow up and down, through the questlines, on to the
// loose list and into the dormant quests.
//
// Besides the lists there are spots (the wager's coin, the moon): hidden until a card is in the
// air, and a card dropped on one is handed over instead of moved. From the keyboard: its key.
//
// A folded questline (data-folded="true") and the closed dormant quests show their head alone: a
// card dropped on it goes in last, and the keyboard passes it by, as its cards can't be seen.

/** Pixels the pointer travels before a press becomes a drag. */
const THRESHOLD = 6;
/** Milliseconds a finger rests on a card before the card comes loose. */
const HOLD = 350;
/** Close to the top or bottom edge of the window, the page scrolls under the drag. */
const EDGE = 56;
const SCROLL_STEP = 14;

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
  let drag = null;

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

  panel.addEventListener("pointerdown", (event) => {
    if (drag || event.button !== 0) return;
    const card = event.target.closest(".row[data-drag]");
    if (!card) return;
    // On a button, a press is the button's.
    if (event.target.closest("button, a, input, select")) return;
    drag = { card, pointerId: event.pointerId, startX: event.clientX, startY: event.clientY,
      x: event.clientX, y: event.clientY, active: false, target: null, held: event.pointerType !== "mouse" };
    if (drag.held) {
      drag.hold = setTimeout(() => {
        start();
        place();
        navigator.vibrate?.(10);
      }, HOLD);
    }
    document.addEventListener("pointermove", onMove);
    document.addEventListener("pointerup", onUp);
    document.addEventListener("pointercancel", cancel);
    document.addEventListener("keydown", onKey, true);
  });
  // A long press would otherwise open the browser's menu in the middle of a drag.
  panel.addEventListener("contextmenu", (event) => {
    if (drag) event.preventDefault();
  });
  // Once a card is loose under a finger, the finger moves the card, not the page.
  document.addEventListener("touchmove", (event) => {
    if (drag?.active) event.preventDefault();
  }, { passive: false });

  function onMove(event) {
    if (event.pointerId !== drag.pointerId) return;
    drag.x = event.clientX;
    drag.y = event.clientY;
    if (!drag.active) {
      if (Math.hypot(drag.x - drag.startX, drag.y - drag.startY) < THRESHOLD) return;
      // A finger that moves before the hold is over is scrolling.
      if (drag.held) return end();
      start();
    }
    event.preventDefault();
    place();
  }

  function start() {
    const { card } = drag;
    const box = card.getBoundingClientRect();
    drag.active = true;
    for (const spot of spots) spot.node.hidden = !spot.ready(card.dataset.status);
    drag.offsetX = drag.startX - box.left;
    drag.offsetY = drag.startY - box.top;
    drag.ghost = card.cloneNode(true);
    drag.ghost.classList.add("drag-ghost");
    drag.ghost.removeAttribute("data-drag");
    drag.ghost.inert = true;
    drag.ghost.style.width = `${box.width}px`;
    drag.slot = document.createElement("li");
    drag.slot.className = "drop-slot";
    drag.slot.style.height = `${box.height}px`;
    document.body.append(drag.ghost);
    card.classList.add("dragging");
    panel.classList.add("dragging-quest");
    getSelection()?.removeAllRanges();
    drag.frame = requestAnimationFrame(tick);
  }

  /** Scrolls while the pointer rests near an edge: the lists can be taller than a phone's screen. */
  function tick() {
    if (!drag?.active) return;
    // The top bar stays on screen over the page: the top edge starts under it.
    const bar = document.querySelector(".topbar");
    const top = bar && getComputedStyle(bar).position !== "static" ? Math.max(0, bar.getBoundingClientRect().bottom) : 0;
    // Resting on a spot is not asking for the page to scroll.
    const by = drag.spot ? 0 : drag.y < top + EDGE ? -SCROLL_STEP : drag.y > innerHeight - EDGE ? SCROLL_STEP : 0;
    if (by) {
      scrollBy(0, by);
      place();
    }
    drag.frame = requestAnimationFrame(tick);
  }

  /** Moves the copy under the pointer and the slot to where the card would land. */
  function place() {
    const { card, ghost, slot, x, y } = drag;
    ghost.style.transform = `translate(${x - drag.offsetX}px, ${y - drag.offsetY}px)`;

    // Over a questline or the dormant quests: into them. Anywhere else in the panel: the loose
    // list. Outside: nowhere.
    const under = document.elementFromPoint(x, y);
    drag.spot = spots.find((spot) => spot.node.contains(under));
    for (const spot of spots) spot.node.classList.toggle("drop-target", spot === drag.spot);
    const inPanel = under !== null && panel.contains(under);
    const box = inPanel ? under.closest(".questline, .dormant") : null;
    const list = box ? box.querySelector(":scope > ul.rows") : inPanel ? loose : null;
    for (const marked of panel.querySelectorAll(".drop-target")) marked.classList.remove("drop-target");
    if (!list) {
      slot.remove();
      drag.target = null;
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
      drag.target = null;
      return;
    }
    const at = before ?? endOf(list);
    if (slot.parentNode !== list || slot.nextElementSibling !== at) list.insertBefore(slot, at);
    drag.target = { home: homeOf(list), beforeId: before ? Number(before.dataset.id) : null };
  }

  function onUp(event) {
    if (event.pointerId !== drag.pointerId) return;
    const { card, slot, target, active, spot } = drag;
    // The card takes the slot's place at once, so it doesn't jump back while the move is saved.
    if (active && target && slot.parentNode) slot.replaceWith(card);
    end();
    if (active && spot) spot.drop(Number(card.dataset.id));
    else if (active && target) move(Number(card.dataset.id), target.home, target.beforeId);
  }

  function cancel() {
    end();
  }

  function onKey(event) {
    if (event.key !== "Escape" || !drag.active) return;
    event.preventDefault();
    end();
  }

  function end() {
    document.removeEventListener("pointermove", onMove);
    document.removeEventListener("pointerup", onUp);
    document.removeEventListener("pointercancel", cancel);
    document.removeEventListener("keydown", onKey, true);
    clearTimeout(drag.hold);
    if (drag.active) {
      cancelAnimationFrame(drag.frame);
      for (const { node } of spots) {
        node.hidden = true;
        node.classList.remove("drop-target");
      }
      drag.ghost.remove();
      drag.slot.remove();
      drag.card.classList.remove("dragging");
      panel.classList.remove("dragging-quest");
      for (const marked of panel.querySelectorAll(".drop-target")) marked.classList.remove("drop-target");
    }
    drag = null;
  }

  // The keyboard's way: arrows on a focused card step it through its list, then into the next one.
  panel.addEventListener("keydown", async (event) => {
    const card = event.target;
    if (!card.matches?.(".row[data-drag]") || drag) return;
    const spot = !event.ctrlKey && !event.metaKey && !event.altKey
      && spots.find(({ key, ready }) => key === event.key.toLowerCase() && ready(card.dataset.status));
    if (spot) {
      event.preventDefault();
      spot.drop(Number(card.dataset.id));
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
