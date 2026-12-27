package io.github.vojtechjanku.overpowered.e2e;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

import java.nio.file.Path;

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.AriaRole;
import com.microsoft.playwright.options.ReducedMotion;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.ActiveProfiles;

/**
 * Not a test: takes the README's screenshots, as the demo player on a desktop screen: the
 * register page and the four places. Left out of the build; run it with
 * {@code ./gradlew screenshots}.
 *
 * <p>The window, not the whole page, so each place's art fills the background. Reduced motion
 * stills the avatar's aura, so a retake only differs where the data does.
 */
@Tag("screenshots")
@ActiveProfiles("demo")
class ScreenshotsTest extends EndToEndTest {

    @Autowired
    JdbcClient jdbc;

    @Test
    void takeScreenshots() {
        try (BrowserContext desktop = browser.newContext(new Browser.NewContextOptions()
                .setTimezoneId("Europe/Prague")
                .setViewportSize(1280, 800)
                .setReducedMotion(ReducedMotion.REDUCE))) {
            Page page = desktop.newPage();

            page.navigate(url("/register.html"));
            assertThat(page.getByRole(AriaRole.RADIO)).hasCount(3);
            save(page, "register");

            // So that no dot asks the demo player for one.
            jdbc.sql("UPDATE app_user SET email = 'demo@example.com' WHERE username = 'demo'").update();
            page.navigate(url("/login.html"));
            page.getByLabel("Nickname or email").fill("demo");
            page.getByLabel("Password").fill("demo123");
            page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Log in")).click();
            page.waitForURL(url("/"));
            assertThat(openHabits(page).first()).isVisible();
            assertThat(page.locator(".boss-name")).not().isEmpty();
            save(page, "dungeon");

            goTo(page, "Aura Farm");
            assertThat(page.locator(".members li")).hasCount(3);
            assertThat(page.locator(".feed > li").first()).isVisible();
            save(page, "aura-farm");

            // The Head slot holds the demo player's horned helmet, the one item with a buff.
            goTo(page, "Agora");
            page.locator("details.slot summary").filter(new Locator.FilterOptions().setHasText("Head")).click();
            assertThat(page.locator(".item .buff").first()).isVisible();
            save(page, "agora");

            // The demo player's second fall is still open: the reflection.
            goTo(page, "Monastery");
            assertThat(page.getByLabel("What happened, and what do you take from it?")).isVisible();
            save(page, "monastery");
        }
    }

    private static void save(Page page, String name) {
        page.screenshot(new Page.ScreenshotOptions().setPath(Path.of("docs/screenshots", name + ".png")));
    }
}
