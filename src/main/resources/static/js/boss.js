// The boss of the week in the raid panel. A boss with art has pictures of the same size: resting,
// attacking, taking damage and defeated (img/bosses/<boss>/idle|attack|hit|defeated.webp). Nothing
// makes a boss attack yet (whether bosses deal damage is an open question in the spec), so
// attack.webp waits. The pictures in use are in the page at once, stacked, and data-pose on the
// stage says which one shows, so a change of pose never waits for a download.

import { copy } from "/js/copy.js";
import { el } from "/js/ui.js";

/** The bosses that have pictures so far. Add the code here when new art arrives. */
const WITH_ART = new Set(["APPLAUSE", "CORRECTOR", "FLAGELLANT_SAINT", "LENDER_OF_DAYS", "PALE_WEAVE", "SEALED_KNIGHT",
  "TWEAKER"]);
/** Those that have the defeated picture too. Until then the hit one stands in for it, drained of colour. */
const WITH_DEFEATED_ART = new Set(["LENDER_OF_DAYS"]);
const POSES = ["idle", "hit", "defeated"];

const HIT_MS = 1300;
/** How long a skill's effect shows, and when in it the blow lands on the boss. */
const EFFECT_MS = 1100;
const LANDS_MS = 350;

/**
 * The stage for a raid, or null when its boss has no art yet. {@code previous} is the stage
 * already on the page: for the same boss it is kept and only updated, so nothing flickers when
 * the raid reloads after a hit. A beaten boss lies defeated until the next one comes.
 */
export function bossStage(raid, previous) {
  if (!WITH_ART.has(raid.bossCode)) return null;
  const folder = `/img/bosses/${raid.bossCode.toLowerCase().replaceAll("_", "-")}`;
  const stage = previous?.dataset.boss === raid.bossCode
    ? previous
    : el("div", { className: "boss-stage", ariaHidden: "true", dataset: { boss: raid.bossCode } },
        POSES.map((pose) => {
          const standsIn = pose === "defeated" && !WITH_DEFEATED_ART.has(raid.bossCode);
          return el("img", {
            src: `${folder}/${standsIn ? "hit" : pose}.webp`,
            alt: "",
            className: standsIn ? "stand-in" : "",
            dataset: { pose },
          });
        }));
  stage.dataset.status = raid.status;
  if (raid.status === "DEFEATED" || !stage.dataset.pose) stage.dataset.pose = restingPose(stage);
  return stage;
}

/** What the stage shows when nothing happens to the boss. */
function restingPose(stage) {
  return stage.dataset.status === "DEFEATED" ? "defeated" : "idle";
}

/**
 * Shows the boss taking the hit of {@code reward}: the hit picture, a shake and the damage rising,
 * coloured by whether it is physical or magical, with what the habit's streak added under it.
 */
export function bossHit(stage, { damage, streakDamage, magical }) {
  show(stage, "hit", HIT_MS);
  stage.classList.remove("struck");
  void stage.offsetWidth; // restarts the shake when two hits come quickly
  stage.classList.add("struck");
  const number = el("span", { className: "boss-damage", dataset: { kind: magical ? "magical" : "physical" } },
    `\u2212${damage}`,
    streakDamage ? el("small", {}, copy.reward.fromStreak(streakDamage)) : "");
  stage.append(number);
  setTimeout(() => number.remove(), HIT_MS + 200);
}

/**
 * Shows a class skill on the boss: a slash for the Devastating Blow, a falling bolt for the
 * Astral Bolt, a golden pulse for the Inspiring Shout (all drawn in CSS, by data-skill). A damage
 * skill then lands as the hit of {@code reward}.
 */
export function skillEffect(stage, code, reward) {
  const effect = el("span", { className: "skill-effect", dataset: { skill: code } });
  stage.append(effect);
  setTimeout(() => effect.remove(), EFFECT_MS);
  if (reward.damage > 0) setTimeout(() => bossHit(stage, reward), LANDS_MS);
}

const backToRest = new WeakMap();

/** Shows {@code pose} for {@code ms}, then the resting picture again, or the defeated one. */
function show(stage, pose, ms) {
  clearTimeout(backToRest.get(stage));
  stage.dataset.pose = pose;
  backToRest.set(stage, setTimeout(() => {
    stage.dataset.pose = restingPose(stage);
    stage.classList.remove("struck");
  }, ms));
}
