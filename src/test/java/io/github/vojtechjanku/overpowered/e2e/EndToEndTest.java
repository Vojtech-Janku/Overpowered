package io.github.vojtechjanku.overpowered.e2e;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.BrowserType;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import com.microsoft.playwright.options.AriaRole;

import io.github.vojtechjanku.overpowered.TestcontainersConfiguration;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;

/**
 * The base of the end-to-end tests: the whole app on a random port (a real Tomcat, not
 * MockMvc), the same Testcontainers Postgres as the other tests, and a real headless Chromium.
 *
 * <p>Locators go by role and label ("the button called Start"), not by CSS, so a markup change
 * doesn't break a test but an inaccessible page does. Button and label texts are the ones in
 * {@code static/js/copy.js}; the tone pass changes them there and here together.
 */
@Tag("e2e")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(TestcontainersConfiguration.class)
abstract class EndToEndTest {

    /** One browser per test class: launching Chromium takes a second, a new context a few ms. */
    static Playwright playwright;
    static Browser browser;

    @LocalServerPort
    int port;

    /** Every context a test opens, closed after it: each context is one player's cookies. */
    private final List<BrowserContext> contexts = new ArrayList<>();

    @BeforeAll
    static void launchBrowser() {
        playwright = Playwright.create();
        // Headless by default. To watch a test: setHeadless(false).setSlowMo(500).
        browser = playwright.chromium().launch(new BrowserType.LaunchOptions().setHeadless(true));
    }

    @AfterAll
    static void closeBrowser() {
        browser.close();
        playwright.close();
    }

    @AfterEach
    void closeContexts() {
        contexts.forEach(BrowserContext::close);
    }

    String url(String path) {
        return "http://localhost:" + port + path;
    }

    /**
     * A fresh browser profile: its own cookies, so its own session and its own player. The
     * timezone is pinned because the register page sends the browser's zone to the server,
     * and a laptop in Prague and a CI runner in UTC must behave the same.
     */
    Page newPlayerPage() {
        BrowserContext context = browser.newContext(new Browser.NewContextOptions()
                .setTimezoneId("Europe/Prague")
                .setViewportSize(420, 900));
        contexts.add(context);
        return context.newPage();
    }

    /** Usernames are UNIQUE and every test class shares one database. */
    static String uniqueUsername(String prefix) {
        return prefix + "_" + UUID.randomUUID().toString().substring(0, 8);
    }

    /**
     * The zero-setup path: register (username and password are the only fields typed), pick
     * a class, keep the pre-ticked starter habits. Ends on the status window with today's habits.
     */
    Page registerAndStart(String username, String className) {
        Page page = newPlayerPage();
        page.navigate(url("/register.html"));
        page.getByLabel("Username").fill(username);
        page.getByLabel("Password").fill("correct horse");
        page.getByRole(AriaRole.RADIO, new Page.GetByRoleOptions().setName(className)).check();
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Register")).click();

        // The register page logs in by itself, and a player without habits lands here.
        page.waitForURL("**/start.html");
        assertThat(page.getByRole(AriaRole.CHECKBOX).first()).isChecked();
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Start")).click();

        page.waitForURL(url("/"));
        assertThat(page.locator(".row").first()).isVisible();
        return page;
    }
}
