package io.github.vojtechjanku.overpowered.e2e;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.BrowserType;
import com.microsoft.playwright.Locator;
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
 * <p>Locators go by role and label ("the button called Complete Run"), not by CSS, so a markup
 * change doesn't break a test but an inaccessible page does. Button and label texts are the ones
 * in {@code static/js/copy.js}; change them there and here together.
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
    /**
     * The same player (the same cookies) on a device in another time zone: a new context, as the
     * time zone of a context can't change.
     */
    Page samePlayerIn(Page page, String timezone) {
        BrowserContext context = browser.newContext(new Browser.NewContextOptions()
                .setTimezoneId(timezone)
                .setViewportSize(420, 900));
        contexts.add(context);
        context.addCookies(page.context().cookies());
        return context.newPage();
    }

    static String uniqueUsername(String prefix) {
        return prefix + "_" + UUID.randomUUID().toString().substring(0, 8);
    }

    /**
     * The zero-setup path: register (a nickname, an email and the password, twice, are the only
     * fields typed) and pick a class. Ends in the Dungeon, where the class's starter habits already wait.
     */
    Page register(String username, String className) {
        Page page = newPlayerPage();
        page.navigate(url("/register.html"));
        page.getByLabel("Nickname").fill(username);
        page.getByLabel("Email").fill(username + "@example.com");
        page.getByLabel("Password", new Page.GetByLabelOptions().setExact(true)).fill("correct horse");
        page.getByLabel("Repeat password").fill("correct horse");
        page.getByRole(AriaRole.RADIO, new Page.GetByRoleOptions().setName(className)).check();
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Register")).click();

        // The register page logs in by itself, and the login lands in the Dungeon.
        page.waitForURL(url("/"));
        assertThat(openHabits(page).first()).isVisible();
        return page;
    }

    /**
     * Goes to a place through the top bar, as a player would. Not an exact name: after a fall
     * the Monastery's link reads "Monastery, a fall to reflect on".
     */
    static void goTo(Page page, String place) {
        page.getByRole(AriaRole.NAVIGATION, new Page.GetByRoleOptions().setName("Places"))
                .getByRole(AriaRole.LINK, new Locator.GetByRoleOptions().setName(place))
                .click();
    }

    /**
     * The form behind a button in the Dungeon: "New habit", "New quest" or "New questline". Opens
     * it unless it is open already: a second tap would put it away.
     */
    static Locator openForm(Page page, String name) {
        Locator button = page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName(name).setExact(true));
        if ("false".equals(button.getAttribute("aria-expanded"))) button.click();
        return page.getByRole(AriaRole.FORM, new Page.GetByRoleOptions().setName(name).setExact(true));
    }

    /** Today's habits that can still be done: one button each, named "Complete <title>". */
    static Locator openHabits(Page page) {
        return page.locator("#today").getByRole(AriaRole.BUTTON);
    }

    /** The short line at the bottom of the screen with a reward or an error. */
    static Locator toast(Page page) {
        return page.locator(".toast");
    }
}
