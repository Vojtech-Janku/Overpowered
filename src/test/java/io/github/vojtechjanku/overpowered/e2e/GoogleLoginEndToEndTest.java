package io.github.vojtechjanku.overpowered.e2e;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static io.github.vojtechjanku.overpowered.e2e.AccountEndToEndTest.button;
import static io.github.vojtechjanku.overpowered.e2e.AccountEndToEndTest.exactly;
import static io.github.vojtechjanku.overpowered.e2e.AccountEndToEndTest.logIn;
import static io.github.vojtechjanku.overpowered.e2e.AccountEndToEndTest.open;
import static io.github.vojtechjanku.overpowered.e2e.AccountEndToEndTest.openSettings;
import static io.github.vojtechjanku.overpowered.e2e.AccountEndToEndTest.row;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.AriaRole;

import io.github.vojtechjanku.overpowered.FakeGoogle;
import io.github.vojtechjanku.overpowered.FakeGoogle.Account;
import io.github.vojtechjanku.overpowered.TestMailbox;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;

/** "Continue with Google", in the browser: registration, the login, and the row in the settings. */
@ActiveProfiles("google")
@TestPropertySource(properties = {"GOOGLE_CLIENT_ID=the-game", "GOOGLE_CLIENT_SECRET=secret"})
@Import(FakeGoogle.Configuration.class)
class GoogleLoginEndToEndTest extends EndToEndTest {

    @Autowired
    FakeGoogle google;

    @Autowired
    TestMailbox mailbox;

    @Test
    void aNewPlayerPicksANicknameAndAClassAndNothingElse() {
        String taken = uniqueUsername("taken");
        register(taken, "Bard");
        String username = uniqueUsername("Archie");
        Account account = account(username + "@gmail.com");

        Page page = newPlayerPage();
        page.navigate(url("/register.html"));
        continueWithGoogle(page, account);
        assertThat(page.getByText("Signed in with Google as " + account.email())).isVisible();
        assertThat(page.getByLabel("Email")).hasCount(0);
        assertThat(exactly(page, "Password")).hasCount(0);
        assertThat(link(page, "Continue with Google")).isHidden();

        page.getByLabel("Nickname").fill(taken);
        page.getByRole(AriaRole.RADIO, new Page.GetByRoleOptions().setName("Sorcerer")).check();
        button(page, "Register").click();
        assertThat(page.getByLabel("Nickname")).hasJSProperty("validationMessage", "That nickname is taken.");
        page.getByLabel("Nickname").fill(username);
        button(page, "Register").click();
        page.waitForURL(url("/"));
        assertThat(openHabits(page).first()).isVisible();

        // On another device one tap is enough.
        Page phone = newPlayerPage();
        phone.navigate(url("/login.html"));
        continueWithGoogle(phone, account);
        phone.waitForURL(url("/"));
        openSettings(phone);
        assertThat(row(phone, "Nickname")).containsText(username);
    }

    @Test
    void aPlayerWhoHasNotConnectedGoogleIsSentToTheSettings() {
        String username = uniqueUsername("old");
        register(username, "Fighter");

        Page phone = newPlayerPage();
        phone.navigate(url("/login.html"));
        continueWithGoogle(phone, account(uniqueUsername("other") + "@gmail.com"));
        assertThat(phone.getByText("Already a player? Log in, then connect Google in the settings.")).isVisible();
        link(phone, "Log in").click();
        assertThat(link(phone, "Continue with Google")).isVisible();
        logIn(phone, username, "correct horse");
        phone.waitForURL(url("/"));
        openSettings(phone);
        assertThat(row(phone, "Google").locator("summary")).containsText("Not connected");
    }

    /** Google only checked this address once, so the email alone is not enough, and a second player is not offered. */
    @Test
    void anEmailThatHasAPlayerAsksForThePassword() throws Exception {
        String username = uniqueUsername("work");
        String email = username + "@example.com";
        Page page = register(username, "Fighter");
        page.navigate(url("/confirm-email.html#" + mailbox.nextToken(email)));
        button(page, "Confirm my email").click();
        assertThat(page.getByText("Email confirmed.")).isVisible();

        Page phone = newPlayerPage();
        phone.navigate(url("/register.html"));
        continueWithGoogle(phone, account(email));
        assertThat(phone.locator("[data-message]"))
                .hasText("Your Google email already has a player. Log in, then connect Google in the settings.");
        assertThat(link(phone, "Continue with Google")).isHidden();
        logIn(phone, username, "correct horse");
        phone.waitForURL(url("/"));
    }

