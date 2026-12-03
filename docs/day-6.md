# Day 6 -> the frontend, the tone pass, the 60-second test

Goal: the app becomes something a friend can use. A new player registers by typing a username
and a password, picks a class with one click, presses "Start" and checks off a habit, all in
under 60 seconds. From then on the status window shows their stats, aura, today's habits and the
guild's boss. A Playwright test walks exactly that path. The overall plan is in [PLAN.md](PLAN.md).

The frontend is **not** one of the four stories, so you may hand pages to Claude when you ask for
them explicitly, as on day 5. **The two Playwright tests are yours** (steps 12 and 13): the
60-second test is the project's thesis and is on the never-cut list, so you should be able to
defend it line by line. Keep the frontend small. The week is for the backend, and plain
JavaScript with no build step is a deliberate choice (PLAN.md, Stack).

**Changed on 2026-12-03:** the MVP has to ship fast, so Claude builds the steps, at most three at a
time. A learning task that blocks the MVP gets done and goes in "Study later" below. One that
blocks nothing is left for you, under "Your tasks".

## Study later (Claude wrote these to unblock the MVP)

Each item is an example of a concept worth being able to explain in an interview.

- **Logging in from a script** (step 3, `logIn` in `register.html`): why a plain form POST to
  `/login` is enough, what Spring Security's `UsernamePasswordAuthenticationFilter` does with
  it, why the CSRF field has to be fresh, and why Spring gives the session a new id on login
  (session fixation protection).
- **A fetch wrapper** (step 4, `js/api.js`): Promises and `async`/`await`, why `fetch` doesn't
  throw on 4xx or 5xx, turning problem+json into an `Error` subclass, handling a 401 in one
  place, and why GET needs no CSRF token.
- **Building DOM without `innerHTML`** (step 4, `el` in `js/ui.js`): stored XSS, and why
  `textContent` and text nodes are safe.
- **No onboarding flag** (step 5, `index.html`): the empty habit list is the signal, and
  `location.replace` rather than `location.href`, so the back button doesn't bounce the player
  between the two pages.
- **`Promise.all`** (step 6, `load` in `index.html`; step 8, `guild.html`): three independent
  requests in parallel instead of one after another, and what happens when one of them fails.
- **`JdbcClient` mapping to a record** (step 7, `ActivityTypeController`): `.query(Record.class)`
  maps columns to components by name, and `EXISTS` filters out types with no stat mapping.
- **A 404 that isn't an error** (step 8, `load` in `guild.html`): `GET /api/me/guild` answers
  404 for a player without a guild, and the page treats that as "show the create and join
  forms". Ask yourself whether 404 or `200` with `null` is the better API, and why the members-only
  rule uses 404.
- **`form.elements.title`, not `form.title`** (step 7, `habits.html`): a form's own properties
  (`title`, `action`, `method`, `name`, `id`) shadow controls with the same name. `form.title`
  is the form's tooltip text, not the input.
- **Optimistic UI** (step 7, `setActive` in `habits.html`): the switch flips at once, and flips
  back if the server refuses.
- **The service worker** (step 11, `sw.js`): the install, activate and fetch events, why it
  caches only static files (a cached login-protected page or redirect locks players out), why
  it is network-first, why it must be at the root (its scope), and why `permitAll` is needed
  for it, the manifest and the icons.
- **A web app manifest** (step 11, `manifest.webmanifest`): what makes an app installable, what a
  `maskable` icon is (the OS crops it, so the art stays in the middle 80 %), and why the content
  type is set in `application.yaml` (`server.mime-mappings`).
- **Copy as data** (step 9, `applyCopy` and `messageFor` in `ui.js`): the HTML holds structure
  and `copy.js` holds the words; a status code picks the page's own error line, with the
  server's detail as the fallback.
