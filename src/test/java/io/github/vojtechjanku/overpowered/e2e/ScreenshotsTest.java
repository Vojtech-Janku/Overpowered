package io.github.vojtechjanku.overpowered.e2e;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

import java.nio.file.Path;

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.AriaRole;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.ActiveProfiles;

/**
 * Not a test: takes the README's screenshots, as the demo player on a phone-sized screen.
 * Left out of the build; run it with {@code ./gradlew screenshots}.
 */
@Tag("screenshots")
@ActiveProfiles("demo")
class ScreenshotsTest extends EndToEndTest {

    @Test
    void takeScreenshots() {
        try (BrowserContext phone = browser.newContext(new Browser.NewContextOptions()
                .setTimezoneId("Europe/Prague")
                .setViewportSize(390, 844)
                .setDeviceScaleFactor(2))) {
            Page page = phone.newPage();

            page.navigate(url("/register.html"));
            assertThat(page.getByRole(AriaRole.RADIO)).hasCount(3);
            save(page, "register");

            page.navigate(url("/login.html"));
            page.getByLabel("Username").fill("demo");
            page.getByLabel("Password").fill("demo123");
            page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Log in")).click();
            page.waitForURL(url("/"));
            assertThat(page.locator(".row").first()).isVisible();
            save(page, "status");

            page.navigate(url("/guild.html"));
            assertThat(page.locator(".board tbody tr")).hasCount(3);
            save(page, "guild");
        }
    }

    private static void save(Page page, String name) {
        page.screenshot(new Page.ScreenshotOptions().setPath(Path.of("docs/screenshots", name + ".png")));
    }
}
