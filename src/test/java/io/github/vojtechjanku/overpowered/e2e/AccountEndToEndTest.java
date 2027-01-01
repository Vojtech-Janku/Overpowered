package io.github.vojtechjanku.overpowered.e2e;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

import java.time.Instant;
import java.time.ZoneId;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.AriaRole;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;

import io.github.vojtechjanku.overpowered.TestMailbox;

/** The account page behind the person in the top bar: nickname, email, password, the end of the day, and the way out. */
class AccountEndToEndTest extends EndToEndTest {

    @Autowired
    TestMailbox mailbox;

    @Autowired
    JdbcClient jdbc;

    @Test
    void theNicknameChangesTheLoginAndTheNameOthersSee() {
        String other = uniqueUsername("taken");
        register(other, "Bard");
        String before = uniqueUsername("before");
        String after = uniqueUsername("After");
        Page page = register(before, "Fighter");
        openSettings(page);
        assertThat(row(page, "Nickname")).containsText(before);
        // This server has no keys from Google, so nothing mentions it.
        assertThat(page.getByText("Google")).hasCount(0);

        // No row is open at first.
        assertThat(page.getByLabel("New nickname")).isHidden();
        open(page, "Nickname");
        assertThat(page.getByLabel("New nickname")).hasValue(before);
        page.getByLabel("New nickname").fill(other);
        button(page, "Save").click();
        assertThat(toast(page)).hasText("That nickname is taken.");

        page.getByLabel("New nickname").fill(after);
        button(page, "Save").click();
        assertThat(toast(page)).hasText("Nickname changed.");
        assertThat(row(page, "Nickname").locator("summary")).containsText(after);
        assertThat(page.getByLabel("New nickname")).isHidden();

        // The way out is on this page too.
        button(page, "Log out").click();
        page.waitForURL(url("/login.html?logout"));
        logIn(page, after, "correct horse");
        page.waitForURL(url("/"));
    }

    @Test
    void theNewPasswordTakesTheOldOne() {
        String username = uniqueUsername("secret");
        Page page = register(username, "Bard");
        Page phone = newPlayerPage();
        phone.navigate(url("/login.html"));
        logIn(phone, username, "correct horse");
        phone.waitForURL(url("/"));

        openSettings(page);
        open(page, "Password");
        page.getByLabel("Current password").fill("wrong horse");
        exactly(page, "New password").fill("battery staple");
        page.getByLabel("Repeat new password").fill("battery stable");
        button(page, "Change the password").click();
        assertThat(page.getByLabel("Repeat new password"))
                .hasJSProperty("validationMessage", "The two passwords are not the same.");
        page.getByLabel("Repeat new password").fill("battery staple");
        button(page, "Change the password").click();
        assertThat(toast(page)).hasText("That is not your password.");

        page.getByLabel("Current password").fill("correct horse");
        button(page, "Change the password").click();
        assertThat(toast(page)).hasText("Password changed. Your other devices are logged out.");
        // Nothing typed stays behind.
        open(page, "Password");
        assertThat(page.getByLabel("Current password")).hasValue("");

        page.reload();
        assertThat(row(page, "Password")).isVisible();
        phone.reload();
        phone.waitForURL(url("/login.html"));
        logIn(phone, username, "battery staple");
        phone.waitForURL(url("/"));
    }

    @Test
    void theEmailIsAddedAndThenLogsThePlayerIn() throws Exception {
        String username = uniqueUsername("address");
        Page page = register(username, "Fighter");
        // Registered before the server could send email.
        jdbc.sql("DELETE FROM account_link WHERE user_id = (SELECT id FROM app_user WHERE username = :name)")
                .param("name", username).update();
        page.reload();
        // The dot says so on every page.
        Locator person = page.locator(".topbar").getByRole(AriaRole.LINK,
                new Locator.GetByRoleOptions().setName("Settings, add your email"));
        assertThat(person.locator(".marker")).isVisible();
        person.click();

        String email = "new-" + username + "@example.com";
        open(page, "Email");
        page.getByLabel("New email").fill(email);
        page.getByLabel("Your password").fill("wrong horse");
        button(page, "Send the link").click();
        assertThat(toast(page)).hasText("That is not your password.");
        assertThat(page.getByLabel("New email")).hasValue(email);

        page.getByLabel("Your password").fill("correct horse");
        button(page, "Send the link").click();
        assertThat(row(page, "Email")).containsText("Open the link sent to " + email);
        assertThat(page.locator(".topbar .marker")).hasCount(0);

        page.navigate(url("/confirm-email.html#" + mailbox.nextToken(email)));
        button(page, "Confirm my email").click();
        page.getByRole(AriaRole.LINK, new Page.GetByRoleOptions().setName("Go on")).click();
        page.waitForURL(url("/"));
        openSettings(page);
        assertThat(row(page, "Email").locator("summary")).containsText(email);

        Page phone = newPlayerPage();
        phone.navigate(url("/login.html"));
        assertThat(phone.getByLabel("Nickname or email")).isVisible();
        logIn(phone, email, "correct horse");
        phone.waitForURL(url("/"));

        // Another player with the same address learns it only from the link in the mailbox.
        Page second = register(uniqueUsername("second"), "Bard");
        openSettings(second);
        open(second, "Email");
        second.getByLabel("New email").fill(email);
        second.getByLabel("Your password").fill("correct horse");
        button(second, "Send the link").click();
        second.navigate(url("/confirm-email.html#" + mailbox.nextToken(email)));
        button(second, "Confirm my email").click();
        assertThat(second.locator("[data-message]")).hasText(
                "Another player already has this email, and it can belong to only one.");

        open(page, "Email");
        button(page, "Remove").click();
        assertThat(row(page, "Email")).not().containsText(email);
    }