- **The end-to-end tests** (steps 12 and 13, `src/test/java/.../e2e/`). They are on the
  never-cut list and test the thesis, so this is the most important item here; be able to walk
  through them line by line:
  - `EndToEndTest`: `@SpringBootTest(webEnvironment = RANDOM_PORT)` starts a real Tomcat
    (MockMvc doesn't serve pages to a browser), `@LocalServerPort` gives the port, and one
    `Browser` per class is shared, with a new `BrowserContext` per player.
  - Locating by role and label (`getByRole(AriaRole.BUTTON, ...setName("Start"))`) rather than
    CSS, and why that also tests accessibility.
  - Auto-waiting: `assertThat(locator).isChecked()` retries until it passes or times out, so
    there are no sleeps.
  - What the 60 seconds proves and what it doesn't (the comment on `SixtySecondsEndToEndTest`).
  - Why two players need two contexts (`GuildRaidEndToEndTest`).
- **Gradle and Playwright's browsers** (step 14, `build.gradle.kts`): a `JavaExec` task that runs
  a library's CLI, `dependsOn`, an environment variable for the test JVM, and `CI=true`, which
  GitHub Actions sets.
- **Story 1 in the UI** (added 2026-12-03, the "Log activity" form on the status page,
  `index.html`): the `clientRequestId` lives until the server confirms the submission, so a
  retry after a lost response is answered 200 "already logged" instead of counting twice; 200
  versus 201 (`api.postWithStatus`); an `ApiError` (a real answer) versus `fetch` failing with
  no answer; and `newRequestId` in `api.js`, because `crypto.randomUUID()` only exists on https
  and localhost. A good README and interview demo: it is story 1 seen end to end.

## Your tasks (block nothing, left for practice)

- **An end-to-end test for the lost response** (story 1 through the UI): with
  `page.route("**/api/activities", ...)`, let the first POST reach the server (`route.fetch()`)
  and then `route.abort()` it, so the page never sees the answer; press Log again and assert
  "Already logged." and exactly one activity in `GET /api/activities`. Claude tried exactly this
  by hand on 2026-12-03 and it passes.

- **The tone pass writing** (step 10): the narrator's voice for `copy.js`, the class taglines
  (in a V6 migration as `UPDATE player_class SET tagline = ...`), and any seed text you want to
  reword. The register page shows a tagline under its class as soon as it is in the database.

- The registration test without a display name (step 2).
- `start.html` opened again by a player who already has habits shows the pack again. Starting
  is harmless (`ON CONFLICT DO NOTHING`), but the page should send that player to `/`. Small and
  self-contained.
- A test for `GET /api/activity-types` (step 7): lists only types with a stat mapping, needs a
  login.
- **Switching a habit back on** (`HabitService.setActive`): it only flips the flag, so the habit
  shows up in today's list only after the next hourly reset. Call the generator for the player's
  local today when `active` becomes true. Then decide what switching **off** should do to
  today's `OPEN` instance (keep it, or delete it so it can't count as a missed day), and write a
  test for each.

## Where the project stands (2026-12-02)

The backend is done for v1: registration with a class, activities and the XP ledger, levels,
habits with the starter pick, one-tap completion, the daily reset with aura, streaks, overkill,
guilds, the weekly raid with the atomic hit, the leaderboard, and the raid in the status. The
frontend is still the day-1 skeleton: `register.html`, `login.html`, and an `index.html` that
greets you by name and nothing more.

Every endpoint day 6 needs already exists except one, the list of activity types (step 7).

| Page | Calls |
| --- | --- |
| Register | `GET /api/classes`, `POST /api/auth/register`, then the `/login` form |
| Start (the starter pick) | `GET /api/me/starter-habits`, `POST /api/me/starter-habits` |
| Status | `GET /api/me/status`, `POST /api/habits/{instanceId}/complete` |
| Habits | `GET /api/me/habits`, `PATCH /api/me/habits/{id}`, `POST /api/me/habits`, `GET /api/activity-types` (new) |
| Guild | `GET /api/me/guild`, `POST /api/guilds`, `POST /api/guilds/join`, `POST /api/guilds/leave`, `GET /api/guilds/{id}/raid`, `GET /api/guilds/{id}/leaderboard` |

