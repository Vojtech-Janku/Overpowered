// The class skills' emblems: a small picture on each skill's button, drawn in its colour by CSS
// (app.css, section Class skill). Each is a few shapes on a 24 x 24 grid: "fill" shapes are solid,
// "line" shapes are strokes.

const SVG = "http://www.w3.org/2000/svg";

const EMBLEMS = {
  // A greatsword driven point first into the ground, the ground breaking under it.
  DEVASTATING_BLOW: [
    ["fill", "M12 1.6a1.5 1.5 0 1 1 0 3 1.5 1.5 0 0 1 0-3Z"],
    ["fill", "M11.2 4.2h1.6v3h-1.6Z"],
    ["fill", "M6.5 7.1h11l-1.2 1.8H7.7Z"],
    ["fill", "M10.3 8.9h3.4l-.2 8.3L12 19.4l-1.5-2.2Z"],
    ["line", "M12 19.6l-1.6 2.6M12 19.6l1.9 2.3M12 19.6l-4.6.6M12 19.6l4.7.7M7.2 18.1l-3 .8M16.8 18.1l3 .8"],
  ],
  // A star, and a bolt falling from it.
  ASTRAL_BOLT: [
    ["fill", "M17 1.5l1.1 3.4 3.4 1.1-3.4 1.1L17 10.5l-1.1-3.4-3.4-1.1 3.4-1.1Z"],
    ["fill", "M13.6 8.4l-4 5.1h3.3l-6.6 9 2.1-6.4H5.2l3.6-7.7Z"],
    ["fill", "M21 13.2a.9.9 0 1 1 0 1.8.9.9 0 0 1 0-1.8ZM4.5 3.6a.8.8 0 1 1 0 1.6.8.8 0 0 1 0-1.6Z"],
  ],
  // A war horn, and its call going out.
  INSPIRING_SHOUT: [
    ["fill", "M2.6 17.4c4.2.4 8.2-1.6 10.6-6.3l3.6 2.2c-2.8 5.2-8.4 7.6-14 6.4Z"],
    ["fill", "M13 10.6l4.4 2.7.9-1.6-4.3-2.8Z"],
    ["line", "M17.4 7.2c1.3.9 2 2.4 1.8 4M19.2 4.6c2.3 1.6 3.4 4.2 3 6.9M15.2 9.2c.7.4 1 1.1.9 1.9"],
  ],
};

/** The emblem of a skill, as an SVG element; an empty one for a skill without its own. */
export function skillEmblem(code) {
  const svg = document.createElementNS(SVG, "svg");
  svg.setAttribute("viewBox", "0 0 24 24");
  svg.setAttribute("aria-hidden", "true");
  for (const [kind, d] of EMBLEMS[code] ?? []) {
    const path = document.createElementNS(SVG, "path");
    path.setAttribute("d", d);
    path.setAttribute("class", kind);
    svg.append(path);
  }
  return svg;
}
