package io.github.vojtechjanku.overpowered.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestBuilders.formLogin;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.response.SecurityMockMvcResultMatchers.authenticated;
import static org.springframework.security.test.web.servlet.response.SecurityMockMvcResultMatchers.unauthenticated;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Base64;
import java.util.UUID;

import io.github.vojtechjanku.overpowered.TestMailbox;
import io.github.vojtechjanku.overpowered.TestcontainersConfiguration;
import jakarta.servlet.http.Cookie;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.web.authentication.rememberme.TokenBasedRememberMeServices;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** What a player can change about their account: the nickname and the password, and the email as a login. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class AccountIntegrationTest {

    private static final String OLD = "correct horse";
    private static final String NEW = "battery staple";

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcClient jdbc;

    @Autowired
    TestMailbox mailbox;

    @Value("${overpowered.remember-me-key}")
    String rememberMeKey;

    private String name;
    private String email;
    private MvcResult login;
    private MockHttpSession session;

    @BeforeEach
    void aPlayer() throws Exception {
        name = "a" + UUID.randomUUID().toString().substring(0, 12);
        email = name + "@example.com";
        register(name, email).andExpect(status().isCreated());
        login = logIn(name, OLD);
        session = sessionOf(login);
    }

    // ---- The bell at the end of staring into a wall ----

    @Test
    void theWallsBellIsOffUntilThePlayerTurnsItOn() throws Exception {
        bellIs(false);
        String path = "/api/me/wall-bell";
        send(put(path).session(session), "{\"on\": true}").andExpect(status().isOk())
                .andExpect(jsonPath("$.wallBell").value(true));
        bellIs(true);
        send(put(path).session(session), "{}").andExpect(status().isBadRequest());
        bellIs(true);
        send(put(path).session(session), "{\"on\": false}").andExpect(status().isOk());
        bellIs(false);
    }

    /** The settings show it, and the Monastery rings it. */
    private void bellIs(boolean on) throws Exception {
        mvc.perform(get("/api/me").session(session)).andExpect(jsonPath("$.wallBell").value(on));
        mvc.perform(get("/api/monastery").session(session)).andExpect(jsonPath("$.wallBell").value(on));
    }

    // ---- The email as a login ----

    @Test
    void aConfirmedEmailLogsThePlayerIn() throws Exception {
        // Not before: anyone could type an address that is not theirs.
        mvc.perform(formLogin("/login").user(email).password(OLD)).andExpect(unauthenticated());

        confirm(mailbox.nextToken(email)).andExpect(status().isNoContent());

        MvcResult byEmail = logIn(" " + email.toUpperCase() + " ", OLD);
        mvc.perform(get("/api/me").session(sessionOf(byEmail))).andExpect(jsonPath("$.username").value(name));
        mvc.perform(formLogin("/login").user(email).password("wrong horse")).andExpect(unauthenticated());
    }

    @Test
    void anEmailBelongsToOnePlayer() throws Exception {
        confirm(mailbox.nextToken(email)).andExpect(status().isNoContent());

        // Neither asking for it nor registering with it tells a stranger that somebody plays with it.
        String second = "b" + name.substring(1);
        register(second, email.toUpperCase()).andExpect(status().isCreated());
        String token = mailbox.nextToken(email.toUpperCase());
        // Whoever opens the link has the mailbox, so they may know.
        confirm(token).andExpect(status().isConflict());
        assertThat(emailOf(second)).isNull();

        // It is free again once the first player lets it go, and the link still works.
        send(delete("/api/me/email").session(session), "").andExpect(status().isNoContent());
        confirm(token).andExpect(status().isNoContent());
        assertThat(emailOf(second)).isEqualToIgnoringCase(email);
    }

    /** The dotless i is another letter, but its capital is the ordinary I: comparing capitals would mix the two up. */
    @Test
    void aLookalikeEmailIsAnotherOne() throws Exception {
        jdbc.sql("UPDATE app_user SET email = :email WHERE username = :name")
                .param("email", "i" + email).param("name", name).update();
        String second = "b" + name.substring(1);
        register(second, second + "@example.com").andExpect(status().isCreated());
        jdbc.sql("UPDATE app_user SET email = :email WHERE username = :name")
                .param("email", "\u0131" + email).param("name", second).update();

        MvcResult byEmail = logIn("i" + email, OLD);
        mvc.perform(get("/api/me").session(sessionOf(byEmail))).andExpect(jsonPath("$.username").value(name));
    }

    @Test
    void aNewPlayerNeedsAnEmail() throws Exception {
        for (String none : new String[] {"", " "}) {
            register("c" + UUID.randomUUID().toString().substring(0, 12), none).andExpect(status().isBadRequest());
        }
    }

    @Test
    void theStatusSaysWhenTheEmailIsMissing() throws Exception {
        // Waiting to be confirmed is enough for now.
        emailMissing(false);
        send(delete("/api/me/email").session(session), "").andExpect(status().isNoContent());
        emailMissing(true);
        jdbc.sql("UPDATE app_user SET email = :email WHERE username = :name")
                .param("email", email).param("name", name).update();
        emailMissing(false);
    }

    // ---- The nickname ----

    @Test
    void aNewNicknameIsTheLoginAndTheNameOthersSee() throws Exception {
        String renamed = "N" + name.substring(1);
        nickname(renamed).andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value(renamed.toLowerCase()))
                .andExpect(jsonPath("$.displayName").value(renamed));

        // Nobody is logged out: this device stays, and so does one that only has the cookie.
        mvc.perform(get("/api/me").session(session)).andExpect(jsonPath("$.displayName").value(renamed));
        mvc.perform(get("/api/me").cookie(remembered(login))).andExpect(status().isOk())
                .andExpect(jsonPath("$.displayName").value(renamed));
        mvc.perform(formLogin("/login").user(name).password(OLD)).andExpect(unauthenticated());
        mvc.perform(formLogin("/login").user(renamed).password(OLD)).andExpect(authenticated());
    }

    @Test
    void aNicknameIsUnique() throws Exception {
        String other = "d" + name.substring(1);
        register(other, other + "@example.com").andExpect(status().isCreated());

        nickname(other.toUpperCase()).andExpect(status().isConflict());
        mvc.perform(get("/api/me").session(session)).andExpect(jsonPath("$.username").value(name));
        // Their own name in other letters is not taken.
        nickname(name.toUpperCase()).andExpect(status().isOk())
                .andExpect(jsonPath("$.displayName").value(name.toUpperCase()));
    }

    @Test
    void aNicknameFollowsTheRulesOfRegistration() throws Exception {
        for (String bad : new String[] {"", "ab", "two words", "a@b.cz", "x".repeat(33)}) {
            nickname(bad).andExpect(status().isBadRequest());
        }
    }

    // ---- The password ----

    @Test
    void aNewPasswordLogsTheOtherDevicesOut() throws Exception {
        MvcResult phone = logIn(name, OLD);

        MvcResult changed = password(OLD, NEW).andExpect(status().isNoContent()).andReturn();

        mvc.perform(get("/api/me").session(session)).andExpect(status().isOk());
        mvc.perform(get("/api/me").cookie(remembered(changed))).andExpect(status().isOk());
        mvc.perform(get("/api/me").session(sessionOf(phone))).andExpect(redirectedUrl("/api/me"));
        mvc.perform(get("/api/me").cookie(remembered(phone))).andExpect(status().isUnauthorized());
        mvc.perform(formLogin("/login").user(name).password(OLD)).andExpect(unauthenticated());
        mvc.perform(formLogin("/login").user(name).password(NEW)).andExpect(authenticated());
    }

    @Test
    void aNewPasswordTakesTheOldOneAndTheRulesOfRegistration() throws Exception {
        password("wrong horse", NEW).andExpect(status().isForbidden());
        password(OLD, "short").andExpect(status().isBadRequest());
        password("", NEW).andExpect(status().isBadRequest());
        mvc.perform(formLogin("/login").user(name).password(OLD)).andExpect(authenticated());
    }

    @Test
    void aNewPasswordEndsTheLinksOfAForgottenOne() throws Exception {
        confirm(mailbox.nextToken(email)).andExpect(status().isNoContent());
        send(post("/api/auth/password/forgot"), """
                {"player": "%s"}
                """.formatted(name)).andExpect(status().isAccepted());
        String link = mailbox.nextToken(email);

        password(OLD, NEW).andExpect(status().isNoContent());

        send(post("/api/auth/password/reset"), """
                {"token": "%s", "password": "another password"}
                """.formatted(link)).andExpect(status().isGone());
    }

    // ---- Cookies from before a nickname could change: they hold the name ----

    @Test
    void anOlderCookieStillLogsItsPlayerIn() throws Exception {
        Cookie older = cookieHoldingTheName();

        mvc.perform(get("/api/me").cookie(older)).andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value(name));

        // With a new nickname it would end, so this device gets a new one.
        MvcResult renamed = nickname("e" + name.substring(1)).andExpect(status().isOk()).andReturn();
        mvc.perform(get("/api/me").cookie(remembered(renamed))).andExpect(status().isOk());
        mvc.perform(get("/api/me").cookie(older)).andExpect(status().isUnauthorized());
    }

    @Test
    void aMadeUpCookieIsNoLogin() throws Exception {
        String[] parts = decoded(remembered(login));
        for (String who : new String[] {"%23nobody", "%23" + "9".repeat(30), "%23999999999", "nobody"}) {
            parts[0] = who;
            Cookie madeUp = new Cookie("remember-me",
                    Base64.getEncoder().withoutPadding().encodeToString(String.join(":", parts).getBytes()));
            mvc.perform(get("/api/me").cookie(madeUp)).andExpect(status().isUnauthorized());
        }
    }

    private static String[] decoded(Cookie cookie) {
        return new String(Base64.getDecoder().decode(cookie.getValue())).split(":");
    }

    /** What Spring's own remember-me wrote until now. */
    private Cookie cookieHoldingTheName() {
        String hash = jdbc.sql("SELECT password_hash FROM app_user WHERE username = :name")
                .param("name", name).query(String.class).single();
        UserDetails player = User.withUsername(name).password(hash).authorities("ROLE_USER").build();
        var services = new TokenBasedRememberMeServices(rememberMeKey, username -> player);
        services.setAlwaysRemember(true);
        var response = new MockHttpServletResponse();
        services.loginSuccess(new MockHttpServletRequest(), response,
                UsernamePasswordAuthenticationToken.authenticated(player, hash, player.getAuthorities()));
        return response.getCookie("remember-me");
    }

    private void emailMissing(boolean missing) throws Exception {
        mvc.perform(get("/api/me/status").session(session)).andExpect(jsonPath("$.emailMissing").value(missing));
    }

    private String emailOf(String username) {
        return jdbc.sql("SELECT email FROM app_user WHERE username = :name").param("name", username)
                .query((rs, n) -> rs.getString(1)).list().getFirst();
    }

    private ResultActions nickname(String nickname) throws Exception {
        return send(patch("/api/me/nickname").session(session), """
                {"nickname": "%s"}
                """.formatted(nickname));
    }

    private ResultActions password(String current, String password) throws Exception {
        return send(put("/api/me/password").session(session), """
                {"current": "%s", "password": "%s"}
                """.formatted(current, password));
    }

    private ResultActions confirm(String token) throws Exception {
        return send(post("/api/auth/email/confirm"), """
                {"token": "%s"}
                """.formatted(token));
    }

    private ResultActions register(String username, String address) throws Exception {
        return send(post("/api/auth/register"), """
                {"username": "%s", "password": "%s", "timezone": "UTC", "classCode": "BARD", "email": "%s"}
                """.formatted(username, OLD, address));
    }

    private ResultActions send(MockHttpServletRequestBuilder request, String json) throws Exception {
        return mvc.perform(request.with(csrf()).contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private MvcResult logIn(String who, String password) throws Exception {
        return mvc.perform(formLogin("/login").user(who).password(password)).andExpect(authenticated()).andReturn();
    }

    private static Cookie remembered(MvcResult result) {
        Cookie cookie = result.getResponse().getCookie("remember-me");
        assertThat(cookie).isNotNull();
        return cookie;
    }

    private static MockHttpSession sessionOf(MvcResult result) {
        return (MockHttpSession) result.getRequest().getSession(false);
    }
}