### Left open from earlier days, for practice

These are tests, and none of them blocks day 6. Two of them are tests of the four stories, which
the definition of done needs, so do them before day 7 ends:

- Day 2, step 9: the concurrent-retry race and its test (story 1).
- Day 3, step 10: the clock tests (story 3; one solution is in commit `d3876e3`).
- Day 5, step 8: the concurrency test for the raid hit (story 2).
- Day 5, step 12: the other day-5 tests (guild, raid, weekly job, leaderboard, status).

## Decide first

- [ ] **Display name:** the thesis allows typing only a username and a password, and the register
  page also asks for a display name today. Recommended: make it optional on the server, default it
  to the username, and remove it from the register page. A player can still have a display name
  later (stretch: a profile page). The alternative is to keep the field and break the thesis.
- [ ] **Logging in after registering:** today the player registers, lands on the login page and
  types everything again. Recommended: after a 201, the register page submits the ordinary
  `/login` form itself with the same username and password. This needs no server change, and
  Spring Security's own filter does the login. The alternative, logging in inside
  `POST /api/auth/register`, means saving a `SecurityContext` into the session by hand: more
  Spring Security plumbing to explain, and nothing gained.
- [ ] **Picking the class:** cards with the class name and tagline, one click, and none selected
  in advance, so choosing a class stays a decision. A click is not typing, so the thesis holds.
- [ ] **Pages or one page:** recommended: several small HTML pages (`index.html` is the status,
  plus `start.html`, `habits.html` and `guild.html`) with a shared nav, the same pattern as the
  existing pages. No router, no framework. A single page with tabs is the alternative. It is
  smoother, but you would be writing a small framework by hand.
- [ ] **How aura is shown:** a raw number (it can go negative after missed days) or a level like
  the other stats. Aura is for flexing, so a big raw number next to the name is the obvious
  choice. Whatever you decide, the leaderboard should show aura the same way.
- [ ] **Class taglines:** `player_class` has no `tagline` column yet (PLAN.md lists one). The
  class cards need one line per class, your own invention. They go in V6.
- [ ] **PWA install:** in or out today. It is second on the cut list, after notifications.
  Recommended: in, if steps 1 to 13 are done by mid-afternoon. It is small (step 11).
- [ ] **Playwright in Java or in Node:** recommended: **Java** (`com.microsoft.playwright`), run
  by JUnit inside `./gradlew build`, starting the app with `@SpringBootTest(webEnvironment =
  RANDOM_PORT)` against the same Testcontainers Postgres as every other test. It needs one build
  and one CI job, and no second toolchain. Node Playwright is the more common setup and has a
  nicer test runner, but it needs the app running separately, plus `package.json` and a second
  CI step.
- [ ] **The second Playwright test:** the plan says "plus one more". Recommended: **two players
  and a guild**: A creates a guild, B joins with the invite code, B checks off a habit, and A
  sees the boss's HP drop and B on the leaderboard. It covers the frontend's second half and
  story 2's damage, end to end. A smaller option is "a check-off survives a reload".

## Steps

