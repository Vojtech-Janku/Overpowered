// Every player-facing string of the pages lives here (PLAN.md: seed rows and copy.js only),
// so the tone can be edited without touching any logic.
//
// PLACEHOLDER WORDING: plain and neutral on purpose. The narrator's voice is the owner's to
// write in the day-6 tone pass (step 10).

export const copy = {
  register: {
    failed: (status) => `Registration failed (${status}).`,
    classesFailed: (status) => `Could not load the classes (${status}).`,
  },
  start: {
    title: "Starter habits",
    subtitle: "Your class's habits. Untick any you don't want.",
    button: "Start",
    noneTicked: "Keep at least one habit.",
    failed: "Could not load your starter habits.",
  },
  status: {
    loadFailed: "Could not load your status.",
  },
};
