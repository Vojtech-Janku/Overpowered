package io.github.vojtechjanku.overpowered;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestBuilders.formLogin;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

import com.jayway.jsonpath.JsonPath;

import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/**
 * Players for the integration tests, made through the real API: registered, logged in, in a
 * guild, with quests. Every test makes its own, because the test classes of one Spring context
 * share one database.
 */
public class TestPlayers {

    /** A player's database id and a logged-in session. */
    public record Player(long id, MockHttpSession session) { }

    private final MockMvc mvc;
    private final JdbcClient jdbc;

    public TestPlayers(MockMvc mvc, JdbcClient jdbc) {
        this.mvc = mvc;
        this.jdbc = jdbc;
    }

    public Player register(String classCode) throws Exception {
        return register(classCode, "Europe/Prague");
    }

    public Player register(String classCode, String timezone) throws Exception {
        String username = "t" + UUID.randomUUID().toString().substring(0, 12);
        mvc.perform(post("/api/auth/register").with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"username": "%1$s", "password": "long enough", "email": "%1$s@example.com", "displayName": "%2$s",
                                 "timezone": "%3$s", "classCode": "%4$s"}
                                """.formatted(username, username, timezone, classCode)))
                .andExpect(status().isCreated());
        var login = mvc.perform(formLogin("/login").user(username).password("long enough")).andReturn();
        long id = jdbc.sql("SELECT id FROM app_user WHERE username = :username")
                .param("username", username)
                .query(Long.class)
                .single();
        return new Player(id, (MockHttpSession) login.getRequest().getSession(false));
    }

    /** The first player creates the guild through the API, the others join with its code. */
    public long newGuild(Player creator, Player... others) throws Exception {
        var created = mvc.perform(post("/api/guilds").session(creator.session()).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name": "Testers"}
                                """))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        String code = JsonPath.read(created, "$.inviteCode");
        for (Player other : others) {
            mvc.perform(post("/api/guilds/join").session(other.session()).with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {"inviteCode": "%s"}
                                    """.formatted(code)))
                    .andExpect(status().isOk());
        }
        Number id = JsonPath.read(created, "$.id");
        return id.longValue();
    }

    /** Creates a quest and returns its id. {@code stats} is a JSON array, such as {@code ["STR"]}. */
    public long newQuest(Player player, String title, String difficulty, String stats) throws Exception {
        var created = mvc.perform(post("/api/me/quests").session(player.session()).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"title": "%s", "difficulty": "%s", "stats": %s}
                                """.formatted(title, difficulty, stats)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        Number id = JsonPath.read(created, "$.id");
        return id.longValue();
    }

    public ResultActions completeQuest(Player player, long questId) throws Exception {
        return mvc.perform(post("/api/me/quests/{id}/complete", questId).session(player.session()).with(csrf()));
    }

    /** Creates a quest and completes it at once. */
    public ResultActions doQuest(Player player, String difficulty, String stats) throws Exception {
        return completeQuest(player, newQuest(player, "Quest " + UUID.randomUUID(), difficulty, stats));
    }

    /** Moves the registration back, as if the player had registered that many days ago. */
    public void registeredDaysAgo(Player player, int days) {
        jdbc.sql("UPDATE app_user SET first_day = first_day - :days WHERE id = :id")
                .param("days", days)
                .param("id", player.id())
                .update();
    }

    /** Aura earned long ago, so the player has something to lose. */
    public void hasAura(Player player, int amount) {
        jdbc.sql("""
                INSERT INTO xp_event (user_id, stat, amount, source, period_start, created_at)
                VALUES (:userId, 'AURA', :amount, 'STREAK', DATE '2026-01-01', now())
                """)
                .param("userId", player.id())
                .param("amount", amount)
                .update();
    }

    public long totalXp(Player player, String stat) {
        return jdbc.sql("SELECT COALESCE(SUM(amount), 0) FROM xp_event WHERE user_id = :userId AND stat = :stat")
                .param("userId", player.id())
                .param("stat", stat)
                .query(Long.class)
                .single();
    }

    public long gold(Player player) {
        return jdbc.sql("SELECT COALESCE(SUM(amount), 0) FROM gold_event WHERE user_id = :userId")
                .param("userId", player.id())
                .query(Long.class)
                .single();
    }
}
