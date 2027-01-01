package io.github.vojtechjanku.overpowered.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestBuilders.formLogin;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.response.SecurityMockMvcResultMatchers.authenticated;
import static org.springframework.security.test.web.servlet.response.SecurityMockMvcResultMatchers.unauthenticated;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.net.URI;
import java.util.UUID;

import io.github.vojtechjanku.overpowered.FakeGoogle;
import io.github.vojtechjanku.overpowered.FakeGoogle.Account;
import io.github.vojtechjanku.overpowered.TestMailbox;
import io.github.vojtechjanku.overpowered.TestcontainersConfiguration;

import jakarta.servlet.http.Cookie;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/**
 * "Continue with Google": a known account logs in, a new one only needs a nickname and a class, and
 * an existing player is never handed over on the strength of an address Google can't vouch for.
 */
@SpringBootTest(properties = {"GOOGLE_CLIENT_ID=the-game", "GOOGLE_CLIENT_SECRET=secret"})
@ActiveProfiles("google")
@AutoConfigureMockMvc
@Import({TestcontainersConfiguration.class, FakeGoogle.Configuration.class})
class GoogleLoginIntegrationTest {

    private static final String PASSWORD = "correct horse";

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcClient jdbc;

    @Autowired
    TestMailbox mailbox;

    @Autowired
    FakeGoogle google;

    private String name;
    private Account gmail;

    @BeforeEach
    void somebody() {
        name = "g" + UUID.randomUUID().toString().substring(0, 12);
        gmail = Account.of(name + "@gmail.com");
    }

    @Test
    void aNewPlayerPicksOnlyANicknameAndAClass() throws Exception {
        mvc.perform(get("/api/auth/options")).andExpect(jsonPath("$.google").value(true));
        var session = new MockHttpSession();
        continueWithGoogle(session, gmail).andExpect(redirectedUrl("/register.html?google")).andExpect(unauthenticated());
        mvc.perform(get("/api/auth/google").session(session))
                .andExpect(jsonPath("$.waiting").value(true)).andExpect(jsonPath("$.email").value(gmail.email()));

        Cookie remembered = registerWithGoogle(session, name).andExpect(status().isCreated()).andExpect(authenticated())
                .andReturn().getResponse().getCookie("remember-me");

        mvc.perform(get("/api/me").session(session)).andExpect(jsonPath("$.username").value(name));
        mvc.perform(get("/api/me/habits").session(session)).andExpect(jsonPath("$[0].title").isNotEmpty());
        // Confirmed already: Google vouches for it.
        mvc.perform(get("/api/me/email").session(session)).andExpect(jsonPath("$.email").value(gmail.email()));
        // The registration is over: nothing is left to register a second player with.
        mvc.perform(get("/api/auth/google").session(session)).andExpect(jsonPath("$.waiting").value(false));
        // Stays logged in without a password too.
        mvc.perform(get("/api/me").cookie(remembered)).andExpect(jsonPath("$.username").value(name));
    }

    @Test
    void fromThenOnGoogleLogsThePlayerIn() throws Exception {
        newGooglePlayer(name, gmail);

        // By Google's id: people change their address.
        var renamed = new Account(gmail.id(), "new-" + gmail.email(), true, null);
        var login = continueWithGoogle(new MockHttpSession(), renamed).andExpect(redirectedUrl("/"))
                .andExpect(authenticated().withUsername(name)).andReturn();

        mvc.perform(get("/api/me").cookie(login.getResponse().getCookie("remember-me")))
                .andExpect(jsonPath("$.username").value(name));
    }

    @Test
    void aTakenNicknameCanBeTriedAgain() throws Exception {
        newPlayer("taken" + name, null);
        var session = new MockHttpSession();
        continueWithGoogle(session, gmail);

        registerWithGoogle(session, "taken" + name).andExpect(status().isConflict()).andExpect(unauthenticated());
        registerWithGoogle(session, "no spaces").andExpect(status().isBadRequest());
        registerWithGoogle(session, name).andExpect(status().isCreated());
    }

    @Test
    void nobodyRegistersThroughGoogleWithoutGoogle() throws Exception {
        registerWithGoogle(new MockHttpSession(), name).andExpect(status().isGone());
    }

