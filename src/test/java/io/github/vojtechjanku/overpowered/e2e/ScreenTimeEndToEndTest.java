package io.github.vojtechjanku.overpowered.e2e;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

import java.util.regex.Pattern;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.AriaRole;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * Every 20 minutes of a day that the player is active on the site, the page blurs and asks whether
 * they shouldn't be out in the real world. The timers run on Playwright's fake clock.
 */
class ScreenTimeEndToEndTest extends EndToEndTest {

    /** The reminder's text as the browser breaks it into lines. */
    private static final String LINES = """
            (box) => {
              const lines = new Map();
              for (const { firstChild: text } of box.querySelectorAll("p span")) {
                for (const word of text.data.matchAll(/\\S+/g)) {
                  const range = document.createRange();
                  range.setStart(text, word.index);
                  range.setEnd(text, word.index + word[0].length);
                  const top = Math.round(range.getBoundingClientRect().top);
                  lines.set(top, [...(lines.get(top) ?? []), word[0]]);
                }
              }
              return [...lines.values()].map((words) => words.join(" ")).join("\\n");
            }""";

    @Autowired
    JdbcClient jdbc;

    @Test
    void everyTwentyActiveMinutesThePageBlursWithAReminder() {
        Page page = register(uniqueUsername("scroller"), "Fighter");
        page.clock().install();
        page.reload();
        assertThat(openHabits(page).first()).isVisible();

        // The minutes add up across the places.
        activeMinutes(page, 10);
        goTo(page, "Aura Farm");
        assertThat(page.locator("#caption")).containsText("Fighter");
        activeMinutes(page, 9);
        page.clock().runFor(5_000);
        assertThat(reminder(page)).hasCount(0);

        activeMinutes(page, 1);
        page.clock().runFor(5_000);
        assertThat(reminder(page)).containsText("You have spent 20 minutes on this site today. "
                + "Shouldn't you be aura farming in the real world?");
        assertThat(reminder(page)).isVisible();
        assertThat(page.locator("html")).hasCSS("filter", Pattern.compile("blur"));
        // Each sentence starts on a line of its own, and no line is left with a single word.
        for (int width : new int[] {1280, 768, 390, 320}) {
            page.setViewportSize(width, 800);
            org.assertj.core.api.Assertions.assertThat((String) reminder(page).evaluate(LINES))
                    .as("at %d px", width)
                    .contains("today.\nShouldn't")
                    .doesNotContainPattern("(?m)^\\S+$");
        }
        page.setViewportSize(420, 900);

        reminder(page).getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Close")).click();
        assertThat(reminder(page)).hasCount(0);
        assertThat(page.locator("html")).hasCSS("filter", "none");
        // Closed is closed, on the next page too, until another 20 minutes are gone.
        page.reload();
        assertThat(page.locator("#caption")).containsText("Fighter");
        activeMinutes(page, 18);
        page.clock().runFor(5_000);
        assertThat(reminder(page)).hasCount(0);
        activeMinutes(page, 2);
        page.clock().runFor(5_000);
        assertThat(reminder(page)).containsText("You have spent 40 minutes on this site today.");
    }

    @Test
    void aPageLeftOpenDoesNotCount() {
        Page page = register(uniqueUsername("away"), "Bard");
        page.clock().install();
        page.reload();
        assertThat(openHabits(page).first()).isVisible();

        activeMinutes(page, 15);
        page.clock().runFor(60 * 60_000);
        activeMinutes(page, 2);
        page.clock().runFor(5_000);
        assertThat(reminder(page)).hasCount(0);
    }

    @Test
    void theReminderWaitsUntilThePlayerPausesAndKeepsWhatTheyWrote() {
        Page page = register(uniqueUsername("writer"), "Sorcerer");
        page.clock().install();
        page.reload();
        Locator title = page.locator("#quest-form").getByRole(AriaRole.TEXTBOX).first();
        title.fill("Call the den");
        activeMinutes(page, 18);

        // A key every two seconds, well past the 20 minutes.
        for (int i = 0; i < 90; i++) {
            page.keyboard().press("Shift");
            page.clock().runFor(2_000);
        }
        // And a pointer held down, as when a quest is dragged.
        page.mouse().move(5, 5);
        page.mouse().down();
        page.clock().runFor(20_000);
        assertThat(reminder(page)).hasCount(0);

        page.mouse().up();
        page.clock().runFor(5_000);
        assertThat(reminder(page)).isVisible();
        page.keyboard().press("Escape");
        assertThat(reminder(page)).hasCount(0);
        assertThat(title).hasValue("Call the den");
    }

    @Test
    void anExerciseInTheMonasteryNeitherCountsNorIsInterrupted() {
        Page page = register(uniqueUsername("monk"), "Bard");
        page.clock().install();
        page.navigate(url("/monastery.html"));
        Locator breathing = page.locator("section").filter(new Locator.FilterOptions().setHasText("Breathing"));
        Locator begin = breathing.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Begin"));
        assertThat(begin).isVisible();

        activeMinutes(page, 18);
        for (int i = 0; i < 4; i++) {
            begin.click();
            page.clock().runFor(30_000);
            page.keyboard().press("Shift");
            page.clock().runFor(31_000);
            assertThat(breathing.locator(".practice-note")).containsText("Finished.");
            assertThat(begin).isVisible();
        }
        page.clock().runFor(5_000);
        assertThat(reminder(page)).hasCount(0);
    }

    /** At the player's own end of the day the count starts again, also on a page that stayed open. */
    @Test
    void aNewDayStartsFromZero() {
        String username = uniqueUsername("nightowl");
        Page page = register(username, "Fighter");
        // The two zones are 25 hours apart, so it is never the same date in both.
        livesIn(username, "Pacific/Pago_Pago");
        page.clock().install();
        page.reload();
        assertThat(page.locator("[data-aura]")).hasText("0");
        activeMinutes(page, 19);

        livesIn(username, "Pacific/Kiritimati");
        page.waitForResponse("**/api/me/status", () -> {
            activeMinutes(page, 2);
            page.clock().runFor(5_000);
        });
        activeMinutes(page, 15);
        page.clock().runFor(5_000);
        assertThat(reminder(page)).hasCount(0);
    }

    private void livesIn(String username, String timezone) {
        jdbc.sql("UPDATE app_user SET timezone = :timezone WHERE username = :username")
                .param("timezone", timezone).param("username", username).update();
    }

    private static Locator reminder(Page page) {
        return page.getByRole(AriaRole.DIALOG, new Page.GetByRoleOptions().setName("Time on this site"));
    }

    /** The player is here for so many minutes: a key now and then, which changes nothing. */
    private static void activeMinutes(Page page, int minutes) {
        for (int i = 0; i < minutes * 2; i++) {
            page.keyboard().press("Shift");
            page.clock().runFor(30_000);
        }
    }
}
