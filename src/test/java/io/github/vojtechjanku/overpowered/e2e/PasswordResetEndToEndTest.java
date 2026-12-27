package io.github.vojtechjanku.overpowered.e2e;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.AriaRole;

import io.github.vojtechjanku.overpowered.TestMailbox;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** From an email typed at registration, or added later in the Aura Farm, to a new password. */
class PasswordResetEndToEndTest extends EndToEndTest {

    @Autowired
    TestMailbox mailbox;

    @Test
    void aForgottenPasswordIsReplacedThroughTheEmail() throws Exception {
        String username = uniqueUsername("forgot");
        String email = username + "@example.com";
        Page page = newPlayerPage();
        page.navigate(url("/register.html"));
        page.getByLabel("Username").fill(username);
        page.getByLabel("Password", new Page.GetByLabelOptions().setExact(true)).fill("correct horse");
        page.getByLabel("Repeat password").fill("correct horse");
        page.getByLabel("Email (optional)").fill(email);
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
        phone.getByLabel("Username or email").fill(username);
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
        assertThat(phone.getByLabel("Username or email")).isVisible();
    }

    @Test
    void anEmailIsAddedAndRemovedInTheAuraFarm() throws Exception {
        String username = uniqueUsername("address");
        String email = username + "@example.com";
        Page page = register(username, "Fighter");
        goTo(page, "Aura Farm");
        Locator box = page.locator("#email");
        assertThat(box.locator("form")).isHidden();
        box.locator("summary").click();

        box.getByLabel("Email").fill(email);
        box.getByLabel("Your password").fill("wrong horse");
        send(box);
        assertThat(toast(page)).hasText("That is not your password.");
        assertThat(box.getByLabel("Email")).hasValue(email);

        box.getByLabel("Your password").fill("correct horse");
        send(box);
        assertThat(box).containsText("Open the link sent to " + email);

        page.navigate(url("/confirm-email.html#" + mailbox.nextToken(email)));
        button(page, "Confirm my email").click();
        page.getByRole(AriaRole.LINK, new Page.GetByRoleOptions().setName("Go on")).click();
        page.waitForURL(url("/"));
        goTo(page, "Aura Farm");
        box.locator("summary").click();
        assertThat(box).containsText("Your email: " + email);

        box.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Remove")).click();
        assertThat(box).not().containsText(email);
    }

    private static void send(Locator box) {
        box.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Send the link")).click();
    }

    private static Locator button(Page page, String name) {
        return page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName(name));
    }
}