    @Test
    void googleIsConnectedAndDisconnectedInTheSettings() {
        Account account = account(uniqueUsername("mine") + "@gmail.com");
        Page page = register(uniqueUsername("settings"), "Bard");
        openSettings(page);
        Locator google = row(page, "Google");
        assertThat(google.locator("summary")).containsText("Not connected");
        open(page, "Google");
        google.getByLabel("Your password").fill("wrong horse");
        button(page, "Connect Google").click();
        assertThat(toast(page)).hasText("That is not your password.");
        google.getByLabel("Your password").fill("correct horse");
        button(page, "Connect Google").click();
        link(page, account.email()).click();
        assertThat(toast(page)).hasText("Google connected.");
        assertThat(google.locator("summary")).containsText("Connected");
        // Said once, not at every reload.
        page.waitForURL(url("/account.html"));

        Page phone = newPlayerPage();
        phone.navigate(url("/login.html"));
        continueWithGoogle(phone, account);
        phone.waitForURL(url("/"));

        // One Google account, one player.
        Page second = register(uniqueUsername("second"), "Bard");
        openSettings(second);
        open(second, "Google");
        row(second, "Google").getByLabel("Your password").fill("correct horse");
        button(second, "Connect Google").click();
        link(second, account.email()).click();
        assertThat(toast(second)).hasText("Another player has that Google account.");
        assertThat(row(second, "Google").locator("summary")).containsText("Not connected");

        open(page, "Google");
        button(page, "Disconnect").click();
        assertThat(google.locator("summary")).containsText("Not connected");
        assertThat(google.getByLabel("Your password")).isVisible();
    }

    @Test
    void aPlayerWithoutAPasswordSetsOneByEmail() throws Exception {
        String username = uniqueUsername("nopass");
        Account account = account(username + "@gmail.com");
        Page page = newPlayerPage();
        page.navigate(url("/register.html"));
        continueWithGoogle(page, account);
        page.getByLabel("Nickname").fill(username);
        page.getByRole(AriaRole.RADIO, new Page.GetByRoleOptions().setName("Bard")).check();
        button(page, "Register").click();
        page.waitForURL(url("/"));

        openSettings(page);
        open(page, "Google");
        assertThat(row(page, "Google")).containsText("To disconnect it, set a password first.");
        assertThat(button(page, "Disconnect")).hasCount(0);
        open(page, "Email");
        assertThat(row(page, "Email")).containsText("To change it, set a password first.");
        assertThat(page.getByLabel("New email")).isHidden();
        assertThat(button(page, "Remove")).hasCount(0);
        open(page, "Password");
        assertThat(page.getByLabel("Current password")).isHidden();
        button(page, "Email me a link to set one").click();
        assertThat(row(page, "Password")).containsText("A link is on its way to " + account.email());

        page.navigate(url("/reset.html#" + mailbox.nextToken(account.email())));
        exactly(page, "New password").fill("battery staple");
        page.getByLabel("Repeat new password").fill("battery staple");
        button(page, "Set the password").click();
        page.waitForURL(url("/"));
        openSettings(page);
        open(page, "Google");
        button(page, "Disconnect").click();
        assertThat(row(page, "Google").locator("summary")).containsText("Not connected");
        open(page, "Password");
        assertThat(page.getByLabel("Current password")).isVisible();
    }

    @Test
    void leavingGoogleLeadsBackToTheLoginPage() {
        Page page = newPlayerPage();
        page.navigate(url("/login.html"));
        link(page, "Continue with Google").click();
        link(page, "Cancel").click();
        page.waitForURL(url("/login.html"));
        assertThat(page.locator("[data-message]")).isHidden();

        page.navigate(url("/login.html?google=failed"));
        assertThat(page.locator("[data-message]")).hasText("Google did not log you in. Try again.");
    }

    /** The session with the Google account has ended, or the address is an old bookmark. */
    @Test
    void withNobodyFromGoogleThePagesAreTheOrdinaryOnes() {
        Page page = newPlayerPage();
        page.navigate(url("/register.html?google"));
        assertThat(link(page, "Continue with Google")).isVisible();
        assertThat(page.getByLabel("Email")).isVisible();
        page.navigate(url("/login.html?google"));
        assertThat(link(page, "Continue with Google")).isVisible();

        // It ends while the page is open: Google is asked once more, and the player is back.
        Account account = account(uniqueUsername("slow") + "@gmail.com");
        continueWithGoogle(page, account);
        assertThat(page.getByText("Signed in with Google as")).isVisible();
        page.context().clearCookies();
        page.getByLabel("Nickname").fill(uniqueUsername("slow"));
        page.getByRole(AriaRole.RADIO, new Page.GetByRoleOptions().setName("Bard")).check();
        button(page, "Register").click();
        link(page, account.email()).click();
        assertThat(page.getByText("Signed in with Google as " + account.email())).isVisible();
    }

    private Account account(String email) {
        Account account = Account.of(email);
        google.knows(account);
        return account;
    }

    private static void continueWithGoogle(Page page, Account account) {
        link(page, "Continue with Google").click();
        link(page, account.email()).click();
    }

    private static Locator link(Page page, String name) {
        return page.getByRole(AriaRole.LINK, new Page.GetByRoleOptions().setName(name).setExact(true));
    }
}
