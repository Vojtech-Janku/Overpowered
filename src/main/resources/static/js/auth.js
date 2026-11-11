// Shared helpers for the static pages. No framework, no build step.

/** Fetches a CSRF token for this session: { headerName, parameterName, token }. */
export async function getCsrf() {
  const res = await fetch("/api/auth/csrf", { credentials: "same-origin" });
  if (!res.ok) throw new Error(`CSRF token request failed: ${res.status}`);
  return res.json();
}

/** Puts the token into a hidden field so a plain HTML form POST (login, logout) passes CSRF. */
export async function addCsrfField(form) {
  const csrf = await getCsrf();
  const input = document.createElement("input");
  input.type = "hidden";
  input.name = csrf.parameterName;
  input.value = csrf.token;
  form.append(input);
}

/** POSTs JSON with the CSRF header. Returns the Response. */
export async function postJson(url, body) {
  const csrf = await getCsrf();
  return fetch(url, {
    method: "POST",
    credentials: "same-origin",
    headers: { "Content-Type": "application/json", [csrf.headerName]: csrf.token },
    body: JSON.stringify(body),
  });
}

/** Shows a message in the page's [data-message] element. */
export function showMessage(text, kind = "info") {
  const el = document.querySelector("[data-message]");
  el.textContent = text;
  el.dataset.kind = kind;
  el.hidden = !text;
}