    @Test
    void aConfirmedGmailAddressLeadsToItsPlayer() throws Exception {
        newPlayer(name, gmail.email().toUpperCase());

        continueWithGoogle(new MockHttpSession(), gmail).andExpect(redirectedUrl("/"))
                .andExpect(authenticated().withUsername(name));

        // Connected for good, whatever address either side has later.
        jdbc.sql("UPDATE app_user SET email = NULL WHERE username = :name").param("name", name).update();
        continueWithGoogle(new MockHttpSession(), gmail).andExpect(authenticated().withUsername(name));
    }

    @Test
    void soDoesAnAddressWhoseMailGoogleRuns() throws Exception {
        var school = new Account(UUID.randomUUID().toString(), name + "@school.example", true, "school.example");
        newPlayer(name, school.email());

        continueWithGoogle(new MockHttpSession(), school).andExpect(authenticated().withUsername(name));
    }

    /** Google checked such an address once, years ago maybe; its mailbox can be somebody else's by now. */
    @Test
    void withAnyOtherAddressThePlayerLogsInOnceAndIsConnected() throws Exception {
        Account elsewhere = Account.of(name + "@example.com");
        newPlayer(name, elsewhere.email());
        var session = new MockHttpSession();

        continueWithGoogle(session, elsewhere).andExpect(redirectedUrl("/login.html?google")).andExpect(unauthenticated());
        logIn(session, name, "wrong password", true).andExpect(redirectedUrl("/login.html?error&google"));
        logIn(session, name, PASSWORD, true).andExpect(redirectedUrl("/")).andExpect(authenticated());

        continueWithGoogle(new MockHttpSession(), elsewhere).andExpect(authenticated().withUsername(name));
    }

    @Test
    void anAddressNobodyConfirmedOpensNoAccount() throws Exception {
        // Ours: the player has only typed it in. Google's: it says it hasn't checked it.
        newPlayer(name, null);
        continueWithGoogle(new MockHttpSession(), Account.of(name + "@gmail.com"))
                .andExpect(redirectedUrl("/register.html?google")).andExpect(unauthenticated());

        newPlayer("x" + name, "x" + gmail.email());
        var unchecked = new Account(UUID.randomUUID().toString(), "x" + gmail.email(), false, null);
        var session = new MockHttpSession();
        continueWithGoogle(session, unchecked).andExpect(redirectedUrl("/register.html?google")).andExpect(unauthenticated());
        registerWithGoogle(session, "y" + name).andExpect(status().isCreated());
        mvc.perform(get("/api/me/email").session(session)).andExpect(jsonPath("$.email").isEmpty());
    }

    @Test
    void aSecondPlayerOfOnePersonDoesNotTakeTheFirstOnesEmail() throws Exception {
        Account elsewhere = Account.of(name + "@example.com");
        newPlayer(name, elsewhere.email());
        var session = new MockHttpSession();
        continueWithGoogle(session, elsewhere);

        registerWithGoogle(session, "second" + name).andExpect(status().isCreated());

        mvc.perform(get("/api/me/email").session(session)).andExpect(jsonPath("$.email").isEmpty());
        assertThat(emailOf(name)).isEqualTo(elsewhere.email());
        // No reminder to add one either: there is no password to forget.
        mvc.perform(get("/api/me/status").session(session)).andExpect(jsonPath("$.emailMissing").value(false));
    }

    /** Somebody else left their Google account waiting in this browser and a player just logs in. */
    @Test
    void anOrdinaryLoginConnectsNothing() throws Exception {
        newPlayer(name, null);
        var session = new MockHttpSession();
        continueWithGoogle(session, gmail).andExpect(redirectedUrl("/register.html?google"));

        logIn(session, name, PASSWORD, false).andExpect(authenticated());

        mvc.perform(get("/api/me/google").session(session)).andExpect(jsonPath("$.connected").value(false));
        mvc.perform(get("/api/auth/google").session(session)).andExpect(jsonPath("$.waiting").value(false));
    }

