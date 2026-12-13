// The one-line form that creates a habit or a quest: a title, a difficulty and the stats it
// trains. Creating either must be lightning fast (spec, Activities), so everything has a
// default: one difficulty is picked and the class's main stat is ticked. Type, press Enter.

import { copy } from "/js/copy.js";
import { el, messageFor, toast } from "/js/ui.js";

const DIFFICULTIES = ["EASY", "MEDIUM", "HARD"];

/**
 * {@code name} tells the forms on a page apart ("quest", "habit"); {@code stats} is the
 * status's stat list (code and full name); {@code send(body)} posts { title, difficulty, stats? }
 * and resolves when it is saved. Errors are shown as a toast, using {@code errors} by status.
 *
 * To edit an existing habit, pass it as {@code initial}: the form starts with its title,
 * difficulty and stats, keeps them after saving, and gets a cancel button ({@code onCancel},
 * also on Escape). {@code buttonText} replaces the "Add" on the submit button.
 */
export function activityForm({ name, label, buttonLabel, buttonText, mainStat, stats, errors, send, initial, onCancel }) {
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

  const form = el("form", {
    className: "quick",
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
      button.disabled = true;
      try {
        await send(body);
        if (initial) return; // an edit is done: the page shows the habit as it is now
        // Difficulty and stats stay as they were: the next one is often of the same kind.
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
  cancel ? el("span", { className: "buttons" }, cancel, button) : button);
  if (onCancel) {
    form.addEventListener("keydown", (event) => {
      if (event.key === "Escape") onCancel();
    });
  }
  return form;
}