1. [x] **Branch.** Day 5 is merged (PR #6), and `day6_frontend` is branched off that merge.
   V5 and V5.1 are now frozen, so everything below goes in V6.
2. [x] **Register with two fields:** `displayName` becomes optional in `RegistrationRequest`
   (keep `@Size(max = 64)`, drop `@NotBlank`), and `RegistrationService` uses the username when
   it is blank. The timezone stays a hidden field filled in from the browser. Update the
   registration tests. **Left for later:** the test that registers without a display name.
3. [x] **Log in after registering** (as decided): on a 201, fill in and submit a hidden
   `/login` form with the same credentials and a fresh CSRF field. Spring then redirects to `/`.
4. [x] **Shared JavaScript** (`js/api.js`, or grow `auth.js`): `getJson`, `postJson`, `patchJson`.
   On a 401 they send the browser to `/login.html`. Errors come back as problem+json, so the
   helpers can surface `detail`. Also add the nav and a `render` helper that builds elements with
   `textContent` (see "Rules worth remembering": usernames and guild names are player input).
5. [x] **The start page** (`start.html`): the class's starter pack with every habit pre-ticked
   and one "Start" button, which sends `POST` with the ticked titles and goes on to `/`. The
   status page sends a player here when they have no habits at all (`GET /api/me/habits` is
   empty). An empty list is the signal, so no new column or flag is needed.
6. [x] **The status window** (`index.html`): class, aura, a level and an XP bar per stat, today's
   habits with their streak and a check-off button, and the raid HP bar when `raid` is not null.
   A tap disables its button until the response comes back, then reloads the status, since the
   XP, aura and raid HP have all changed. A double tap is harmless either way: tapping a habit
   that is done returns its current view, and the tap's request id comes from the instance id,
   so a retry can't log a second activity.
7. [x] **The habits page** (`habits.html`): every habit with an on/off switch (`PATCH`), and a
   one-form "new habit" (title, activity type, threshold). The form needs the activity types,
   and no endpoint lists them yet: add `GET /api/activity-types` (code, name, unit), JPA or
   `JdbcClient`, with a test. Creating your own habits is third on the cut list. If you are
   behind, ship only the switches.
8. [x] **The guild page** (`guild.html`): without a guild, a "create" form and a "join with a
   code" form. In a guild, its name, the invite code with a copy button, the raid (boss name,
   tagline, HP bar, the hits with the killing blow marked) and the leaderboard. A "leave" button
   with a confirmation.
9. [x] **`static/js/copy.js`:** move every player-facing string out of the pages into one
   exported object: headings, buttons, empty states ("No guild. A lone wolf, for now."), and the
   messages for common errors. Pages import it, and no page has text of its own. This is the
   PLAN.md rule: player-facing text lives in seed rows and `copy.js` only.
10. [ ] **The tone pass** (yours, it is your voice): read every string in `copy.js`, the class
    names, the starter habit titles and descriptions, and the bosses, against the tone rules in
    PLAN.md. Changes to seed text go in **V6** as `UPDATE` statements, because V2, V4 and V5.1
    are merged and frozen. V6 also fills in `player_class.tagline` with your lines (the column
    already exists, from V4, and is empty).
    Server error messages (`ResponseStatusException` details) are player-facing too. Either
    rewrite them in the narrator's voice, or let `copy.js` map the common cases (409 "already
    in a guild", 404 "no guild with that code") and show `detail` only as a fallback.
    Recommended: the mapping, so the tone stays in one file.
    **Plumbing done (2026-12-03):** `/api/classes` returns the tagline, the register page shows
    class cards with it, and the `errors` maps in `copy.js` with `messageFor` in `ui.js` are in
    place for the common cases. **The writing is yours** and doesn't block the MVP: the
    placeholder wording works.
11. [x] **Installable PWA:** `manifest.webmanifest` (name, `start_url: "/"`,
    `display: "standalone"`, theme colours from `app.css`, icons at 192 and 512 px, one of them
    `maskable`), a `<link rel="manifest">` on every page, and a small `sw.js` that caches only
    the static shell (CSS, JS, icons) and always goes to the network for pages and `/api`.
    `permitAll` the manifest, `sw.js` and the icons in `SecurityConfig`, or the browser gets a
    redirect to the login page instead.
