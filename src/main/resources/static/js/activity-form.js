// The one-line form that creates a habit or a quest: a title, a difficulty and the stats it
// trains. Creating either must be lightning fast (spec, Activities), so everything has a
// default: one difficulty is picked and the class's main stat is ticked. Type, press Enter.

import { copy } from "/js/copy.js";
import { el, messageFor, toast } from "/js/ui.js";

const DIFFICULTIES = ["EASY", "MEDIUM", "HARD"];

/**
 * {@code name} tells the two forms on a page apart ("quest", "habit"); {@code stats} is the
 * status's stat list (code and full name); {@code send(body)} posts { title, difficulty, stats? }
 * and resolves when it is saved. Errors are shown as a toast, using {@code errors} by status.
 */
export function activityForm({ name, label, buttonLabel, mainStat, stats, errors, send }) {
  const title = el("input", {
    name: "title",
    required: true,
    maxLength: 64,
    autocomplete: "off",
    placeholder: label,
    enterKeyHint: "done",
  });
  const button = el("button", { type: "submit", className: "add", ariaLabel: buttonLabel }, copy.dungeon.add);

  const difficulty = el("fieldset", { className: "seg" },
    el("legend", { className: "sr-only" }, copy.difficulty.legend),
    DIFFICULTIES.map((code, i) => el("label", {},
      el("input", { type: "radio", name: `${name}-difficulty`, value: code, checked: i === 0 }),
      el("span", {}, copy.difficulty[code]))));

  const toggles = el("fieldset", { className: "toggles" },
    el("legend", { className: "sr-only" }, copy.statLegend),
    stats.map((stat) => el("label", { title: stat.name, dataset: { stat: stat.code } },
      el("input", { type: "checkbox", name: `${name}-stat`, value: stat.code, checked: stat.code === mainStat }),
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
  button);
  return form;
}
