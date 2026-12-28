// A soft bell, made in the browser: there is no recording to load.

/** The tones of the bell: the pitch in Hz, how loud, and how many seconds it takes to fade. */
const TONES = [[396, 0.2, 5], [398, 0.12, 5], [1093, 0.07, 2.6], [2138, 0.025, 1.2]];

/**
 * Gets a bell ready and returns the function that rings it, once. A browser allows sound only after
 * a tap or a key, so call this from one, however much later the bell is to ring. Where there is no
 * sound to be had, nothing rings and nothing else goes wrong.
 */
export function readyBell() {
  let context;
  try {
    context = new AudioContext();
  } catch {
    return () => {};
  }
  return () => {
    // A phone may have put it to sleep in the meantime.
    context.resume().then(() => strike(context)).catch(() => {});
  };
}

function strike(context) {
  const now = context.currentTime;
  let ringing = TONES.length;
  for (const [pitch, loudness, seconds] of TONES) {
    const tone = context.createOscillator();
    const volume = context.createGain();
    tone.frequency.value = pitch;
    volume.gain.setValueAtTime(0, now);
    volume.gain.linearRampToValueAtTime(loudness, now + 0.012);
    volume.gain.exponentialRampToValueAtTime(0.0001, now + seconds);
    tone.connect(volume).connect(context.destination);
    tone.start(now);
    tone.stop(now + seconds);
    tone.addEventListener("ended", () => { if (--ringing === 0) context.close(); });
  }
}