    @Test
    void aPlayerConnectsGoogleInTheSettings() throws Exception {
        newPlayer(name, null);
        var session = new MockHttpSession();
        logIn(session, name, PASSWORD, false);
        mvc.perform(get("/api/me/google").session(session))
                .andExpect(jsonPath("$.available").value(true))
                .andExpect(jsonPath("$.connected").value(false))
                .andExpect(jsonPath("$.password").value(true));

        // With the password, as for a new email: an unlocked phone must not be enough to get in for good.
        askToConnect(session, "wrong password").andExpect(status().isForbidden());
        askToConnect(session, PASSWORD).andExpect(status().isNoContent());
        comeBack(session, sendToGoogle(session, "?connect"), gmail)
                .andExpect(redirectedUrl("/account.html?google=connected")).andExpect(authenticated().withUsername(name));

        mvc.perform(get("/api/me/google").session(session)).andExpect(jsonPath("$.connected").value(true));
        continueWithGoogle(new MockHttpSession(), gmail).andExpect(authenticated().withUsername(name));
    }

    @Test
    void aGoogleAccountBelongsToOnePlayer() throws Exception {
        newGooglePlayer("first" + name, gmail);
        newPlayer(name, null);
        var session = new MockHttpSession();
        logIn(session, name, PASSWORD, false);
        askToConnect(session, PASSWORD);

        comeBack(session, sendToGoogle(session, "?connect"), gmail)
                .andExpect(redirectedUrl("/account.html?google=taken")).andExpect(authenticated().withUsername(name));

        mvc.perform(get("/api/me/google").session(session)).andExpect(jsonPath("$.connected").value(false));
        continueWithGoogle(new MockHttpSession(), gmail).andExpect(authenticated().withUsername("first" + name));
    }

    /** The player asked to connect, left, and somebody else taps the button on the login page. */
    @Test
    void theLoginPagesButtonNeverConnects() throws Exception {
        newPlayer(name, null);
        var session = new MockHttpSession();
        logIn(session, name, PASSWORD, false);
        askToConnect(session, PASSWORD);

        continueWithGoogle(session, gmail).andExpect(redirectedUrl("/register.html?google"));
        // Nor does the old wish come back later.
        comeBack(session, sendToGoogle(session, "?connect"), gmail).andExpect(redirectedUrl("/register.html?google"));
        mvc.perform(get("/api/me/google").session(session)).andExpect(jsonPath("$.connected").value(false));
    }

    /** Somebody who got hold of the password waits at Google's page while the player sets a new one. */
    @Test
    void aDeviceLoggedOutByANewPasswordConnectsNothing() throws Exception {
        newPlayer(name, gmail.email());
        var session = new MockHttpSession();
        logIn(session, name, PASSWORD, false);
        askToConnect(session, PASSWORD);
        URI sentTo = sendToGoogle(session, "?connect");

        mailbox.next(gmail.email()); // the one from the registration
        setPasswordByEmail("another horse");

        Account theirs = Account.of("thief" + name + "@gmail.com");
        comeBack(session, sentTo, theirs).andExpect(redirectedUrl("/register.html?google"));
        continueWithGoogle(new MockHttpSession(), theirs).andExpect(unauthenticated());
    }

    @Test
    void googleCanBeDisconnectedOnlyWithAPasswordToLogInWith() throws Exception {
        MockHttpSession session = newGooglePlayer(name, gmail);
        mvc.perform(get("/api/me/google").session(session)).andExpect(jsonPath("$.password").value(false));
        mvc.perform(delete("/api/me/google").session(session).with(csrf())).andExpect(status().isConflict());
        // There is no password, so none is right.
        mvc.perform(formLogin("/login").user(name).password("guess")).andExpect(unauthenticated());
        mvc.perform(put("/api/me/email").session(session).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\": \"other@example.com\", \"password\": \"guess\"}")).andExpect(status().isForbidden());

        // The email is the way to one, so it stays.
        mvc.perform(delete("/api/me/email").session(session).with(csrf())).andExpect(status().isConflict());

        // The link for a forgotten password sets the first one just as well.
        setPasswordByEmail(PASSWORD);

