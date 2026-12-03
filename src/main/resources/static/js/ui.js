// Small DOM helpers shared by the pages.

/**
 * Builds an element: el("li", { className: "habit" }, "Run 1 km", childElement).
 *
 * Strings become text nodes, never HTML. Habit titles, display names and guild names are
 * player input and are shown to other players; putting them into innerHTML would let a name
 * like <img src=x onerror=...> run a script in every guild member's browser (stored XSS).
 */
export function el(tag, props = {}, ...children) {
  const node = document.createElement(tag);
  for (const [key, value] of Object.entries(props)) {
    if (key === "dataset") Object.assign(node.dataset, value);
    else if (key.startsWith("on")) node.addEventListener(key.slice(2).toLowerCase(), value);
    else node[key] = value;
  }
  for (const child of children.flat()) {
    if (child === null || child === undefined || child === false) continue;
    node.append(child instanceof Node ? child : document.createTextNode(String(child)));
  }
  return node;
}
