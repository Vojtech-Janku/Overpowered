// The one-line form that creates a habit or a quest: a title, a difficulty and the stats it
// trains, and for a habit the days it is due. Creating either must be lightning fast (spec,
// Activities), so everything has a default: one difficulty is picked, the class's main stat is
// ticked and a habit is due every day. Type, press Enter.

import { copy } from "/js/copy.js";
import { el, messageFor, toast } from "/js/ui.js";

const DIFFICULTIES = ["EASY", "MEDIUM", "HARD"];
const WEEK = ["MONDAY", "TUESDAY", "WEDNESDAY", "THURSDAY", "FRIDAY", "SATURDAY", "SUNDAY"];
const WEEKDAYS = WEEK.slice(0, 5);
const WEEKEND = WEEK.slice(5);

/** A habit's days for its row: nothing for every day, a name for weekdays or weekend, else "Mo We Fr". */
export function daysLabel(days) {
  const same = (list) => days.length === list.length && list.every((day) => days.includes(day));
  if (same(WEEK)) return "";
  if (same(WEEKDAYS)) return copy.days.weekdays;
  if (same(WEEKEND)) return copy.days.weekend;
  return WEEK.filter((day) => days.includes(day)).map((day) => copy.days.short[day]).join(" ");
}

/**
 * {@code name} tells the forms on a page apart ("quest", "habit"); {@code stats} is the
 * status's stat list (code and full name); {@code send(body)} posts { title, difficulty, stats? }
 * and resolves when it is saved. Errors are shown as a toast, using {@code errors} by status.
 *
 * {@code withDays} adds a habit's days: seven toggles and quick picks (weekdays, weekend, every
 * day); the body then carries {@code days}, and the form refuses to send none.
 *
 * {@code slot} is one more control, placed after the stat toggles (the quest form's questline
 * choice); {@code extend(body)} may add its value to the body before it is sent.
 *
 * To edit an existing habit, pass it as {@code initial}: the form starts with its title,
 * difficulty, stats and days, keeps them after saving, and gets a cancel button ({@code onCancel},
 * also on Escape). {@code buttonText} replaces the "Add" on the submit button.
 */
export function activityForm({ name, label, buttonLabel, buttonText, mainStat, stats, errors, send, initial, onCancel,
                               withDays, slot, extend }) {
  const title = el("input", {
    name: "title",
    required: true,
    maxLength: 64,
    autocomplete: "off",
    placeholder: label,
    enterKeyHint: "done",
    value: initial?.title ?? "",
  });
  const button = el("button", { type: "submit", className: "add", ariaLabel: buttonLabel }, buttonText ?? copy.dungeon.add);
  const cancel = onCancel
    ? el("button", { type: "button", className: "ghost", onclick: onCancel }, copy.dungeon.cancel)
    : null;

  const startDifficulty = initial?.difficulty ?? DIFFICULTIES[0];
  const difficulty = el("fieldset", { className: "seg" },
    el("legend", { className: "sr-only" }, copy.difficulty.legend),
    DIFFICULTIES.map((code) => el("label", {},
      el("input", { type: "radio", name: `${name}-difficulty`, value: code, checked: code === startDifficulty }),
      el("span", {}, copy.difficulty[code]))));

  const startStats = initial?.stats ?? [mainStat];
  const toggles = el("fieldset", { className: "toggles" },
    el("legend", { className: "sr-only" }, copy.statLegend),
    stats.map((stat) => el("label", { title: stat.name, dataset: { stat: stat.code } },
      el("input", { type: "checkbox", name: `${name}-stat`, value: stat.code, checked: startStats.includes(stat.code) }),
      el("span", {}, stat.code))));

  const days = withDays ? dayPicker(name, initial?.days ?? WEEK) : null;

  const form = el("form", {
    className: withDays ? "quick with-days" : "quick",
    ariaLabel: label,
    onsubmit: async (event) => {
      event.preventDefault();
      const text = title.value.trim();
      if (!text) return;
      const body = {
        title: text,
        difficulty: form.querySelector(`input[name="${name}-difficulty"]:checked`).value,
      };
      const ticked = [...form.querySelectorAll(`input[name="${name}-stat"]:checked`)].map((box) => box.value);
      // None ticked means the class's main stat, on the server's side.
      if (ticked.length) body.stats = ticked;
      extend?.(body);
      if (withDays) {
        // In week order: the boxes are.
        body.days = [...form.querySelectorAll(`input[name="${name}-day"]:checked`)].map((box) => box.value);
        if (!body.days.length) {
          toast(copy.days.none, "error");
          return;
        }
      }
      button.disabled = true;
      try {
        await send(body);
        if (initial) return; // an edit is done: the page shows the habit as it is now
        // Difficulty, stats and days stay as they were: the next one is often of the same kind.
        title.value = "";
        title.focus();
      } catch (error) {
        toast(messageFor(error, errors), "error");
      } finally {
        button.disabled = false;
      }
    },
  },
  el("label", { className: "quick-title" }, el("span", { className: "sr-only" }, label), title),
  difficulty,
  toggles,
  slot,
  days,
  cancel ? el("span", { className: "buttons" }, cancel, button) : button);
  if (onCancel) {
    form.addEventListener("keydown", (event) => {
      if (event.key === "Escape") onCancel();
    });
  }
  return form;
}

/** Seven day toggles, Monday first, and the quick picks that set them all at once. */
function dayPicker(name, start) {
  const boxes = WEEK.map((day) => el("input", {
    type: "checkbox",
    name: `${name}-day`,
    value: day,
    ariaLabel: copy.days.full[day],
    checked: start.includes(day),
  }));
  const pick = (picked) => boxes.forEach((box) => { box.checked = picked.includes(box.value); });
  const picks = [[copy.days.weekdays, WEEKDAYS], [copy.days.weekend, WEEKEND], [copy.days.everyDay, WEEK]];
  return el("div", { className: "day-picker" },
    el("fieldset", { className: "toggles days" },
      el("legend", { className: "sr-only" }, copy.days.legend),
      boxes.map((box) => el("label", { title: copy.days.full[box.value] },
        box, el("span", {}, copy.days.short[box.value])))),
    el("span", { className: "picks" },
      picks.map(([text, picked]) => el("button", { type: "button", className: "small ghost", onclick: () => pick(picked) },
        text))));
}
