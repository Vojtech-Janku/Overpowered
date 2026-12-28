package io.github.vojtechjanku.overpowered.guild;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestBuilders.formLogin;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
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
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/** Create, join, leave and show a guild; one guild per player. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class GuildIntegrationTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcClient jdbc;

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

    // --- The member list ----------------------------------------------------------------------

    /**
     * Bob registers first and his name sorts first, yet he joins second: only the order of joining
     * puts Zoe at the top.
     */
    @Test
    void theMemberListShowsNamesAndClassesInTheOrderTheyJoined() throws Exception {
        var bob = newPlayer("Bob", "SORCERER");
        var zoe = newPlayer("Zoe", "BARD");
        var created = create(zoe, "Choir");
        join(bob, inviteCodeOf(created));
        // Bob has the most Aura (a flex pays 2) and still comes second: it is not a ranking.
        mvc.perform(post("/api/flexes").session(bob).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"text": "Look at me"}
                                """))
                .andExpect(status().isCreated());

        members(zoe, guildIdOf(created))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].displayName").value("Zoe"))
                .andExpect(jsonPath("$[0].classCode").value("BARD"))
                .andExpect(jsonPath("$[1].displayName").value("Bob"))
                .andExpect(jsonPath("$[1].classCode").value("SORCERER"))
                .andExpect(jsonPath("$[0].aura").value(0))
                .andExpect(jsonPath("$[1].aura").value(2))
                .andExpect(jsonPath("$[0].rank").doesNotExist());
    }

    /** What the guild's page needs to draw everyone: the pose, what they wear, and which one is the caller. */
    @Test
    void theMemberListShowsWhatEveryoneLooksLike() throws Exception {
        var bob = newPlayer("Bob", "SORCERER");
        var zoe = newPlayer("Zoe", "BARD");
        var created = create(zoe, "Mirror");
        join(bob, inviteCodeOf(created));
        mvc.perform(patch("/api/me/silhouette").session(bob).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"silhouette": 3}
                                """))
                .andExpect(status().isOk());
        jdbc.sql("""
                INSERT INTO player_item (user_id, item_id, slot, equipped, bought_at)
                SELECT m.user_id, i.id, i.slot, i.art <> 'silver-circlet', now()
                FROM guild_member m JOIN app_user u ON u.id = m.user_id, item i
                WHERE m.guild_id = :guild AND u.display_name = 'Bob'
                  AND i.art IN ('deep-hood', 'ice-scythe', 'silver-circlet')
                """).param("guild", guildIdOf(created)).update();

        members(zoe, guildIdOf(created))
                .andExpect(jsonPath("$[0].me").value(true))
                .andExpect(jsonPath("$[0].silhouette").value(nullValue()))
                .andExpect(jsonPath("$[0].equipped").isEmpty())
                .andExpect(jsonPath("$[1].me").value(false))
                .andExpect(jsonPath("$[1].silhouette").value(3))
                // Only what Bob wears, in slot order; the circlet he only owns is his business.
                .andExpect(jsonPath("$[1].equipped[*].art", contains("ice-scythe", "deep-hood")))
                .andExpect(jsonPath("$[1].equipped[0].slot").value("WEAPON"));
    }

    @Test
    void aMemberWhoLeftIsNoLongerListed() throws Exception {
        var alice = newPlayer();
        var bob = newPlayer();
        var created = create(alice, "Guild");
        join(bob, inviteCodeOf(created));
        mvc.perform(post("/api/guilds/leave").session(bob).with(csrf())).andExpect(status().isNoContent());

        members(alice, guildIdOf(created)).andExpect(jsonPath("$.length()").value(1));
    }

    @Test
    void theMemberListIsForMembersOnly() throws Exception {
        var created = create(newPlayer(), "Closed");

        members(newPlayer(), guildIdOf(created)).andExpect(status().isNotFound());
    }

    /** The members' Aura is there to see, not to rank by. */
    @Test
    void theLeaderboardIsGone() throws Exception {
        var alice = newPlayer();
        var created = create(alice, "Guild");

        mvc.perform(get("/api/guilds/{id}/leaderboard", guildIdOf(created)).session(alice))
                .andExpect(status().isNotFound());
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

    private ResultActions members(MockHttpSession player, long guildId) throws Exception {
        return mvc.perform(get("/api/guilds/{id}/members", guildId).session(player));
    }

    private static long guildIdOf(ResultActions created) throws Exception {
        return ((Number) JsonPath.read(created.andReturn().getResponse().getContentAsString(), "$.id")).longValue();
    }

    private static String inviteCodeOf(ResultActions created) throws Exception {
        return JsonPath.read(created.andReturn().getResponse().getContentAsString(), "$.inviteCode");
    }

    /** Registers a fresh Fighter and returns a logged-in session for them. */
    private MockHttpSession newPlayer() throws Exception {
        return newPlayer("Player", "FIGHTER");
    }

    private MockHttpSession newPlayer(String displayName, String classCode) throws Exception {
        String username = "g" + UUID.randomUUID().toString().substring(0, 12);
        mvc.perform(post("/api/auth/register").with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"username": "%1$s", "password": "long enough", "email": "%1$s@example.com", "displayName": "%2$s",
                                 "timezone": "Europe/Prague", "classCode": "%3$s"}
                                """.formatted(username, displayName, classCode)))
                .andExpect(status().isCreated());

        var login = mvc.perform(formLogin("/login").user(username).password("long enough")).andReturn();
        return (MockHttpSession) login.getRequest().getSession(false);
    }
}
