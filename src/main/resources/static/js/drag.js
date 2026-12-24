// Picking up a card and carrying it: what every drag in the Dungeon shares.
//
// Pointer events, not the HTML drag-and-drop API: that one doesn't work under a finger. The card
// itself is the handle, with nothing drawn on it: a mouse just drags it; a finger presses and
// holds it for a moment first, because a finger that moves at once is scrolling the page. While
// it is dragged the card stays where it was, dimmed, and a copy follows the pointer. Nothing in a
// list moves until the drop: a finger's pointer events belong to the element it went down on, and
// moving that element mid-drag can end the drag.

/** Pixels the pointer travels before a press becomes a drag. */
const THRESHOLD = 6;
/** Milliseconds a finger rests on a card before the card comes loose. */
const HOLD = 350;
/** Close to the top or bottom edge of the window, the page scrolls under the drag. */
const EDGE = 56;
const SCROLL_STEP = 14;

/**
 * Lets the cards in {@code root} be picked up. Returns whether one is in the air, as a function.
 *
 * {@code pick(target)} is the card that a press on this element picks up, or null for none.
 * {@code start(card)}: it has come loose.
 * {@code over(card, under, y)}: the pointer is over the element {@code under} (null outside the
 * window) at height {@code y}. Returns true where resting is not asking for the page to scroll.
 * {@code end(card, dropped)}: let go here, or with {@code dropped} false given up (Escape, or the
 * browser took the pointer). The copy is gone by then.
 */
export function dragCards(root, { pick, start, over, end }) {
  let drag = null;

  root.addEventListener("pointerdown", (event) => {
    if (drag || event.button !== 0) return;
    const card = pick(event.target);
    if (!card) return;
    drag = { card, pointerId: event.pointerId, startX: event.clientX, startY: event.clientY,
      x: event.clientX, y: event.clientY, active: false, held: event.pointerType !== "mouse" };
    if (drag.held) {
      drag.hold = setTimeout(() => {
        loosen();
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
  root.addEventListener("contextmenu", (event) => {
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
    const travelled = Math.hypot(drag.x - drag.startX, drag.y - drag.startY) >= THRESHOLD;
    drag.travelled ||= travelled;
    if (!drag.active) {
      if (!travelled) return;
      // A finger that moves before the hold is over is scrolling.
      if (drag.held) return letGo(false);
      loosen();
    }
    event.preventDefault();
    place();
  }

  function loosen() {
    const { card } = drag;
    const box = card.getBoundingClientRect();
    drag.active = true;
    drag.offsetX = drag.startX - box.left;
    drag.offsetY = drag.startY - box.top;
    drag.ghost = card.cloneNode(true);
    drag.ghost.classList.add("drag-ghost");
    drag.ghost.removeAttribute("data-drag");
    drag.ghost.inert = true;
    drag.ghost.style.width = `${box.width}px`;
    document.body.append(drag.ghost);
    card.classList.add("dragging");
    getSelection()?.removeAllRanges();
    start(card);
    drag.frame = requestAnimationFrame(tick);
  }

  /** Scrolls while the pointer rests near an edge: the lists can be taller than a phone's screen. */
  function tick() {
    if (!drag?.active) return;
    // The top bar stays on screen over the page: the top edge starts under it.
    const bar = document.querySelector(".topbar");
    const top = bar && getComputedStyle(bar).position !== "static" ? Math.max(0, bar.getBoundingClientRect().bottom) : 0;
    const by = drag.resting ? 0 : drag.y < top + EDGE ? -SCROLL_STEP : drag.y > innerHeight - EDGE ? SCROLL_STEP : 0;
    if (by) {
      scrollBy(0, by);
      place();
    }
    drag.frame = requestAnimationFrame(tick);
  }

  /** Moves the copy under the pointer, and says what is under it now. */
  function place() {
    const { card, ghost, x, y } = drag;
    ghost.style.transform = `translate(${x - drag.offsetX}px, ${y - drag.offsetY}px)`;
    drag.resting = over(card, document.elementFromPoint(x, y), y) === true;
  }

  function onUp(event) {
    if (event.pointerId !== drag.pointerId) return;
    // Let go over the card itself, a drag ends in a click on it: not a press of the button it may be.
    // A finger that only held it, without moving, did mean the press.
    if (drag.active && drag.travelled) swallowClick();
    letGo(true);
  }

  function swallowClick() {
    const swallow = (event) => {
      event.preventDefault();
      event.stopPropagation();
    };
    document.addEventListener("click", swallow, { capture: true, once: true });
    setTimeout(() => document.removeEventListener("click", swallow, true));
  }

  function cancel() {
    letGo(false);
  }

  function onKey(event) {
    if (event.key !== "Escape" || !drag.active) return;
    event.preventDefault();
    letGo(false);
  }

  function letGo(dropped) {
    document.removeEventListener("pointermove", onMove);
    document.removeEventListener("pointerup", onUp);
    document.removeEventListener("pointercancel", cancel);
    document.removeEventListener("keydown", onKey, true);
    clearTimeout(drag.hold);
    const { card, active, ghost, frame } = drag;
    drag = null;
    if (!active) return;
    cancelAnimationFrame(frame);
    ghost.remove();
    card.classList.remove("dragging");
    end(card, dropped);
  }

  return () => drag !== null;
}
