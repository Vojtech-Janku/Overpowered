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

import io.github.vojtechjanku.overpowered.TestcontainersConfiguration;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import jakarta.servlet.http.Cookie;

import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/**
 * Register -> log in -> call the API, against a real Postgres with the Flyway schema.
 * Each test uses its own username because the tests share one database.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class AuthFlowIntegrationTest {

    @Autowired
    MockMvc mvc;

    @Test
    void registeredUserCanLogInAndSeeTheirProfile() throws Exception {
        register("Ada", "correct horse", "Ada L.", "Europe/Prague", "BARD").andExpect(status().isCreated());

        // Usernames are case-insensitive: registered as "Ada", stored and matched as "ada".
        var login = mvc.perform(formLogin("/login").user("ADA").password("correct horse"))
                .andExpect(redirectedUrl("/"))
                .andExpect(authenticated().withUsername("ada"))
                .andReturn();
        var session = (MockHttpSession) login.getRequest().getSession(false);

        mvc.perform(get("/api/me").session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value("ada"))
                .andExpect(jsonPath("$.displayName").value("Ada L."))
                .andExpect(jsonPath("$.timezone").value("Europe/Prague"));
    }

    @Test
    void aLoginIsRememberedForThirtyDaysWithoutTheSession() throws Exception {
        register("hedy", "correct horse", "Hedy", "UTC").andExpect(status().isCreated());

        Cookie rememberMe = mvc.perform(formLogin("/login").user("hedy").password("correct horse"))
                .andExpect(authenticated())
                .andReturn().getResponse().getCookie("remember-me");
        assertThat(rememberMe).isNotNull();
        assertThat(rememberMe.getMaxAge()).isEqualTo(30 * 24 * 60 * 60);

        // A new request with the cookie alone, as after a server restart: still logged in.
        mvc.perform(get("/api/me").cookie(rememberMe))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value("hedy"));
    }

    @Test
    void logoutForgetsTheRememberedLogin() throws Exception {
        register("joan", "correct horse", "Joan", "UTC").andExpect(status().isCreated());
        var login = mvc.perform(formLogin("/login").user("joan").password("correct horse")).andReturn();
        var session = (MockHttpSession) login.getRequest().getSession(false);

        Cookie cleared = mvc.perform(post("/logout").session(session).with(csrf()))
                .andExpect(redirectedUrl("/login.html?logout"))
                .andReturn().getResponse().getCookie("remember-me");

        assertThat(cleared).isNotNull();
        assertThat(cleared.getMaxAge()).isZero();
    }

    @Test
    void wrongPasswordIsRejected() throws Exception {
        register("grace", "correct horse", "Grace", "UTC", "SORCERER").andExpect(status().isCreated());

        mvc.perform(formLogin("/login").user("grace").password("wrong horse"))
                .andExpect(redirectedUrl("/login.html?error"))
                .andExpect(unauthenticated());
    }

    @Test
    void takenUsernameIsAConflict() throws Exception {
        register("alan", "password-1", "Alan", "UTC").andExpect(status().isCreated());

        register("Alan", "password-2", "Other Alan", "UTC")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("Username 'alan' is taken"));
    }

    @Test
    void invalidInputIsABadRequest() throws Exception {
        register("x", "short", "", "UTC").andExpect(status().isBadRequest());
        register("linus", "long enough", "Linus", "+02:00")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Unknown timezone '+02:00'"));
    }

    @Test
    void unknownClassIsABadRequest() throws Exception {
        register("ursula", "long enough", "Ursula", "UTC", "NOPE")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Unknown class 'NOPE'"));
    }

    @Test
    void classListIsPublic() throws Exception {
        // The register page loads the classes before anyone is logged in.
        mvc.perform(get("/api/classes"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(3))
                .andExpect(jsonPath("$[?(@.code == 'BARD')].name").value("Bard"))
                .andExpect(jsonPath("$[?(@.code == 'BARD')].mainStat").value("CHA"))
                .andExpect(jsonPath("$[?(@.code == 'BARD')].tagline").value(
                        "Master of the perception and emotions. Only through knowing others can one come to "
                                + "understand and shape their own nature."))
                .andExpect(jsonPath("$[?(@.code == 'FIGHTER')].mainStat").value("STR"))
                .andExpect(jsonPath("$[?(@.code == 'SORCERER')].mainStat").value("INT"))
                .andExpect(jsonPath("$[?(@.code == 'SORCERER')].tagline").isNotEmpty());
    }

    @Test
    void registerWithoutCsrfTokenIsForbidden() throws Exception {
        mvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json("mallory", "password-1", "Mallory", "UTC")))
                .andExpect(status().isForbidden());
    }

    @Test
    void apiWithoutLoginIs401AndPagesRedirectToLogin() throws Exception {
        mvc.perform(get("/api/me")).andExpect(status().isUnauthorized());
        // A browser asks for HTML; Spring Security picks the redirect over the 401 by the Accept header.
        mvc.perform(get("/").accept(MediaType.TEXT_HTML))
                .andExpect(redirectedUrl("/login.html"));
    }

    @Test
    void loginPageAndHealthArePublic() throws Exception {
        mvc.perform(get("/login.html")).andExpect(status().isOk());
        mvc.perform(get("/actuator/health")).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));
    }

    private ResultActions register(String username, String password, String displayName, String timezone, String classCode)
            throws Exception {
        return mvc.perform(post("/api/auth/register")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(username, password, displayName, timezone, classCode)));
    }

    private ResultActions register(String username, String password, String displayName, String timezone)
            throws Exception {
        return register(username, password, displayName, timezone, "SORCERER");
    }

    private static String json(String username, String password, String displayName, String timezone, String classCode) {
        return """
                {"username": "%s", "password": "%s", "displayName": "%s", "timezone": "%s", "classCode": "%s",
                 "email": "%s@example.com"}
                """.formatted(username, password, displayName, timezone, classCode, username);
    }

    private static String json(String username, String password, String displayName, String timezone) {
        return json(username, password, displayName, timezone, "SORCERER");
    }
}
