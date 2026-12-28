package io.github.vojtechjanku.overpowered.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestBuilders.formLogin;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.response.SecurityMockMvcResultMatchers.authenticated;
import static org.springframework.security.test.web.servlet.response.SecurityMockMvcResultMatchers.unauthenticated;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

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
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

/**
 * A forgotten password: a link sent to the player's confirmed email sets a new one, once and
 * within an hour, and logs every device out. The answer never tells whether there is such a player.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class PasswordResetIntegrationTest {

    private static final String OLD = "correct horse";
    private static final String NEW = "battery staple";

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcClient jdbc;

    @Autowired
    TestMailbox mailbox;

    private String username;
    private String email;

    @BeforeEach
    void aPlayerWithAConfirmedEmail() throws Exception {
        username = "p" + UUID.randomUUID().toString().substring(0, 12);
        email = username + "@example.com";
        register(username, OLD).andExpect(status().isCreated());
        confirmed(username, email);
    }

    @Test
    void theLinkSetsANewPassword() throws Exception {
        forgot(username).andExpect(status().isAccepted());

        SimpleMailMessage mail = mailbox.next(email);
        assertThat(mail.getFrom()).contains("noreply@");
        assertThat(mail.getSubject()).isEqualTo("Reset your Overpowered password");
        assertThat(mail.getText()).startsWith("Hello " + username + ",\n")
                .contains("\nhttp://localhost:8080/reset.html#")
                .contains("Overpowered\nhttp://localhost:8080\n")
                .doesNotContain("%");
        // The page logs the player in with it: whoever forgot the password may not know the name either.
        reset(TestMailbox.tokenIn(mail), NEW).andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value(username));

        mvc.perform(formLogin("/login").user(username).password(OLD)).andExpect(unauthenticated());
        mvc.perform(formLogin("/login").user(username).password(NEW)).andExpect(authenticated());
    }

    @Test
    void theEmailItselfWorksInPlaceOfTheUsername() throws Exception {
        forgot(" " + email.toUpperCase() + " ").andExpect(status().isAccepted());

        assertThat(mailbox.next(email).getText()).contains(username);
    }

    @Test
    void theAnswerIsTheSameWhenThereIsNobodyToWriteTo() throws Exception {
        String withoutEmail = "n" + username.substring(1);
        register(withoutEmail, OLD).andExpect(status().isCreated());

        for (String who : new String[] {withoutEmail, "nobody-" + username, "nobody-" + email}) {
            forgot(who).andExpect(status().isAccepted());
        }

        assertThat(jdbc.sql("""
                SELECT count(*) FROM account_link l JOIN app_user u ON u.id = l.user_id
                WHERE u.username = :name AND l.purpose = 'RESET_PASSWORD'
                """).param("name", withoutEmail).query(Long.class).single()).isZero();
    }

    @Test
    void aLinkWorksOnce() throws Exception {
        forgot(username);
        forgot(username);
        String first = mailbox.nextToken(email);
        String second = mailbox.nextToken(email);

        reset(second, NEW).andExpect(status().isOk());

        // Neither again nor through the other link: an older email must not undo the new password.
        reset(second, "another password").andExpect(status().isGone());
        reset(first, "another password").andExpect(status().isGone());
        mvc.perform(formLogin("/login").user(username).password(NEW)).andExpect(authenticated());
    }

    @Test
    void aLinkEndsAfterAnHour() throws Exception {
        forgot(username);
        String token = mailbox.nextToken(email);
        assertThat(jdbc.sql("""
                SELECT l.expires_at - l.created_at = interval '1 hour'
                FROM account_link l JOIN app_user u ON u.id = l.user_id
                WHERE u.username = :name AND l.purpose = 'RESET_PASSWORD'
                """).param("name", username).query(Boolean.class).single()).isTrue();

        jdbc.sql("""
                UPDATE account_link SET expires_at = now() - interval '1 second'
                WHERE user_id = (SELECT id FROM app_user WHERE username = :name)
                """).param("name", username).update();

        reset(token, NEW).andExpect(status().isGone());
        reset("no-such-link", NEW).andExpect(status().isGone());
        mvc.perform(formLogin("/login").user(username).password(OLD)).andExpect(authenticated());
    }

    @Test
    void theDatabaseDoesNotHoldTheLink() throws Exception {
        forgot(username);
        String token = mailbox.nextToken(email);

        assertThat(jdbc.sql("SELECT count(*) FROM account_link WHERE token_hash = :token")
                .param("token", token).query(Long.class).single()).isZero();
    }

    @Test
    void everyDeviceIsLoggedOut() throws Exception {
        MvcResult phone = logIn(username, OLD);
        Cookie remembered = phone.getResponse().getCookie("remember-me");
        // A device whose session came from the cookie alone, as on every day after the first.
        MockHttpSession tablet = sessionOf(mvc.perform(get("/api/me").cookie(remembered))
                .andExpect(status().isOk()).andReturn());
        String other = "o" + username.substring(1);
        register(other, OLD).andExpect(status().isCreated());
        MockHttpSession someoneElse = sessionOf(logIn(other, OLD));

        forgot(username);
        reset(mailbox.nextToken(email), NEW).andExpect(status().isOk());

        for (MockHttpSession device : new MockHttpSession[] {sessionOf(phone), tablet}) {
            // Sent to the same address once more, now as nobody.
            mvc.perform(get("/api/me").session(device)).andExpect(redirectedUrl("/api/me"));
            mvc.perform(get("/api/me").session(device)).andExpect(status().isUnauthorized());
        }
        // The cookie is signed with the password, so the old one ends with it.
        mvc.perform(get("/api/me").cookie(remembered)).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/me").session(someoneElse)).andExpect(status().isOk());
    }

    @Test
    void oneAddressGetsSixLinksAnHour() throws Exception {
        for (int i = 0; i < 8; i++) {
            forgot(username).andExpect(status().isAccepted());
        }

        assertThat(linksTo(email)).isEqualTo(6);
        jdbc.sql("UPDATE account_link SET created_at = created_at - interval '61 minutes' WHERE email = :email")
                .param("email", email).update();
        forgot(username).andExpect(status().isAccepted());
        assertThat(linksTo(email)).isEqualTo(7);
    }

    @Test
    void theNewPasswordFollowsTheRulesOfRegistration() throws Exception {
        forgot(username);
        String token = mailbox.nextToken(email);
        // BCrypt takes 72 bytes, and a letter with an accent is two: these are 40 letters, 80 bytes.
        String tooManyBytes = "ž".repeat(40);

        for (String bad : new String[] {"", "short", "x".repeat(73), tooManyBytes}) {
            reset(token, bad).andExpect(status().isBadRequest());
            register("q" + UUID.randomUUID().toString().substring(0, 12), bad).andExpect(status().isBadRequest());
        }
        // A refused password doesn't use the link up.
        reset(token, "ž".repeat(36)).andExpect(status().isOk());
        logIn(username, "ž".repeat(36));
    }

    @Test
    void thePagesOfTheLinksNeedNoLogin() throws Exception {
        mvc.perform(get("/reset.html")).andExpect(status().isOk());
        mvc.perform(get("/confirm-email.html")).andExpect(status().isOk());
        mvc.perform(get("/api/auth/options")).andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value(true));
    }

    private ResultActions forgot(String player) throws Exception {
        return send("/api/auth/password/forgot", """
                {"player": "%s"}
                """.formatted(player));
    }

    private ResultActions reset(String token, String password) throws Exception {
        return send("/api/auth/password/reset", """
                {"token": "%s", "password": "%s"}
                """.formatted(token, password));
    }

    private ResultActions register(String name, String password) throws Exception {
        return send("/api/auth/register", """
                {"username": "%s", "password": "%s", "displayName": "", "timezone": "UTC", "classCode": "BARD",
                 "email": "%s@unconfirmed.example"}
                """.formatted(name, password, name));
    }

    private ResultActions send(String url, String json) throws Exception {
        return mvc.perform(post(url).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private void confirmed(String name, String address) {
        jdbc.sql("UPDATE app_user SET email = :email WHERE username = :name")
                .param("email", address).param("name", name).update();
    }

    private long linksTo(String address) {
        return jdbc.sql("SELECT count(*) FROM account_link WHERE email = :email")
                .param("email", address).query(Long.class).single();
    }

    private MvcResult logIn(String name, String password) throws Exception {
        return mvc.perform(formLogin("/login").user(name).password(password))
                .andExpect(authenticated()).andReturn();
    }

    private static MockHttpSession sessionOf(MvcResult result) {
        return (MockHttpSession) result.getRequest().getSession(false);
    }
}
