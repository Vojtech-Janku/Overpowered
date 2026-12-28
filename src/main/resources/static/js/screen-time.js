// How long the player has been active on the site today, on this device, and the reminder every 20
// minutes of it. The count stays in the browser: the server never learns it.

const KEY = "overpowered.screenTime";
const REMIND_EVERY_MS = 20 * 60_000;
// A tap, a scroll or a key counts as being here for this long. A page left open does not.
const ACTIVE_FOR_MS = 60_000;
// The reminder waits until the player has paused for this long: never in mid-word or mid-drag.
const PAUSE_MS = 3_000;

/** Whose day is counted, as in the last status: "Archie 2026-12-28". */
let day = null;
/** ms: active today. reminded: how many reminders today has had. */
let spent = { day: null, ms: 0, reminded: 0 };
let lastInput = 0;
let lastTick = 0;
let pressed = false;
let exercising = false;
let reminding = false;

/** Called with every status, so the count starts again on the player's new day. */
export function countScreenTimeOf(status) {
  day = `${status.displayName} ${status.today}`;
}

/** An exercise in the Monastery is time away from the screen: it doesn't count, and nothing interrupts it. */
export function pauseScreenTime(paused) {
  exercising = paused;
  lastInput = Date.now();
}

/**
 * Starts counting on this page. {@code refresh} loads the status again: a page may have been open
 * since yesterday. {@code remind} shows the reminder and resolves once it is closed.
 */
export function trackScreenTime({ refresh, remind }) {
  lastInput = lastTick = Date.now();
  const active = () => { lastInput = Date.now(); };
  for (const type of ["pointerdown", "keydown", "wheel", "scroll"]) {
    document.addEventListener(type, active, { capture: true, passive: true });
  }
  document.addEventListener("pointerdown", () => { pressed = true; }, true);
  for (const type of ["pointerup", "pointercancel"]) {
    document.addEventListener(type, () => { pressed = false; active(); }, true);
  }
  setInterval(() => tick(refresh, remind), 1_000);
}

async function tick(refresh, remind) {
  const now = Date.now();
  // A laptop that slept, or a tab in the background, whose timers run late.
  const passed = Math.min(Math.max(now - lastTick, 0), 5_000);
  lastTick = now;
  if (document.hidden || exercising || reminding) return;
  if (pressed) lastInput = now;
  load();
  if (now - lastInput < ACTIVE_FOR_MS) {
    spent.ms += passed;
    save();
  }
  if (!due()) return;
  reminding = true;
  try {
    await refresh();
    load();
    if (!due()) return;
    spent.reminded = Math.floor(spent.ms / REMIND_EVERY_MS);
    save();
    await remind(spent.reminded * REMIND_EVERY_MS / 60_000);
    lastInput = Date.now();
  } finally {
    reminding = false;
  }
}

function due() {
  return Math.floor(spent.ms / REMIND_EVERY_MS) > spent.reminded && !pressed && Date.now() - lastInput >= PAUSE_MS;
}

/** Another tab may have counted on. */
function load() {
  try {
    spent = JSON.parse(localStorage.getItem(KEY)) ?? spent;
  } catch {
    // storage switched off, or something else under the key: this page counts for itself
  }
  if (spent.day !== day) spent = { day, ms: 0, reminded: 0 };
}

function save() {
  try {
    localStorage.setItem(KEY, JSON.stringify(spent));
  } catch {
    // storage switched off: the count above lasts until the page is closed
  }
}
