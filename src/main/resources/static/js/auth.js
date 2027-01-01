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

/**
 * Logs a player in with a password they have just chosen: an ordinary form POST to Spring
 * Security's /login filter, the same request the login page sends. Spring answers with a redirect
 * to "/", the Dungeon. A fresh CSRF field, because the token must belong to this session.
 */
export async function logIn(username, password) {
  const login = document.createElement("form");
  login.method = "post";
  login.action = "/login";
  login.hidden = true;
  for (const [name, value] of Object.entries({ username, password })) {
    const input = document.createElement("input");
    input.name = name;
    input.value = value;
    login.append(input);
  }
  await addCsrfField(login);
  document.body.append(login);
  login.submit();
}

/** Has the form refuse two different passwords, checked on every keystroke. */
export function checkRepeated(password, repeated, message) {
  const check = () => repeated.setCustomValidity(
    repeated.value && repeated.value !== password.value ? message : "");
  password.addEventListener("input", check);
  repeated.addEventListener("input", check);
}

/** What the server has: { email, google }. What it hasn't, the pages don't mention. */
export async function loginOptions() {
  const res = await fetch("/api/auth/options").catch(() => null);
  return res?.ok ? res.json() : { email: false, google: false };
}

/**
 * Who has just come from Google and is no player yet: { email }, or null. The server sends them to
 * the register page with "?google".
 */
export async function waitingGoogle() {
  if (new URLSearchParams(location.search).get("google") !== "") return null;
  const res = await fetch("/api/auth/google").catch(() => null);
  const account = res?.ok ? await res.json() : null;
  return account?.waiting ? account : null;
}

/** Shows a message in the page's [data-message] element. */
export function showMessage(text, kind = "info") {
  const el = document.querySelector("[data-message]");
  el.textContent = text;
  el.dataset.kind = kind;
  el.hidden = !text;
  // It is at the top of the page, and the button that led to it may be a screen below.
  if (text) el.scrollIntoView({ block: "nearest" });
}
