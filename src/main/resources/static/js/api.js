// JSON calls to the backend for the logged-in pages. No framework, no build step.
//
// Every call resolves to the parsed JSON body (or null for an empty one) and throws an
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
  const text = await res.text();
  return { status: res.status, body: text ? JSON.parse(text) : null };
}

const bodyOf = (response) => response.body;

export const api = {
  get: (url) => request("GET", url).then(bodyOf),
  post: (url, body) => request("POST", url, body).then(bodyOf),
  put: (url, body) => request("PUT", url, body).then(bodyOf),
  patch: (url, body) => request("PATCH", url, body).then(bodyOf),
  delete: (url) => request("DELETE", url).then(bodyOf),
  /** Like post, but resolves to { status, body }: for when 200 and 201 mean different things. */
  postWithStatus: (url, body) => request("POST", url, body),
};

/**
 * A new clientRequestId (story 1: idempotent submission). crypto.randomUUID() exists only in
 * a secure context (https, or localhost); a phone opening http://192.168.x.x:8080 has
 * crypto.getRandomValues() but not randomUUID(), so build the same random (version 4) UUID
 * from 16 random bytes there.
 */
export function newRequestId() {
  if (crypto.randomUUID) return crypto.randomUUID();
  const bytes = crypto.getRandomValues(new Uint8Array(16));
  bytes[6] = (bytes[6] & 0x0f) | 0x40; // version 4
  bytes[8] = (bytes[8] & 0x3f) | 0x80; // RFC 9562 variant
  const hex = [...bytes].map((b) => b.toString(16).padStart(2, "0")).join("");
  return `${hex.slice(0, 8)}-${hex.slice(8, 12)}-${hex.slice(12, 16)}-${hex.slice(16, 20)}-${hex.slice(20)}`;
}
