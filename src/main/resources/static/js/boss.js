// The boss of the week in the raid panel. A boss with art has three pictures of the same size:
// resting, attacking and taking damage (img/bosses/<boss>/idle|attack|hit.webp). All three are
// in the page at once, stacked, and data-pose on the stage says which one shows, so a change of
// pose never waits for a download.

import { el } from "/js/ui.js";

/** The bosses that have their three pictures so far. Add the code here when new art arrives. */
const WITH_ART = new Set(["CORRECTOR", "PALE_WEAVE", "SEALED_KNIGHT"]);
const POSES = ["idle", "attack", "hit"];

const ATTACK_MS = 1100;
const HIT_MS = 1300;

const reducedMotion = matchMedia("(prefers-reduced-motion: reduce)");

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

let attackTimer;

/**
 * Every few seconds an active boss strikes out, so the raid feels alive. Only for the stage on
 * the page now, only while the page is visible, and not with reduced motion.
 */
export function animateBoss(stage) {
  clearTimeout(attackTimer);
  if (!stage || reducedMotion.matches) return;
  const next = () => {
    attackTimer = setTimeout(() => {
      if (!stage.isConnected || stage.dataset.status !== "ACTIVE") return;
      if (!document.hidden && stage.dataset.pose === "idle") show(stage, "attack", ATTACK_MS);
      next();
    }, 7000 + Math.random() * 6000);
  };
  next();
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
