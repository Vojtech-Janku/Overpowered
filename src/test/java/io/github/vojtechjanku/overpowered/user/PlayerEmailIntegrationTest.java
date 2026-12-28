package io.github.vojtechjanku.overpowered.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

import io.github.vojtechjanku.overpowered.TestMailbox;
import io.github.vojtechjanku.overpowered.TestPlayers;
import io.github.vojtechjanku.overpowered.TestPlayers.Player;
import io.github.vojtechjanku.overpowered.TestcontainersConfiguration;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/**
 * The player's email: a second login and the way to a forgotten password, used only once the player
 * has opened the link sent to it. A typo would otherwise hand the account to a stranger.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class PlayerEmailIntegrationTest {

    /** What TestPlayers registers with. */
    private static final String PASSWORD = "long enough";

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcClient jdbc;

    @Autowired
    TestMailbox mailbox;

    private Player player;
    private String address;

    @BeforeEach
    void aPlayerWithoutAnEmail() throws Exception {
        // As everybody was before the server could send email, or after removing it.
        player = new TestPlayers(mvc, jdbc).register("BARD");
        jdbc.sql("DELETE FROM account_link WHERE user_id = :id").param("id", player.id()).update();
        address = UUID.randomUUID().toString().substring(0, 12) + "@example.com";
    }

    @Test
    void anEmailCountsOnlyOnceItIsConfirmed() throws Exception {
        email().andExpect(jsonPath("$.email").isEmpty()).andExpect(jsonPath("$.pending").isEmpty());

        ask(address, PASSWORD).andExpect(status().isOk())
                .andExpect(jsonPath("$.email").isEmpty())
                .andExpect(jsonPath("$.pending").value(address));
        assertThat(saved()).isNull();

        SimpleMailMessage mail = mailbox.next(address);
        assertThat(mail.getSubject()).isEqualTo("Confirm your email address for Overpowered");
        String name = jdbc.sql("SELECT username FROM app_user WHERE id = :id").param("id", player.id()).query(String.class).single();
        assertThat(mail.getText()).startsWith("Hello " + name + ",\n")
                .contains("\nhttp://localhost:8080/confirm-email.html#")
                .contains("Overpowered\nhttp://localhost:8080\n")
                .doesNotContain("%");
        confirm(TestMailbox.tokenIn(mail)).andExpect(status().isNoContent());

        email().andExpect(jsonPath("$.email").value(address)).andExpect(jsonPath("$.pending").isEmpty());
        confirm(TestMailbox.tokenIn(mail)).andExpect(status().isGone());
    }

    @Test
    void aNewAddressReplacesTheOldOneWhenItIsConfirmed() throws Exception {
        ask(address, PASSWORD);
        confirm(mailbox.nextToken(address));
        forgot(address);
        String resetToOld = mailbox.nextToken(address);

        ask("typo-" + address, PASSWORD);
        String typo = mailbox.nextToken("typo-" + address);
        ask("new-" + address, PASSWORD);
        assertThat(saved()).isEqualTo(address);

        // The first of the two asked for is not wanted any more.
        confirm(typo).andExpect(status().isGone());
        confirm(mailbox.nextToken("new-" + address)).andExpect(status().isNoContent());
        assertThat(saved()).isEqualTo("new-" + address);
        // Nor does a link in the old mailbox open the account.
        reset(resetToOld).andExpect(status().isGone());
    }

    @Test
    void itTakesThePassword() throws Exception {
        // A phone left on the table must not be enough to take the account over for good.
        ask(address, "wrong password").andExpect(status().isForbidden());

        email().andExpect(jsonPath("$.pending").isEmpty());
    }

    @Test
    void thePlayerCanRemoveIt() throws Exception {
        ask(address, PASSWORD);
        confirm(mailbox.nextToken(address));
        forgot(address);
        String reset = mailbox.nextToken(address);
        ask("new-" + address, PASSWORD);

        mvc.perform(delete("/api/me/email").session(player.session()).with(csrf()))
                .andExpect(status().isNoContent());

        email().andExpect(jsonPath("$.email").isEmpty()).andExpect(jsonPath("$.pending").isEmpty());
        reset(reset).andExpect(status().isGone());
        confirm(mailbox.nextToken("new-" + address)).andExpect(status().isGone());
    }

    @Test
    void onlyAnAddressIsAccepted() throws Exception {
        for (String bad : new String[] {"", "nobody", "a@b", "a b@example.com", "a@example.com,b@example.com",
                "x".repeat(250) + "@example.com"}) {
            ask(bad, PASSWORD).andExpect(status().isBadRequest());
        }
    }

    @Test
    @Timeout(value = 10, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
    void aHugeAddressIsRefusedAtOnce() throws Exception {
        // Checked against the pattern naively, this takes hours: each dot could be the last one.
        register("h" + address.substring(0, 12).replace('-', '_'), "a@" + ".".repeat(1_000_000) + "@")
                .andExpect(status().isBadRequest());
    }

    @Test
    void twoLinksAskedForAtTheSameMomentAreNoError() throws Exception {
        ask(address, PASSWORD);
        jdbc.sql("""
                INSERT INTO account_link (token_hash, user_id, purpose, email, created_at, expires_at)
                SELECT reverse(token_hash), user_id, purpose, 'newer-' || email, created_at + interval '1 second', expires_at
                FROM account_link WHERE email = :email
                """).param("email", address).update();

        email().andExpect(jsonPath("$.pending").value("newer-" + address));
    }

    @Test
    void oneAddressGetsSixLinksAnHour() throws Exception {
        for (int i = 0; i < 6; i++) {
            ask(address, PASSWORD).andExpect(status().isOk());
        }
        ask(address, PASSWORD).andExpect(status().isTooManyRequests());
        // The last link still works.
        email().andExpect(jsonPath("$.pending").value(address));
    }

    @Test
    void anEmailGivenAtRegistrationGetsTheSameLink() throws Exception {
        String name = "r" + UUID.randomUUID().toString().substring(0, 12);
        register(name, address).andExpect(status().isCreated());

        SimpleMailMessage mail = mailbox.next(address);
        assertThat(mail.getText()).contains(name);
        confirm(TestMailbox.tokenIn(mail)).andExpect(status().isNoContent());
        assertThat(jdbc.sql("SELECT email FROM app_user WHERE username = :name").param("name", name)
                .query(String.class).single()).isEqualTo(address);
    }

    @Test
    void registrationChecksTheEmail() throws Exception {
        register("e" + UUID.randomUUID().toString().substring(0, 12), "nobody").andExpect(status().isBadRequest());
    }

    @Test
    void itTakesALogin() throws Exception {
        mvc.perform(get("/api/me/email")).andExpect(status().isUnauthorized());
    }

    private ResultActions email() throws Exception {
        return mvc.perform(get("/api/me/email").session(player.session())).andExpect(status().isOk());
    }

    private ResultActions ask(String email, String password) throws Exception {
        return mvc.perform(put("/api/me/email").session(player.session()).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content("""
                        {"email": "%s", "password": "%s"}
                        """.formatted(email, password)));
    }

    private ResultActions confirm(String token) throws Exception {
        return send("/api/auth/email/confirm", """
                {"token": "%s"}
                """.formatted(token));
    }

    private void forgot(String who) throws Exception {
        send("/api/auth/password/forgot", """
                {"player": "%s"}
                """.formatted(who)).andExpect(status().isAccepted());
    }

    private ResultActions reset(String token) throws Exception {
        return send("/api/auth/password/reset", """
                {"token": "%s", "password": "battery staple"}
                """.formatted(token));
    }

    private ResultActions register(String name, String email) throws Exception {
        return send("/api/auth/register", """
                {"username": "%s", "password": "long enough", "displayName": "", "timezone": "UTC",
                 "classCode": "BARD", "email": "%s"}
                """.formatted(name, email));
    }

    private ResultActions send(String url, String json) throws Exception {
        return mvc.perform(post(url).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private String saved() {
        return jdbc.sql("SELECT email FROM app_user WHERE id = :id").param("id", player.id())
                .query((rs, n) -> rs.getString(1)).list().getFirst();
    }
}
