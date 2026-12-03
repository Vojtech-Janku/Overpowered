// JSON calls to the backend for the logged-in pages. No framework, no build step.
//
// Every call resolves to the parsed JSON body (or null for 204 No Content) and throws an
// ApiError for any other non-2xx status. fetch() itself only throws on network failure,
// so without this wrapper every caller would have to check res.ok by hand.

import { getCsrf } from "/js/auth.js";

/** A non-2xx answer. {@code problem} is the RFC 9457 body: { title, status, detail }. */
export class ApiError extends Error {
  constructor(status, problem) {
    super(problem.detail || problem.title || `Request failed (${status})`);
    this.status = status;
    this.problem = problem;
  }
}

async function request(method, url, body) {
  const headers = {};
  // GET needs no CSRF token; every state-changing method does. A fresh token per call,
  // because Spring issues a new one after login and a cached one would be stale.
  if (method !== "GET") {
    const csrf = await getCsrf();
    headers[csrf.headerName] = csrf.token;
  }
  if (body !== undefined) headers["Content-Type"] = "application/json";

  const res = await fetch(url, {
    method,
    credentials: "same-origin",
    headers,
    body: body === undefined ? undefined : JSON.stringify(body),
  });

  // The session is gone (or never existed): the API answers 401, see SecurityConfig.
  if (res.status === 401) {
    location.href = "/login.html";
    throw new ApiError(401, {});
  }
  if (!res.ok) {
    throw new ApiError(res.status, await res.json().catch(() => ({})));
  }
  return res.status === 204 ? null : res.json();
}

export const api = {
  get: (url) => request("GET", url),
  post: (url, body) => request("POST", url, body),
  patch: (url, body) => request("PATCH", url, body),
};
