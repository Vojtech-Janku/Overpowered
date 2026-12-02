# Platform -> the ground the features stand on

Accounts, the rules that keep the numbers honest, what "today" means, the screens, and two
indexes: one of the tables and one of the endpoints.

This is the folder's catalogue. Status and code locations are written here and nowhere else.
The labels are explained in [the spec's README](../README.md).

| File | What it specifies | Stage | Status | Code and tests |
| --- | --- | --- | --- | --- |
| [accounts.md](accounts.md) | Registering, logging in, what needs a login | first | `built` | `user/RegistrationService.java`, `user/AuthController.java`, `config/SecurityConfig.java`, `V1__users_stats_activity_types.sql`; `AuthFlowIntegrationTest` |
| [server_authority.md](server_authority.md) | No request grants a number; caps; the same submission twice; the ledger | first | `built`, except two requests with one identifier at the same moment | `activity/ActivityService.java`, `V3__activities_xp_events.sql`; `ActivityFlowIntegrationTest` |
| [time.md](time.md) | The player's day, the raid's week, the clock | first | `built` | `config/TimeConfig.java`; no test sets the clock yet |
| [frontend.md](frontend.md) | The screens, the status window, the 60-second test | first | `built` for login, register and the status endpoint; everything else is `planned` | `src/main/resources/static/`, `progression/StatusService.java`, `progression/StatusController.java` |
| [data_model.md](data_model.md) | Which file owns each table | first | an index | the migrations in `src/main/resources/db/migration/` |
| [api.md](api.md) | Which file owns each endpoint | first | an index | |

## The four stories and their proof

`docs/PLAN.md` says the project exists to tell four stories, each with a test that proves it.
Where each one stands on 2026-12-02:

| Story | Specified in | Proof |
| --- | --- | --- |
| 1. The same submission twice is stored once | [server_authority.md](server_authority.md) | `ActivityFlowIntegrationTest` covers a repeat; the case of two at the same moment is open |
| 2. Raid damage is atomic | [raids](../guild/raids.md) | not built; the test with concurrent hits does not exist yet |
| 3. The daily reset is right in every time zone | [daily reset](../habits/daily_reset.md), [time.md](time.md) | the job is built; its tests with a fixed clock were left as practice |
| 4. The server is the authority on XP | [server_authority.md](server_authority.md) | `ActivityFlowIntegrationTest` covers the caps and the derived XP |
