# Accounts -> registering and logging in

A player needs an account so that the server can be the authority on their XP. Registering asks
for as little as possible, because every extra field is time taken from the first minute (see
[pitch](../product/pitch.md)).

## Rules

1. A player registers with a username, a password, a display name, a time zone and a class.
2. A username is 3 to 32 characters: letters, digits, underscore, dot and hyphen. It is stored
   in lower case, so "Ada" and "ada" are the same player.
3. A password is 8 to 72 characters. Only its hash is stored.
4. The time zone is a named zone such as `Europe/Prague`. An offset such as `+02:00` is
   rejected, because it does not know about summer time (see [time](time.md)).
5. The class must be one of the existing classes (see
   [classes](../progression/classes.md)).
6. Registering creates the player and nothing else. It does not log the player in and does not
   create any habit (see [starter habits](../habits/starter_habits.md)).
7. Logging in is a form with a username and a password. The session is kept in a cookie on the
   server's side. There are no tokens for the client to store.
8. Every request that changes something must carry a CSRF token. A page gets one from the
   server first.
9. Without a login, an API request is answered with 401 and a page request is sent to the login
   page.

## Numbers

| What | Value |
| --- | --- |
| Username | 3 to 32 characters |
| Password | 8 to 72 characters |
| Display name | up to 64 characters |

## Data

| Table | Columns | Rules |
| --- | --- | --- |
| `app_user` | `id`, `username`, `password_hash`, `display_name`, `timezone`, `class_code`, `created_at` | `username` is unique and lower case; `class_code` is required |

## API

| Endpoint | Body | Success | Errors |
| --- | --- | --- | --- |
| `POST /api/auth/register` | `{username, password, displayName, timezone, classCode}` | 201 with `{username, displayName, timezone}` | 400 a field is invalid, the time zone or the class is unknown; 409 the username is taken |
| `GET /api/auth/csrf` | none | `{headerName, parameterName, token}` | |
| `POST /login` | form fields `username`, `password`, `_csrf` | redirect to `/` | redirect to `/login.html?error` |
| `GET /api/me` | none | `{username, displayName, timezone}` | 401 |

Open to everyone without a login: the login and register pages, their styles and scripts,
`GET /api/auth/csrf`, `GET /api/classes`, `POST /api/auth/register`, and `/actuator/health`.

## Edge cases

- A player cannot change their password, display name, time zone or class. None of these has
  an endpoint.
- A player cannot delete their account.

## Open

- [?] The thesis says a new player types "nothing but a username and a password". The register
  form also asks for a display name. Does the display name default to the username?
- [?] After registering, the player has to log in by hand. For the 60-second path, should
  registering log them in?
- [?] A player who moves to another time zone cannot tell the app. Is that needed in the first
  stage?