        var again = new MockHttpSession();
        logIn(again, name, PASSWORD, false).andExpect(authenticated());
        mvc.perform(delete("/api/me/google").session(again).with(csrf())).andExpect(status().isNoContent());
        mvc.perform(get("/api/me/google").session(again)).andExpect(jsonPath("$.connected").value(false));
    }

    @Test
    void whoChangesTheirMindAtGoogleIsBackWhereTheyWere() throws Exception {
        var session = new MockHttpSession();
        String state = query(sendToGoogle(session, ""), "state");
        mvc.perform(get("/login/oauth2/code/google").session(session).param("error", "access_denied").param("state", state))
                .andExpect(redirectedUrl("/login.html"));

        newPlayer(name, null);
        logIn(session, name, PASSWORD, false);
        askToConnect(session, PASSWORD);
        state = query(sendToGoogle(session, "?connect"), "state");
        mvc.perform(get("/login/oauth2/code/google").session(session).param("error", "access_denied").param("state", state))
                .andExpect(redirectedUrl("/account.html"));
        mvc.perform(get("/api/me").session(session)).andExpect(jsonPath("$.username").value(name));
    }

    @Test
    void anAnswerThatIsNotGooglesLogsNobodyIn() throws Exception {
        var session = new MockHttpSession();
        URI sentTo = sendToGoogle(session, "");
        mvc.perform(get("/login/oauth2/code/google").session(session).param("code", "made-up").param("state", query(sentTo, "state")))
                .andExpect(redirectedUrl("/login.html?google=failed")).andExpect(unauthenticated());

        // One that nobody asked for, or that comes a second time: an old page in the browser's history.
        mvc.perform(get("/login/oauth2/code/google").session(session).param("code", "made-up").param("state", "made-up"))
                .andExpect(redirectedUrl("/")).andExpect(unauthenticated());
    }

    // ---- A browser on its way to Google and back ----

    private ResultActions continueWithGoogle(MockHttpSession session, Account account) throws Exception {
        return comeBack(session, sendToGoogle(session, ""), account);
    }

    private URI sendToGoogle(MockHttpSession session, String parameters) throws Exception {
        return URI.create(mvc.perform(get("/oauth2/authorization/google" + parameters).session(session))
                .andExpect(status().is3xxRedirection()).andReturn().getResponse().getRedirectedUrl());
    }

    private ResultActions comeBack(MockHttpSession session, URI sentTo, Account account) throws Exception {
        var request = get("/login/oauth2/code/google").session(session);
        google.pick(sentTo, account).forEach(request::param);
        return mvc.perform(request);
    }

    private static String query(URI uri, String name) {
        return org.springframework.web.util.UriComponentsBuilder.fromUri(uri).build().getQueryParams().getFirst(name)
                .replace("%3D", "=");
    }

    private ResultActions registerWithGoogle(MockHttpSession session, String nickname) throws Exception {
        return mvc.perform(post("/api/auth/register/google").session(session).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content("""
                        {"username": "%s", "timezone": "Europe/Prague", "classCode": "BARD"}
                        """.formatted(nickname)));
    }

    private MockHttpSession newGooglePlayer(String nickname, Account account) throws Exception {
        var session = new MockHttpSession();
        continueWithGoogle(session, account);
        registerWithGoogle(session, nickname).andExpect(status().isCreated());
        return session;
    }

    /** A player with a password; {@code confirmed} is their confirmed email, if any. */
    private void newPlayer(String nickname, String confirmed) throws Exception {
        mvc.perform(post("/api/auth/register").with(csrf()).contentType(MediaType.APPLICATION_JSON).content("""
                        {"username": "%1$s", "password": "%2$s", "email": "%1$s@gmail.com",
                         "timezone": "Europe/Prague", "classCode": "BARD"}
                        """.formatted(nickname, PASSWORD))).andExpect(status().isCreated());
        jdbc.sql("UPDATE app_user SET email = :email WHERE username = :name")
                .param("email", confirmed).param("name", nickname).update();
    }

    private void setPasswordByEmail(String password) throws Exception {
        mvc.perform(post("/api/auth/password/forgot").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"player\": \"%s\"}".formatted(name))).andExpect(status().isAccepted());
        mvc.perform(post("/api/auth/password/reset").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"token\": \"%s\", \"password\": \"%s\"}".formatted(mailbox.nextToken(gmail.email()), password)))
                .andExpect(status().isOk());
    }

    private String emailOf(String nickname) {
        return jdbc.sql("SELECT email FROM app_user WHERE username = :name").param("name", nickname)
                .query(String.class).single();
    }

    private ResultActions logIn(MockHttpSession session, String user, String password, boolean connect) throws Exception {
        var request = post("/login").session(session).with(csrf()).param("username", user).param("password", password);
        return mvc.perform(connect ? request.param("google", "connect") : request);
    }

    private ResultActions askToConnect(MockHttpSession session, String password) throws Exception {
        return mvc.perform(post("/api/me/google").session(session).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"password\": \"%s\"}".formatted(password)));
    }
}