12. [x] **Playwright setup, then the 60-second test** (Claude wrote it for the MVP; see "Study
    later"): the dependency, a base class with
    `@SpringBootTest(webEnvironment = RANDOM_PORT)`, `@LocalServerPort`, the Testcontainers
    import, and one `Browser` per class. Then the test: open `/register.html`, fill the username
    and password, click a class card, register, land on the start page, press "Start", check off
    the first habit, and assert that it shows as done. Measure the time from the first
    navigation to that assertion and assert that it is under 60 s.
13. [x] **The second Playwright test** (Claude, as step 12): the guild test, as recommended above. Two players need two
    `BrowserContext`s: each has its own cookies, so each has its own session.
14. [x] **CI:** Playwright downloads its browser on the first run. On the Ubuntu runner, the
    browser's system libraries need installing as well. Add a step before `./gradlew build` that
    runs Playwright's CLI (`com.microsoft.playwright.CLI` with `install --with-deps chromium`),
    for example as a small Gradle `JavaExec` task, and check that the build is still green.
    **Built 2026-12-03:** the `playwrightInstall` task (with `--with-deps` only when `CI=true`),
    which the test task depends on; `PLAYWRIGHT_SKIP_BROWSER_DOWNLOAD` stops Playwright fetching
    Firefox and WebKit too. Green locally (104 tests) and on CI (run 47018601547,
    2026-12-03).
15. [x] **Wrap up:** `./gradlew build`, CI green, try the whole path by hand on a phone-sized
    window, and update the `Status` line in `PLAN.md`.

## Done when

- the 60-second Playwright test passes in CI, typing only a username and a password
- the second Playwright test passes
- a logged-in player sees their stats, aura, today's habits, streaks and the raid. They can check
  a habit off, switch habits on and off, and create or join a guild and see its leaderboard
- every player-facing string is in `copy.js` or a seed row
- CI is green

## Not today

The seed-data generator, the demo user, OpenAPI and the README (day 7). A profile page, editing a
habit's title or threshold, offline check-offs queued in the service worker, quests (one-time
goals, see the glossary in PLAN.md: a stretch feature), push notifications, charts of
XP over time, and dark/light themes (the app is dark only, which is part of the look).

## Rules worth remembering

- **`textContent`, never `innerHTML`, for anything a player typed.** Display names, guild names
  and habit titles are player input, and the leaderboard and the guild page show them to *other*
  players. `el.innerHTML = name` with a name like `<img src=x onerror=...>` runs that script in
  every guild member's session. That is stored XSS, and an interview question. Build elements with
  `document.createElement` and set `textContent`. Keep `innerHTML` for fixed markup with no data
  in it.
- **`fetch` does not throw on 4xx or 5xx.** It only throws on a network failure. Check `res.ok`
  (or `res.status`) every time, which is why the helpers in step 4 exist.
- **The CSRF token changes when you log in.** Spring Security issues a new token after
  authentication, so a token fetched before the login is stale afterwards. `getCsrf()` already
  fetches a fresh one for every POST, so keep it that way and don't cache the token in a module
  variable.
- **The server stays the authority.** The page never computes XP, levels or aura. After a tap it
  asks for the status again and draws what the server says. A page that adds XP itself would
  show numbers the server doesn't agree with, and it is story 4 again, in the UI.
- **Disable the button while the request is in flight.** It stops the double tap at the source.
  The server's idempotent tap is the guarantee; the disabled button is just good manners.
- **Locate by role and label, not by CSS.** `page.getByRole(AriaRole.BUTTON, new
  Page.GetByRoleOptions().setName("Start"))` and `page.getByLabel("Username")` keep working when
  the markup changes, and they fail when the page stops being accessible, which is a useful
  failure. If the button text comes from `copy.js`, the test uses the same words.
- **No sleeps in Playwright.** Locators and `assertThat(...)` wait by themselves, up to their
  timeout. A `Thread.sleep` either wastes time or is too short on a slow CI runner.
- **Pin the browser's timezone.** The register page reads the timezone from the browser, so set
  it on the context (`Browser.NewContextOptions().setTimezoneId("Europe/Prague")`). The test then
  behaves the same on your laptop and on a UTC CI runner.
- **What the 60 seconds proves.** Playwright clicks far faster than a person, so the timing
  assertion will pass with a wide margin. What the test really guards is the *path*: two `fill`
  calls, a few clicks, and no other form in between. If someone adds a required field, the test
  breaks, and that is the regression it exists to catch. Say this in the README and in the
  interview. A friend trying it with a stopwatch is the real proof.