    @Test
    void aWrongLoginSaysWhenAnEmailWorks() {
        Page page = newPlayerPage();
        page.navigate(url("/login.html"));
        logIn(page, "nobody@example.com", "correct horse");
        assertThat(page.locator("[data-message]")).hasText(
                "Wrong login or password. An email works once you have confirmed it.");
    }

    @Test
    void theDayEndsWhenThePlayerSays() {
        Page page = register(uniqueUsername("owl"), "Bard");
        openSettings(page);
        assertThat(row(page, "End of the day").locator("summary")).containsText("00:00");
        open(page, "End of the day");
        Locator slider = page.getByRole(AriaRole.SLIDER, new Page.GetByRoleOptions().setName("My day ends at"));
        assertThat(slider).hasValue("0");
        slider.press("ArrowRight");
        slider.press("ArrowRight");
        slider.press("ArrowRight");
        assertThat(row(page, "End of the day").locator("output")).hasText("03:00");
        assertThat(slider).hasAttribute("aria-valuetext", "03:00");
        assertThat(zone(page)).hasValue("Prague, Czechia, " + offsetNow("Europe/Prague"));
        assertThat(page.getByText("This device is in")).isHidden();
        button(page, "Save").click();
        assertThat(toast(page)).hasText("Saved. It starts with your next day.");
        assertThat(row(page, "End of the day").locator("summary")).containsText("03:00");
        assertThat(zone(page)).isHidden();
        page.reload();
        open(page, "End of the day");
        assertThat(slider).hasValue("3");

        // From ten in the evening to four in the morning.
        slider.press("End");
        assertThat(row(page, "End of the day").locator("output")).hasText("04:00");
        slider.press("Home");
        assertThat(row(page, "End of the day").locator("output")).hasText("22:00");
        assertThat(slider).hasAttribute("aria-valuetext", "22:00");
        button(page, "Save").click();
        assertThat(row(page, "End of the day").locator("summary")).containsText("22:00");
    }

    @Test
    void theTimeZoneIsFoundByTypingACityACountryOrTheOffset() {
        Page page = register(uniqueUsername("zone"), "Bard");
        openSettings(page);
        open(page, "End of the day");
        Locator found = page.getByRole(AriaRole.OPTION);
        String prague = "Prague, Czechia, " + offsetNow("Europe/Prague");
        zone(page).click();
        assertThat(found).hasCount(0);

        type(page, "zur");
        assertThat(found).hasText(new String[] {"Zurich, Switzerland" + offsetNow("Europe/Zurich")});
        type(page, "switz");
        assertThat(found).hasText(new String[] {"Zurich, Switzerland" + offsetNow("Europe/Zurich")});
        type(page, "sao pa");
        assertThat(found).hasText(new String[] {"Sao Paulo, BrazilGMT-3"});
        type(page, "usa");
        assertThat(found.first()).hasText("New York, United States" + offsetNow("America/New_York"));
        // A city no time zone is named after.
        type(page, "Brno");
        assertThat(found).hasText(new String[] {"Prague, Czechia" + offsetNow("Europe/Prague")});
        type(page, "gmt");
        assertThat(found.filter(new Locator.FilterOptions().setHasText("Reykjavik, Iceland"))).hasText("Reykjavik, IcelandGMT");
        type(page, "gmt+5:45");
        assertThat(found).hasText(new String[] {"Kathmandu, NepalGMT+5:45"});
        type(page, "+9");
        assertThat(found.filter(new Locator.FilterOptions().setHasText("Tokyo, Japan"))).hasCount(1);
        assertThat(found.filter(new Locator.FilterOptions().setHasNotText("GMT+9"))).hasCount(0);
        type(page, "nowhere");
        assertThat(found).hasCount(0);
        assertThat(page.getByText("Nothing found. Try the country, or an offset like GMT+1.")).isVisible();

        // Leaving without a choice keeps what was there.
        page.keyboard().press("Escape");
        assertThat(zone(page)).hasValue(prague);
        type(page, "tok");
        zone(page).press("Tab");
        assertThat(zone(page)).hasValue(prague);

        // Enter takes the marked one, and doesn't send the form yet. A tap works too.
        type(page, "to");
        assertThat(found.first()).hasAttribute("aria-selected", "true");
        // The mouse and the arrow keys move the same mark.
        found.nth(2).hover();
        assertThat(page.locator("[role=option][aria-selected=true]")).hasCount(1);
        assertThat(found.nth(2)).hasAttribute("aria-selected", "true");
        zone(page).press("ArrowDown");
        assertThat(found.nth(3)).hasAttribute("aria-selected", "true");
        type(page, "tok");
        zone(page).press("Enter");
        assertThat(zone(page)).hasValue("Tokyo, Japan, GMT+9");
        assertThat(toast(page)).hasCount(0);
        type(page, "nepal");
        found.first().click();
        assertThat(zone(page)).hasValue("Kathmandu, Nepal, GMT+5:45");
        button(page, "Save").click();
        assertThat(toast(page)).hasText("Saved. It starts with your next day.");
        page.reload();
        open(page, "End of the day");
        assertThat(zone(page)).hasValue("Kathmandu, Nepal, GMT+5:45");
    }

