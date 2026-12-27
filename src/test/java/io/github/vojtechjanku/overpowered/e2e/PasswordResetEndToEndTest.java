package io.github.vojtechjanku.overpowered.e2e;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.AriaRole;

import io.github.vojtechjanku.overpowered.TestMailbox;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** From an email typed at registration to a new password. */
class PasswordResetEndToEndTest extends EndToEndTest {

    @Autowired
    TestMailbox mailbox;

    @Test
    void aForgottenPasswordIsReplacedThroughTheEmail() throws Exception {
        String username = uniqueUsername("forgot");
        String email = username + "@example.com";
        Page page = newPlayerPage();
        page.navigate(url("/register.html"));
        page.getByLabel("Nickname").fill(username);
        page.getByLabel("Password", new Page.GetByLabelOptions().setExact(true)).fill("correct horse");
        page.getByLabel("Repeat password").fill("correct horse");
        page.getByLabel("Email").fill(email);
        page.getByRole(AriaRole.RADIO, new Page.GetByRoleOptions().setName("Bard")).check();
        button(page, "Register").click();
        page.waitForURL(url("/"));

        // Opening the link is not enough: a mail scanner opens links too. The player presses.
        page.navigate(url("/confirm-email.html#" + mailbox.nextToken(email)));
        button(page, "Confirm my email").click();
        assertThat(page.getByText("Email confirmed.")).isVisible();

        // On another device, without the password.
        Page phone = newPlayerPage();
        phone.navigate(url("/login.html"));
        phone.getByRole(AriaRole.LINK, new Page.GetByRoleOptions().setName("Forgot your password?")).click();
        phone.getByLabel("Nickname or email").fill(username);
        button(phone, "Send the link").click();
        assertThat(phone.locator("[data-message]")).containsText("a link is on its way");

        String token = mailbox.nextToken(email);
        // The first device opens the link while still logged in.
        page.navigate(url("/reset.html#" + token));
        page.getByLabel("New password", new Page.GetByLabelOptions().setExact(true)).fill("battery staple");
        page.getByLabel("Repeat new password").fill("battery stable");
        button(page, "Set the password").click();
        assertThat(page.getByLabel("Repeat new password"))
                .hasJSProperty("validationMessage", "The two passwords are not the same.");
        page.getByLabel("Repeat new password").fill("battery staple");
        button(page, "Set the password").click();
        page.waitForURL(url("/"));
        assertThat(openHabits(page).first()).isVisible();

        // The link is used up: the page says so and offers another one.
        phone.navigate(url("/reset.html#" + token));
        phone.getByLabel("New password", new Page.GetByLabelOptions().setExact(true)).fill("another password");
        phone.getByLabel("Repeat new password").fill("another password");
        button(phone, "Set the password").click();
        assertThat(phone.locator("[data-message]")).containsText("This link does not work any more.");
        assertThat(phone.getByLabel("Nickname or email")).isVisible();
    }

    private static Locator button(Page page, String name) {
        return page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName(name));
    }
}
