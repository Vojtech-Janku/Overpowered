// The boss of the week in the raid panel. A boss with art has three pictures of the same size:
// resting, attacking and taking damage (img/bosses/<boss>/idle|attack|hit.webp). The page uses
// the resting and the hit ones; nothing makes a boss attack yet (whether bosses deal damage is an
// open question in the spec), so attack.webp waits. The pictures in use are in the page at once,
// stacked, and data-pose on the stage says which one shows, so a change of pose never waits for
// a download.

import { el } from "/js/ui.js";

/** The bosses that have their three pictures so far. Add the code here when new art arrives. */
const WITH_ART = new Set(["APPLAUSE", "CORRECTOR", "FLAGELLANT_SAINT", "PALE_WEAVE", "SEALED_KNIGHT", "TWEAKER"]);
const POSES = ["idle", "hit"];

const HIT_MS = 1300;
/** How long a skill's effect shows, and when in it the blow lands on the boss. */
const EFFECT_MS = 1100;
const LANDS_MS = 350;

/**
 * The stage for a raid, or null when its boss has no art yet. {@code previous} is the stage
 * already on the page: for the same boss it is kept and only updated, so nothing flickers when
 * the raid reloads after a hit. A defeated boss stays beaten.
 */
export function bossStage(raid, previous) {
  if (!WITH_ART.has(raid.bossCode)) return null;
  const folder = `/img/bosses/${raid.bossCode.toLowerCase().replaceAll("_", "-")}`;
  const stage = previous?.dataset.boss === raid.bossCode
    ? previous
    : el("div", { className: "boss-stage", ariaHidden: "true", dataset: { boss: raid.bossCode } },
        POSES.map((pose) => el("img", { src: `${folder}/${pose}.webp`, alt: "", dataset: { pose } })));
  stage.dataset.status = raid.status;
  if (raid.status === "DEFEATED") stage.dataset.pose = "hit";
  else if (!stage.dataset.pose) stage.dataset.pose = "idle";
  return stage;
}

/** Shows the boss taking {@code damage}: the hit picture, a shake and the number rising. */
export function bossHit(stage, damage) {
  show(stage, "hit", HIT_MS);
  stage.classList.remove("struck");
  void stage.offsetWidth; // restarts the shake when two hits come quickly
  stage.classList.add("struck");
  const number = el("span", { className: "boss-damage" }, `\u2212${damage}`);
  stage.append(number);
  setTimeout(() => number.remove(), HIT_MS + 200);
}

/**
 * Shows a class skill on the boss: a slash for the Devastating Blow, a falling bolt for the
 * Astral Bolt, a golden pulse for the Inspiring Shout (all drawn in CSS, by data-skill). A damage
 * skill then lands as a hit of {@code damage}.
 */
export function skillEffect(stage, code, damage) {
  const effect = el("span", { className: "skill-effect", dataset: { skill: code } });
  stage.append(effect);
  setTimeout(() => effect.remove(), EFFECT_MS);
  if (damage > 0) setTimeout(() => bossHit(stage, damage), LANDS_MS);
}

const backToIdle = new WeakMap();

/** Shows {@code pose} for {@code ms}, then the resting picture again (unless the boss is beaten). */
function show(stage, pose, ms) {
  clearTimeout(backToIdle.get(stage));
  stage.dataset.pose = pose;
  backToIdle.set(stage, setTimeout(() => {
    stage.dataset.pose = stage.dataset.status === "DEFEATED" ? "hit" : "idle";
    stage.classList.remove("struck");
  }, ms));
}