    @Test
    void aDeviceElsewhereOffersItsOwnTimeZone() {
        Page home = register(uniqueUsername("away"), "Bard");
        Page page = samePlayerIn(home, "Asia/Tokyo");
        page.navigate(url("/account.html"));
        open(page, "End of the day");
        assertThat(zone(page)).hasValue("Prague, Czechia, " + offsetNow("Europe/Prague"));

        button(page, "This device is in Tokyo. Use that.").click();
        assertThat(zone(page)).hasValue("Tokyo, Japan, GMT+9");
        assertThat(page.getByText("This device is in")).isHidden();
        button(page, "Save").click();
        assertThat(toast(page)).hasText("Saved. It starts with your next day.");
        page.reload();
        open(page, "End of the day");
        assertThat(zone(page)).hasValue("Tokyo, Japan, GMT+9");
    }

    @Test
    void theRowsStayOpenAndEachIsInItsSection() {
        Page page = register(uniqueUsername("rows"), "Fighter");
        openSettings(page);
        for (String row : new String[] {"Nickname", "Password", "End of the day"}) open(page, row);
        for (String row : new String[] {"Nickname", "Password", "End of the day"}) {
            assertThat(row(page, row)).hasAttribute("open", "");
        }
        assertThat(section(page, "User account").locator("summary h3"))
                .hasText(new String[] {"Nickname", "Email", "Password"});
        assertThat(section(page, "Preferences").locator("summary h3")).hasText(new String[] {"End of the day"});
    }

    @Test
    void thePageFitsASmallPhone() {
        Page page = register("w" + "x".repeat(20) + uniqueUsername("").substring(0, 9), "Fighter");
        openSettings(page);
        page.setViewportSize(320, 640);
        for (String row : new String[] {"Nickname", "Email", "Password", "End of the day"}) {
            open(page, row);
            assertThat(page.locator("html")).hasJSProperty("scrollWidth", 320);
        }
    }

    static void openSettings(Page page) {
        page.locator(".topbar").getByRole(AriaRole.LINK, new Locator.GetByRoleOptions().setName("Settings")).click();
        assertThat(page.getByRole(AriaRole.HEADING, new Page.GetByRoleOptions().setName("Settings"))).isVisible();
        assertThat(row(page, "Nickname")).isVisible();
    }

    static Locator row(Page page, String name) {
        return page.locator("details.setting").filter(new Locator.FilterOptions()
                .setHas(page.locator("summary h3").getByText(name, new Locator.GetByTextOptions().setExact(true))));
    }

    private static Locator section(Page page, String name) {
        return page.locator("section").filter(new Locator.FilterOptions()
                .setHas(page.getByRole(AriaRole.HEADING, new Page.GetByRoleOptions().setName(name))));
    }

    private static Locator zone(Page page) {
        return page.getByRole(AriaRole.COMBOBOX, new Page.GetByRoleOptions().setName("Time zone"));
    }

    private static void type(Page page, String text) {
        zone(page).click();
        zone(page).fill(text);
    }

    /** As the page shows it, such as GMT+1: in summer Prague's is another one. */
    private static String offsetNow(String zone) {
        int minutes = ZoneId.of(zone).getRules().getOffset(Instant.now()).getTotalSeconds() / 60;
        String rest = minutes % 60 == 0 ? "" : ":%02d".formatted(Math.abs(minutes % 60));
        return minutes == 0 ? "GMT" : "GMT%+d%s".formatted(minutes / 60, rest);
    }

    static void open(Page page, String name) {
        row(page, name).locator("summary").click();
    }

    static void logIn(Page page, String login, String password) {
        page.locator("[name=username]").fill(login);
        exactly(page, "Password").fill(password);
        button(page, "Log in").click();
    }

    static Locator exactly(Page page, String label) {
        return page.getByLabel(label, new Page.GetByLabelOptions().setExact(true));
    }

    static Locator button(Page page, String name) {
        return page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName(name));
    }
}
