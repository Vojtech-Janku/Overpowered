package io.github.vojtechjanku.overpowered.e2e;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import com.jayway.jsonpath.JsonPath;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Route;
import com.microsoft.playwright.options.AriaRole;

import org.junit.jupiter.api.Test;

/**
 * Story 1 in the browser: the "Log activity" form on a bad connection. What the page tells the
 * player has to match what the server saved.
 */
class LogActivityEndToEndTest extends EndToEndTest {

    /** The save works, only the status reload after it fails: a second press would count again. */
    @Test
    void aFailedReloadAfterASaveDoesNotPromiseASafeRetry() {
        Page page = registerAndStart(uniqueUsername("reload"), "Fighter");
        page.route("**/api/me/status", Route::abort);

        logRun(page, "5");

        assertThat(page.locator("[data-message]"))
                .hasText("Saved, but this page is out of date. Reload it.");
        assertThat(loggedAmounts(page)).containsExactly(5.0);
    }

    /** The first attempt was saved but its answer got lost; the player edits it and retries. */
    @Test
    void anEditedRetryShowsWhatWasSavedTheFirstTime() {
        Page page = registerAndStart(uniqueUsername("retry"), "Fighter");
        page.route("**/api/activities", route -> {
            route.fetch(); // the server gets the request and saves it...
            route.abort(); // ...but the page never sees the answer
        }, new Page.RouteOptions().setTimes(1));

        logRun(page, "5");
        assertThat(page.locator("[data-message]"))
                .hasText("Connection lost. Press Log again: it won't count twice.");

        logRun(page, "8");

        assertThat(page.locator("[data-message]")).hasText("Already logged: Run, 5 km.");
        assertThat(loggedAmounts(page)).containsExactly(5.0);
    }

    private void logRun(Page page, String km) {
        page.getByLabel("Activity").selectOption("RUN");
        page.getByLabel("Amount").fill(km);
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Log").setExact(true)).click();
    }

    /** What the server saved, asked past the page (and its routes) with the page's cookies. */
    private List<Double> loggedAmounts(Page page) {
        List<Number> amounts = JsonPath.read(page.request().get(url("/api/activities")).text(), "$[*].amount");
        return amounts.stream().map(Number::doubleValue).toList();
    }
}