- **A service worker that caches pages can lock players out.** `index.html` needs a login. If the
  worker cached it, or cached the redirect to the login page, players would see stale or wrong
  pages. Cache only static files, and bump the cache name when they change.
- **Installable needs a secure context.** `localhost` counts. A phone on your Wi-Fi opening
  `http://192.168.x.x:8080` does not, so it can use the app but not install it. Installing on a
  phone needs HTTPS, which means hosting (stretch).

## Step 2 in detail: two fields

```java
@Size(max = 64)
String displayName,   // optional; blank means "use the username"
```

In the service, check `displayName == null || displayName.isBlank()` before calling `strip()`.
Today `strip()` on a null would throw a `NullPointerException` and return a 500. Tests worth
updating: registering without `displayName` gives 201 and `GET /api/me` shows the username as
the display name; a 65-character display name is still a 400.

## Step 3 in detail: the hidden login form

The register page already has the username and password the player typed. After a 201:

1. Create a `<form method="post" action="/login">` with the `username` and `password` inputs.
2. `await addCsrfField(form)` (fetches a fresh token, see the CSRF rule above).
3. `document.body.append(form); form.submit()`.

The browser follows Spring's redirect to `/` like after a normal login, and a wrong password can't
happen, because the account was created a moment ago. On a failed registration (409, username
taken), show the message and stay on the page.

## Step 6 in detail: the status window

The response is `{classCode, stats: [{code, totalXp, level, xpIntoLevel, xpForNextLevel}],
habits: [{instanceId, title, activityTypeCode, threshold, status, streak}], raid: {guildId,
raidId, bossName, maxHp, hpRemaining, status} | null}`.

- `AURA` is one of the `stats`. Take it out of the list and show it on its own, as decided.
- An XP bar is `<progress value=xpIntoLevel max=xpForNextLevel>`, which has an accessible value
  for free. The raid HP bar works the same way: `value=hpRemaining max=maxHp`.
- Show a habit as `DONE` from its `status`, not from the fact that you just tapped it (the server
  is the authority).
- The status has `classCode` but no class name or display name. Take them from `GET /api/me` and
  `GET /api/classes`, or add them to the status response. Adding them is one SQL join and saves
  two requests. Your call.

## Step 12 in detail: the shape of the 60-second test

The code is yours. The shape:

```java
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(TestcontainersConfiguration.class)
class SixtySecondsE2ETest {

    @LocalServerPort int port;
    static Playwright playwright;
    static Browser browser;

    @BeforeAll static void launch() { /* Playwright.create(), chromium().launch() */ }
    @AfterAll static void close()   { /* browser.close(), playwright.close() */ }

    @Test
    void newPlayerChecksOffAHabitWithinSixtySeconds() {
        // a fresh BrowserContext with a pinned timezone
        // long start = System.nanoTime();
        // register page: fill username, fill password, click a class, click Register
        // start page: every habit is ticked; click Start
        // status page: click the first habit's check-off button
        // assertThat(the habit).shows done
        // assert elapsed < 60 s
    }
}
```

- Use a username unique to the test run (a UUID suffix). The Testcontainers database is shared
  by every test in the JVM, and usernames are `UNIQUE`.
- Run it headed once (`setHeadless(false)`, `setSlowMo(500)`) to watch the path. It is also the
  quickest way to see why a locator doesn't match.
- On failure, a trace (`context.tracing().start(...)`, `stop(...)` with a path) can be opened in
  `playwright show-trace`. Worth wiring up before CI makes you debug blind.

## Tests worth having

- Register without a display name: 201, and the display name is the username.
- `GET /api/activity-types`: lists every type with its unit; needs a login.
- The static PWA files (`/manifest.webmanifest`, `/sw.js`) are served without a login.
- The 60-second Playwright test (step 12) and the second one (step 13).
