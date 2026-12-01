package io.github.vojtechjanku.overpowered.guild;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestBuilders.formLogin;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

import com.jayway.jsonpath.JsonPath;
import io.github.vojtechjanku.overpowered.TestcontainersConfiguration;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/** Step 4: create, join, leave and show a guild; one guild per player. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class GuildIntegrationTest {

    @Autowired
    MockMvc mvc;

    @Test
    void creatingAGuildMakesTheCreatorItsFirstMember() throws Exception {
        var alice = newPlayer();

        create(alice, "The Overachievers")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isNumber())
                .andExpect(jsonPath("$.name").value("The Overachievers"))
                .andExpect(jsonPath("$.inviteCode").isString())
                .andExpect(jsonPath("$.memberCount").value(1));

        mvc.perform(get("/api/me/guild").session(alice))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("The Overachievers"));
    }

    @Test
    void aSecondGuildIs409() throws Exception {
        var alice = newPlayer();
        create(alice, "First").andExpect(status().isCreated());

        create(alice, "Second").andExpect(status().isConflict());
    }

    @Test
    void aBlankNameIs400() throws Exception {
        create(newPlayer(), "   ").andExpect(status().isBadRequest());
    }

    @Test
    void joiningWithTheInviteCodeMakesYouAMember() throws Exception {
        var alice = newPlayer();
        var bob = newPlayer();
        String code = inviteCodeOf(create(alice, "Guild"));

        join(bob, code)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Guild"))
                .andExpect(jsonPath("$.memberCount").value(2));

        mvc.perform(get("/api/me/guild").session(bob)).andExpect(jsonPath("$.memberCount").value(2));
    }

    @Test
    void anUnknownCodeIs404() throws Exception {
        join(newPlayer(), "NOPE1234").andExpect(status().isNotFound());
    }

    @Test
    void joiningWhileInAGuildIs409() throws Exception {
        var alice = newPlayer();
        var bob = newPlayer();
        String code = inviteCodeOf(create(alice, "Alice's"));
        create(bob, "Bob's").andExpect(status().isCreated());

        join(bob, code).andExpect(status().isConflict());
        // Joining your own guild again is the same rule.
        join(alice, code).andExpect(status().isConflict());
    }

    @Test
    void leavingRemovesTheMembershipAndAllowsAnotherGuild() throws Exception {
        var alice = newPlayer();
        var bob = newPlayer();
        String code = inviteCodeOf(create(alice, "Guild"));
        join(bob, code);

        mvc.perform(post("/api/guilds/leave").session(bob).with(csrf())).andExpect(status().isNoContent());

        mvc.perform(get("/api/me/guild").session(bob)).andExpect(status().isNotFound());
        mvc.perform(get("/api/me/guild").session(alice)).andExpect(jsonPath("$.memberCount").value(1));
        create(bob, "Bob's own").andExpect(status().isCreated());
    }

    @Test
    void leavingWithoutAGuildIs404() throws Exception {
        mvc.perform(post("/api/guilds/leave").session(newPlayer()).with(csrf())).andExpect(status().isNotFound());
    }

    @Test
    void noGuildIs404() throws Exception {
        mvc.perform(get("/api/me/guild").session(newPlayer())).andExpect(status().isNotFound());
    }

    @Test
    void inviteCodesAreEightCharactersAndDiffer() throws Exception {
        String first = inviteCodeOf(create(newPlayer(), "One"));
        String second = inviteCodeOf(create(newPlayer(), "Two"));

        assertThat(first).hasSize(8);
        assertThat(second).hasSize(8).isNotEqualTo(first);
    }

    // --- Helpers ------------------------------------------------------------------------------

    private ResultActions create(MockHttpSession player, String name) throws Exception {
        return mvc.perform(post("/api/guilds").session(player).with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"name": "%s"}
                        """.formatted(name)));
    }

    private ResultActions join(MockHttpSession player, String code) throws Exception {
        return mvc.perform(post("/api/guilds/join").session(player).with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"inviteCode": "%s"}
                        """.formatted(code)));
    }

    private static String inviteCodeOf(ResultActions created) throws Exception {
        return JsonPath.read(created.andReturn().getResponse().getContentAsString(), "$.inviteCode");
    }

    /** Registers a fresh Fighter and returns a logged-in session for them. */
    private MockHttpSession newPlayer() throws Exception {
        String username = "g" + UUID.randomUUID().toString().substring(0, 12);
        mvc.perform(post("/api/auth/register").with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"username": "%s", "password": "long enough", "displayName": "Player",
                                 "timezone": "Europe/Prague", "classCode": "FIGHTER"}
                                """.formatted(username)))
                .andExpect(status().isCreated());

        var login = mvc.perform(formLogin("/login").user(username).password("long enough")).andReturn();
        return (MockHttpSession) login.getRequest().getSession(false);
    }
}
