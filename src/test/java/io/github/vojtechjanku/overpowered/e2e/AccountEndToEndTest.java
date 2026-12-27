package io.github.vojtechjanku.overpowered.e2e;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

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
        openAccount(page);
        assertThat(row(page, "Nickname")).containsText(before);

        // One row is open at a time, and none at first.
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

        openAccount(page);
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
                new Locator.GetByRoleOptions().setName("Account, add your email"));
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
        openAccount(page);
        assertThat(row(page, "Email").locator("summary")).containsText(email);

        Page phone = newPlayerPage();
        phone.navigate(url("/login.html"));
        assertThat(phone.getByLabel("Nickname or email")).isVisible();
        logIn(phone, email, "correct horse");
        phone.waitForURL(url("/"));

        // Another player with the same address learns it only from the link in the mailbox.
        Page second = register(uniqueUsername("second"), "Bard");
        openAccount(second);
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
        openAccount(page);
        assertThat(row(page, "End of the day").locator("summary")).containsText("Midnight");
        open(page, "End of the day");
        assertThat(page.getByLabel("Time zone")).hasValue("Europe/Prague");
        page.getByLabel("My day ends at").selectOption("3 a.m.");
        button(page, "Save").click();
        assertThat(toast(page)).hasText("Saved. It starts with your next day.");
        assertThat(row(page, "End of the day").locator("summary")).containsText("3 a.m.");
        assertThat(page.getByLabel("Time zone")).isHidden();

        // Away from home the zone of this device comes first in the list; nothing changes by itself.
        Page abroad = samePlayerIn(page, "Asia/Tokyo");
        abroad.navigate(url("/account.html"));
        open(abroad, "End of the day");
        assertThat(abroad.getByLabel("My day ends at")).hasValue("3");
        assertThat(abroad.getByLabel("Time zone")).hasValue("Europe/Prague");
        assertThat(abroad.getByLabel("Time zone").locator("optgroup").first().locator("option"))
                .hasText(new String[] {"Asia/Tokyo", "Europe/Prague"});
        abroad.getByLabel("Time zone").selectOption("Asia/Tokyo");
        button(abroad, "Save").click();
        assertThat(toast(abroad)).hasText("Saved. It starts with your next day.");
        abroad.reload();
        open(abroad, "End of the day");
        assertThat(abroad.getByLabel("Time zone")).hasValue("Asia/Tokyo");
    }

    @Test
    void thePageFitsASmallPhone() {
        Page page = register("w" + "x".repeat(20) + uniqueUsername("").substring(0, 9), "Fighter");
        openAccount(page);
        page.setViewportSize(320, 640);
        for (String row : new String[] {"Nickname", "Email", "Password", "End of the day"}) {
            open(page, row);
            assertThat(page.locator("html")).hasJSProperty("scrollWidth", 320);
        }
    }

    private static void openAccount(Page page) {
        page.locator(".topbar").getByRole(AriaRole.LINK, new Locator.GetByRoleOptions().setName("Account")).click();
        assertThat(page.getByRole(AriaRole.HEADING, new Page.GetByRoleOptions().setName("Account"))).isVisible();
        assertThat(row(page, "Nickname")).isVisible();
    }

    private static Locator row(Page page, String name) {
        return page.locator("details.setting").filter(new Locator.FilterOptions()
                .setHas(page.locator("summary h2").getByText(name, new Locator.GetByTextOptions().setExact(true))));
    }

    private static void open(Page page, String name) {
        row(page, name).locator("summary").click();
    }

    private static void logIn(Page page, String login, String password) {
        page.locator("[name=username]").fill(login);
        exactly(page, "Password").fill(password);
        button(page, "Log in").click();
    }

    private static Locator exactly(Page page, String label) {
        return page.getByLabel(label, new Page.GetByLabelOptions().setExact(true));
    }

    private static Locator button(Page page, String name) {
        return page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName(name));
    }
}
