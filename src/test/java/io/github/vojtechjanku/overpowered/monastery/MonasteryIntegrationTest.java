package io.github.vojtechjanku.overpowered.monastery;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;

import io.github.vojtechjanku.overpowered.TestPlayers;
import io.github.vojtechjanku.overpowered.TestPlayers.Player;
import io.github.vojtechjanku.overpowered.TestcontainersConfiguration;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/**
 * The Monastery: a fall can be atoned for with a reflection within a week of getting up, once, or
 * skipped for nothing, and the first practice of the day pays a little Aura.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class MonasteryIntegrationTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcClient jdbc;

    @Autowired
    Clock clock;

    TestPlayers players;

    LocalDate today;

    @BeforeEach
    void setUp() {
        players = new TestPlayers(mvc, jdbc);
        // The test players live in Prague.
        today = LocalDate.now(clock.withZone(ZoneId.of("Europe/Prague")));
    }

    // --- Falls and reflections ----------------------------------------------------------------

    @Test
    void withoutAFallThereIsNothingToAtoneFor() throws Exception {
        var player = players.register("BARD");

        mvc.perform(get("/api/monastery").session(player.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fallenDay").doesNotExist())
                .andExpect(jsonPath("$.auraLost").doesNotExist())
                .andExpect(jsonPath("$.auraBack").doesNotExist())
                .andExpect(jsonPath("$.practiceDoneToday").value(false))
                .andExpect(jsonPath("$.practiceAura").value(1))
                .andExpect(jsonPath("$.practiceXp").doesNotExist())
                .andExpect(jsonPath("$.reflections.length()").value(0));
    }

    @Test
    void theFallenDayIsTheLatestFallOfTheLastSevenDays() throws Exception {
        var player = players.register("BARD");
        fall(player, today.minusDays(7));

        fallenDay(player).andExpect(jsonPath("$.fallenDay").value(today.minusDays(7).toString()));

        fall(player, today.minusDays(2));
        fallenDay(player).andExpect(jsonPath("$.fallenDay").value(today.minusDays(2).toString()));
    }

    @Test
    void aFallIsGoneAWeekAfterThePlayerGotUp() throws Exception {
        var player = players.register("BARD");
        fall(player, today.minusDays(8));
        habitDone(player, today.minusDays(7));

        fallenDay(player).andExpect(jsonPath("$.fallenDay").doesNotExist());
        reflect(player, today.minusDays(8)).andExpect(status().isConflict());
    }

    /** Missed days in a row are one fall, so its week starts with the last of them. */
    @Test
    void aLongFallCanBeReflectedOnAfterTheReturn() throws Exception {
        var player = players.register("BARD");
        fall(player, today.minusDays(20));
        fallenDay(player).andExpect(jsonPath("$.fallenDay").value(today.minusDays(20).toString()));

        habitDone(player, today.minusDays(6));
        fallenDay(player).andExpect(jsonPath("$.fallenDay").value(today.minusDays(20).toString()));
        reflect(player, today.minusDays(20)).andExpect(status().isCreated());
        fallenDay(player).andExpect(jsonPath("$.fallenDay").doesNotExist());
    }

    @Test
    void aReflectionWinsAuraBackOncePerFall() throws Exception {
        var player = players.register("BARD");
        LocalDate fallDay = today.minusDays(3);
        fall(player, fallDay);

        reflect(player, fallDay)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.reflection.fallDay").value(fallDay.toString()))
                .andExpect(jsonPath("$.reflection.lesson").value("Do it in the morning."))
                .andExpect(jsonPath("$.reward.aura").value(3))
                .andExpect(jsonPath("$.reward.xp.length()").value(0));
        reflect(player, fallDay).andExpect(status().isConflict());

        assertThat(players.totalXp(player, "AURA")).isEqualTo(-5 + 3);
        mvc.perform(get("/api/monastery").session(player.session()))
                .andExpect(jsonPath("$.fallenDay").doesNotExist())
                .andExpect(jsonPath("$.reflections.length()").value(1))
                .andExpect(jsonPath("$.reflections[0].reminder").value("Why I started."));
        mvc.perform(get("/api/me/status").session(player.session()))
                .andExpect(jsonPath("$.cracks").doesNotExist())
                .andExpect(jsonPath("$.gilded").doesNotExist())
                .andExpect(jsonPath("$.fallenDay").doesNotExist());
    }

    /** Half of what that fall took, rounded up, whatever the player has now. */
    @ParameterizedTest
    @CsvSource({"-30, 15", "-11, 6", "-1, 1", "0, 0"})
    void aReflectionReturnsHalfOfWhatTheFallTook(int cost, int back) throws Exception {
        var player = players.register("BARD");
        LocalDate fallDay = today.minusDays(1);
        fall(player, fallDay, cost);

        fallenDay(player)
                .andExpect(jsonPath("$.auraLost").value(-cost))
                .andExpect(jsonPath("$.auraBack").value(back));
        reflect(player, fallDay).andExpect(status().isCreated()).andExpect(jsonPath("$.reward.aura").value(back));

        assertThat(players.totalXp(player, "AURA")).isEqualTo(cost + back);
        fallenDay(player).andExpect(jsonPath("$.fallenDay").doesNotExist());
    }

    @Test
    void aDayThatWasNotAFallCannotBeAtonedFor() throws Exception {
        var player = players.register("BARD");

        reflect(player, today.minusDays(1)).andExpect(status().isConflict());

        assertThat(players.totalXp(player, "AURA")).isZero();
    }

    @Test
    void aReflectionNeedsBothAnswersWithinTheirLength() throws Exception {
        var player = players.register("BARD");
        fall(player, today.minusDays(1));

        mvc.perform(post("/api/monastery/reflections").session(player.session()).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"fallDay": "%s", "lesson": " ", "reminder": "Why"}
                                """.formatted(today.minusDays(1))))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/api/monastery/reflections").session(player.session()).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"fallDay": "%s", "lesson": "%s", "reminder": "Why"}
                                """.formatted(today.minusDays(1), "x".repeat(1001))))
                .andExpect(status().isBadRequest());
        // The lesson holds what happened as well, so it gets twice the reminder's room.
        mvc.perform(post("/api/monastery/reflections").session(player.session()).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"fallDay": "%s", "lesson": "%s", "reminder": "Why"}
                                """.formatted(today.minusDays(1), "x".repeat(1000))))
                .andExpect(status().isCreated());
    }

    // --- Skipping a reflection -----------------------------------------------------------------

    @Test
    void aSkippedFallWinsNothingBackAndIsNoLongerAskedAbout() throws Exception {
        var player = players.register("BARD");
        LocalDate fallDay = today.minusDays(2);
        fall(player, fallDay);

        skip(player, fallDay).andExpect(status().isNoContent());

        assertThat(players.totalXp(player, "AURA")).isEqualTo(-5);
        mvc.perform(get("/api/monastery").session(player.session()))
                .andExpect(jsonPath("$.fallenDay").doesNotExist())
                .andExpect(jsonPath("$.reflections.length()").value(0));
        // The Monastery stops asking, on the status too.
        mvc.perform(get("/api/me/status").session(player.session()))
                .andExpect(jsonPath("$.cracks").doesNotExist())
                .andExpect(jsonPath("$.gilded").doesNotExist())
                .andExpect(jsonPath("$.fallenDay").doesNotExist());
        // Skipped is final: no reflection afterwards, and no second skip.
        reflect(player, fallDay).andExpect(status().isConflict());
        skip(player, fallDay).andExpect(status().isConflict());
        assertThat(players.totalXp(player, "AURA")).isEqualTo(-5);
    }

    @Test
    void skippingTheLatestFallLeavesAnOlderOpenOneToReflectOn() throws Exception {
        var player = players.register("BARD");
        fall(player, today.minusDays(5));
        habitDone(player, today.minusDays(3));
        fall(player, today.minusDays(1));

        skip(player, today.minusDays(1)).andExpect(status().isNoContent());

        fallenDay(player).andExpect(jsonPath("$.fallenDay").value(today.minusDays(5).toString()));
        reflect(player, today.minusDays(5)).andExpect(status().isCreated());
    }

    @Test
    void onlyAnOpenFallCanBeSkipped() throws Exception {
        var player = players.register("BARD");
        fall(player, today.minusDays(8));
        habitDone(player, today.minusDays(7));
        fall(player, today.minusDays(3));
        reflect(player, today.minusDays(3)).andExpect(status().isCreated());

        // Not a fall, too old, and already reflected on.
        skip(player, today.minusDays(1)).andExpect(status().isConflict());
        skip(player, today.minusDays(8)).andExpect(status().isConflict());
        skip(player, today.minusDays(3)).andExpect(status().isConflict());

        assertThat(jdbc.sql("SELECT count(*) FROM skipped_fall WHERE user_id = :userId")
                .param("userId", player.id())
                .query(Long.class)
                .single()).isZero();
    }

    // --- Practice -----------------------------------------------------------------------------

    @Test
    void staringIntoAWallIsAPracticeAndMeditationIsNoLongerOne() throws Exception {
        var player = players.register("FIGHTER");

        practice(player, "MEDITATION", 10).andExpect(status().isBadRequest());
        practice(player, "WALL", 10).andExpect(status().isOk()).andExpect(jsonPath("$.paid").value(true));

        String title = jdbc.sql("SELECT title FROM activity WHERE user_id = :userId AND kind = 'PRACTICE'")
                .param("userId", player.id())
                .query(String.class)
                .single();
        assertThat(title).isEqualTo("Stare into a wall, 10 min");
    }

    @Test
    void theFirstPracticeOfTheDayPaysOneAuraAndTheRestNothing() throws Exception {
        var player = players.register("BARD");
        long auraBefore = players.totalXp(player, "AURA");

        practice(player, "BREATHING", 5)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paid").value(true))
                .andExpect(jsonPath("$.reward.aura").value(1))
                .andExpect(jsonPath("$.reward.xp.length()").value(0))
                .andExpect(jsonPath("$.reward.damage").value(0))
                .andExpect(jsonPath("$.reward.gold").value(0));
        practice(player, "WALL", 10)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paid").value(false))
                .andExpect(jsonPath("$.reward.aura").value(0))
                .andExpect(jsonPath("$.reward.xp.length()").value(0));

        assertThat(players.totalXp(player, "TEN")).isZero();
        assertThat(players.totalXp(player, "AURA")).isEqualTo(auraBefore + 1);
        assertThat(players.gold(player)).isZero();
        mvc.perform(get("/api/monastery").session(player.session()))
                .andExpect(jsonPath("$.practiceDoneToday").value(true));
    }

    @Test
    void aPracticeDoesNotHitTheBoss() throws Exception {
        var player = players.register("FIGHTER");
        players.newGuild(player);

        practice(player, "BREATHING", 1).andExpect(status().isOk()).andExpect(jsonPath("$.paid").value(true));

        long hits = jdbc.sql("SELECT COUNT(*) FROM raid_hit WHERE user_id = :userId")
                .param("userId", player.id())
                .query(Long.class)
                .single();
        assertThat(hits).isZero();
    }

    @Test
    void aPracticeNeedsAKindAndUpToAnHour() throws Exception {
        var player = players.register("BARD");

        practice(player, "BREATHING", 0).andExpect(status().isBadRequest());
        practice(player, "BREATHING", 61).andExpect(status().isBadRequest());
        practice(player, "JOGGING", 10).andExpect(status().isBadRequest());

        assertThat(players.totalXp(player, "TEN")).isZero();
    }

    @Test
    void theMonasteryNeedsALogin() throws Exception {
        mvc.perform(get("/api/monastery")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/monastery/skips").with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"fallDay": "%s"}
                                """.formatted(today.minusDays(1))))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/api/monastery/practice").with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"kind": "BREATHING", "minutes": 5}
                                """))
                .andExpect(status().isUnauthorized());
    }

    /** A missed day, as the daily reset writes it. */
    private void fall(Player player, LocalDate day) {
        fall(player, day, -5);
    }

    private void fall(Player player, LocalDate day, int cost) {
        jdbc.sql("""
                INSERT INTO xp_event (user_id, stat, amount, source, period_start, created_at)
                VALUES (:userId, 'AURA', :cost, 'MISSED_DAY', :day, now())
                """)
                .param("cost", cost)
                .param("userId", player.id())
                .param("day", day)
                .update();
    }

    private void habitDone(Player player, LocalDate day) {
        jdbc.sql("""
                INSERT INTO habit_instance (habit_id, user_id, period_start, status, completed_at)
                SELECT id, user_id, :day, 'DONE', now() FROM habit WHERE user_id = :userId ORDER BY id LIMIT 1
                """)
                .param("userId", player.id())
                .param("day", day)
                .update();
    }

    private ResultActions fallenDay(Player player) throws Exception {
        return mvc.perform(get("/api/monastery").session(player.session())).andExpect(status().isOk());
    }

    private ResultActions reflect(Player player, LocalDate fallDay) throws Exception {
        return mvc.perform(post("/api/monastery/reflections").session(player.session()).with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"fallDay": "%s", "lesson": "Do it in the morning.", "reminder": "Why I started."}
                        """.formatted(fallDay)));
    }

    private ResultActions skip(Player player, LocalDate fallDay) throws Exception {
        return mvc.perform(post("/api/monastery/skips").session(player.session()).with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"fallDay": "%s"}
                        """.formatted(fallDay)));
    }

    private ResultActions practice(Player player, String kind, int minutes) throws Exception {
        return mvc.perform(post("/api/monastery/practice").session(player.session()).with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"kind": "%s", "minutes": %d}
                        """.formatted(kind, minutes)));
    }
}
