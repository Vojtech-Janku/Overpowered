package io.github.vojtechjanku.overpowered.e2e;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.AriaRole;

import org.junit.jupiter.api.Test;

/**
 * The project's thesis: from the register page to a first checked-off habit in under 60
 * seconds, typing nothing but a username and a password.
 *
 * <p>Playwright clicks far faster than a person, so the timing passes with a wide margin. What
 * this test really guards is the <em>path</em>: exactly two {@code fill} calls, a few clicks,
 * and no other form in between. If a required field or an extra screen sneaks in, this test
 * breaks, and that is the regression it exists to catch. A friend with a stopwatch is the
 * real proof of the 60 seconds.
 */
class SixtySecondsEndToEndTest extends EndToEndTest {

    @Test
    void newPlayerChecksOffAHabitWithinSixtySecondsTypingOnlyUsernameAndPassword() {
        Page page = newPlayerPage();
        long start = System.nanoTime();

        // 1. Register: the only two fields typed in the whole test.
        page.navigate(url("/register.html"));
        page.getByLabel("Username").fill(uniqueUsername("sixty"));
        page.getByLabel("Password").fill("correct horse");
        page.getByRole(AriaRole.RADIO, new Page.GetByRoleOptions().setName("Fighter")).check();
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Register")).click();

        // 2. Logged in automatically; the starter pack is already ticked. One click.
        page.waitForURL("**/start.html");
        Locator starterHabits = page.getByRole(AriaRole.CHECKBOX);
        assertThat(starterHabits.first()).isChecked();
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Start")).click();

        // 3. The status window has today's habits. One tap on the first.
        page.waitForURL(url("/"));
        Locator firstHabit = page.locator(".row").first();
        firstHabit.getByRole(AriaRole.BUTTON).click();

        // 4. The server says it is done: the page redraws from the status, it never decides.
        assertThat(firstHabit).hasAttribute("data-status", "DONE");
        Duration elapsed = Duration.ofNanos(System.nanoTime() - start);

        assertThat(elapsed).isLessThan(Duration.ofSeconds(60));
    }
}
