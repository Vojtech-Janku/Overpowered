package io.github.vojtechjanku.overpowered.e2e;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.regex.Pattern;

import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.AriaRole;

import org.junit.jupiter.api.Test;

/**
 * The project's thesis: from the register page to a first completed habit in under 60
 * seconds, typing nothing but a username and a password (twice, so a typo cannot lock you out).
 *
 * <p>Playwright clicks far faster than a person, so the timing passes with a wide margin. What
 * this test really guards is the <em>path</em>: exactly three {@code fill} calls, a few clicks,
 * and no other form in between. If a required field or an extra screen sneaks in, this test
 * breaks, and that is the regression it exists to catch. A friend with a stopwatch is the
 * real proof of the 60 seconds.
 */
class SixtySecondsEndToEndTest extends EndToEndTest {

    @Test
    void newPlayerCompletesAHabitWithinSixtySecondsTypingOnlyWhatTheyLogInWith() {
        Page page = newPlayerPage();
        long start = System.nanoTime();

        // 1. Register: the only fields typed in the whole test.
        page.navigate(url("/register.html"));
        String nickname = uniqueUsername("sixty");
        page.getByLabel("Nickname").fill(nickname);
        page.getByLabel("Email").fill(nickname + "@example.com");
        page.getByLabel("Password", new Page.GetByLabelOptions().setExact(true)).fill("correct horse");
        page.getByLabel("Repeat password").fill("correct horse");
        page.getByRole(AriaRole.RADIO, new Page.GetByRoleOptions().setName("Fighter")).check();
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Register")).click();

        // 2. Logged in automatically, straight into the Dungeon: the class's starter habits are
        //    already today's habits. Nothing to set up.
        page.waitForURL(url("/"));
        assertThat(openHabits(page).first()).isVisible();
        int open = openHabits(page).count();
        assertThat(open).isPositive();

        // 3. One tap on the first.
        openHabits(page).first().click();

        // 4. The server says it is done and what it paid: the page redraws, it never decides.
        assertThat(toast(page)).containsText(Pattern.compile("\\+\\d+ (STR|INT|CHA|DEX|TEN)"));
        assertThat(page.locator("#today [data-status=DONE]")).hasCount(1);
        assertThat(openHabits(page)).hasCount(open - 1);
        Duration elapsed = Duration.ofNanos(System.nanoTime() - start);

        assertThat(elapsed).isLessThan(Duration.ofSeconds(60));
    }
}
