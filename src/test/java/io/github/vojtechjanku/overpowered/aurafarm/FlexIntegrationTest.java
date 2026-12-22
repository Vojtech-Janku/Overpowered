package io.github.vojtechjanku.overpowered.aurafarm;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import com.jayway.jsonpath.JsonPath;

import io.github.vojtechjanku.overpowered.TestPlayers;
import io.github.vojtechjanku.overpowered.TestPlayers.Player;
import io.github.vojtechjanku.overpowered.TestcontainersConfiguration;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/**
 * The Aura Farm: flexes seen by the player and their guild only, Aura for the first three a
 * day, and one kudos per person per flex.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class FlexIntegrationTest {

    private static final int REQUESTS = 8;

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcClient jdbc;

    TestPlayers players;

    @BeforeEach
    void setUp() {
        players = new TestPlayers(mvc, jdbc);
    }

    @Test
    void theFeedHasOwnAndGuildmatesFlexesOnly() throws Exception {
        var me = players.register("FIGHTER");
        var mate = players.register("BARD");
        var stranger = players.register("SORCERER");
        players.newGuild(me, mate);
        flex(me, "Mine");
        flex(mate, "My mate's");
        flex(stranger, "A stranger's");

        mvc.perform(get("/api/flexes").session(me.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].text", contains("My mate's", "Mine")))
                .andExpect(jsonPath("$[*].mine", contains(false, true)))
                .andExpect(jsonPath("$[0].authorClass").value("BARD"));
        mvc.perform(get("/api/flexes").session(stranger.session()))
                .andExpect(jsonPath("$[*].text", contains("A stranger's")));
    }

    /** The feed is the latest seven, newest first: the guild's news, not an archive. */
    @Test
    void theFeedShowsTheLatestSevenFlexes() throws Exception {
        var me = players.register("FIGHTER");
        var mate = players.register("BARD");
        players.newGuild(me, mate);
        for (int i = 1; i <= 9; i++) {
            flex(i % 2 == 0 ? mate : me, "Flex " + i);
        }

        mvc.perform(get("/api/flexes").session(me.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].text",
                        contains("Flex 9", "Flex 8", "Flex 7", "Flex 6", "Flex 5", "Flex 4", "Flex 3")));
    }

    @Test
    void theFirstThreeFlexesOfTheDayPayAura() throws Exception {
        var player = players.register("BARD");

        for (int i = 1; i <= 3; i++) {
            postFlex(player, "Flex " + i).andExpect(status().isCreated()).andExpect(jsonPath("$.aura").value(2));
        }
        postFlex(player, "Flex 4")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.text").value("Flex 4"))
                .andExpect(jsonPath("$.aura").value(0));

        assertThat(players.totalXp(player, "AURA")).isEqualTo(3 * 2);
    }

    @Test
    void aFlexNeedsShortText() throws Exception {
        var player = players.register("BARD");

        postFlex(player, "   ").andExpect(status().isBadRequest());
        postFlex(player, "x".repeat(141)).andExpect(status().isBadRequest());
        postFlex(player, "x".repeat(140)).andExpect(status().isCreated());
    }

    @Test
    void kudosPaysTheAuthorOncePerPerson() throws Exception {
        var author = players.register("FIGHTER");
        var mate = players.register("BARD");
        var otherMate = players.register("SORCERER");
        players.newGuild(author, mate, otherMate);
        long flexId = flex(author, "Ran 5 km");

        kudos(mate, flexId)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.kudos").value(1))
                .andExpect(jsonPath("$.kudosByMe").value(true));
        kudos(mate, flexId).andExpect(status().isOk()).andExpect(jsonPath("$.kudos").value(1));
        kudos(otherMate, flexId).andExpect(status().isOk()).andExpect(jsonPath("$.kudos").value(2));

        // The flex's own 2 and a kudos from each of the two.
        assertThat(players.totalXp(author, "AURA")).isEqualTo(2 + 2);
        assertThat(players.totalXp(mate, "AURA")).isZero();
    }

    @Test
    void kudosOnAFlexThatEarnedNoAuraPaysNoAuraEither() throws Exception {
        var author = players.register("FIGHTER");
        var mate = players.register("BARD");
        players.newGuild(author, mate);
        for (int i = 1; i <= 3; i++) {
            flex(author, "Paid " + i);
        }
        long unpaid = flex(author, "Over the day's limit");

        kudos(mate, unpaid).andExpect(status().isOk()).andExpect(jsonPath("$.kudos").value(1));

        // Without this, two friends could farm Aura with hundreds of unpaid flexes.
        assertThat(players.totalXp(author, "AURA")).isEqualTo(3 * 2);
    }

    @Test
    void kudosOnYourOwnFlexIsRefused() throws Exception {
        var author = players.register("FIGHTER");
        long flexId = flex(author, "Look at me");

        kudos(author, flexId).andExpect(status().isBadRequest());

        assertThat(players.totalXp(author, "AURA")).isEqualTo(2);
    }

    @Test
    void aFlexOutsideYourFeedIsNotFound() throws Exception {
        var author = players.register("FIGHTER");
        var stranger = players.register("BARD");
        long flexId = flex(author, "Only for my guild");

        kudos(stranger, flexId).andExpect(status().isNotFound());
        kudos(stranger, 999_999_999).andExpect(status().isNotFound());
    }

    @Test
    void eightIdenticalKudosAtOnceCountOnce() throws Exception {
        var author = players.register("FIGHTER");
        var mate = players.register("BARD");
        players.newGuild(author, mate);
        long flexId = flex(author, "Raced for this");

        List<Integer> statuses = new ArrayList<>();
        try (var pool = Executors.newFixedThreadPool(REQUESTS)) {
            var start = new CountDownLatch(1);
            List<Future<Integer>> futures = new ArrayList<>();
            for (int i = 0; i < REQUESTS; i++) {
                futures.add(pool.submit(() -> {
                    start.await();
                    return kudos(mate, flexId).andReturn().getResponse().getStatus();
                }));
            }
            start.countDown();
            for (var future : futures) {
                statuses.add(future.get());
            }
        }

        assertThat(statuses).containsOnly(200);
        assertThat(jdbc.sql("SELECT COUNT(*) FROM kudos WHERE flex_id = :flexId")
                .param("flexId", flexId).query(Integer.class).single()).isEqualTo(1);
        assertThat(players.totalXp(author, "AURA")).isEqualTo(2 + 1);
    }

    @Test
    void flexesNeedALogin() throws Exception {
        mvc.perform(get("/api/flexes")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/flexes").with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"text": "Sneaky"}
                                """))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/api/flexes/1/kudos").with(csrf())).andExpect(status().isUnauthorized());
    }

    private ResultActions postFlex(Player player, String text) throws Exception {
        return mvc.perform(post("/api/flexes").session(player.session()).with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"text": "%s"}
                        """.formatted(text)));
    }

    private long flex(Player player, String text) throws Exception {
        String body = postFlex(player, text).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        Number id = JsonPath.read(body, "$.id");
        return id.longValue();
    }

    private ResultActions kudos(Player player, long flexId) throws Exception {
        return mvc.perform(post("/api/flexes/{id}/kudos", flexId).session(player.session()).with(csrf()));
    }
}
