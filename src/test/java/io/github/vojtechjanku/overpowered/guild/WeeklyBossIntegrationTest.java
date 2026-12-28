package io.github.vojtechjanku.overpowered.guild;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.util.HashSet;
import java.util.Set;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;

import io.github.vojtechjanku.overpowered.MutableClock;
import io.github.vojtechjanku.overpowered.TestPlayers;
import io.github.vojtechjanku.overpowered.TestcontainersConfiguration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Which boss comes in which week. */
@SpringBootTest(properties = "overpowered.scheduling.enabled=false")
@AutoConfigureMockMvc
@Import({TestcontainersConfiguration.class, MutableClock.Config.class})
class WeeklyBossIntegrationTest {

    private static final LocalDate DEC_28 = LocalDate.parse("2026-12-28");

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcClient jdbc;

    @Autowired
    MutableClock clock;

    TestPlayers players;

    @BeforeEach
    void setUp() {
        clock.set(noon(DEC_28));
        players = new TestPlayers(mvc, jdbc);
    }

    /** The two that are shelved never come, and leaving them out doesn't move the boss of the week it happens in. */
    @Test
    void theShelvedBossesNeverComeAndEveryOtherOneDoes() throws Exception {
        var player = players.register("FIGHTER");
        long guild = players.newGuild(player);

        assertThat(bossOf(guild, player, DEC_28)).isEqualTo("LENDER_OF_DAYS");
        assertThat(bossOf(guild, player, DEC_28.plusWeeks(1))).isEqualTo("PALE_WEAVE");

        Set<String> met = new HashSet<>();
        Set<String> waiting = new HashSet<>(jdbc.sql("SELECT code FROM boss").query(String.class).list());
        waiting.removeAll(Set.of("OBSCOURGE", "PALE_MOTHER"));
        for (int week = 0; week < waiting.size(); week++) {
            met.add(bossOf(guild, player, DEC_28.plusWeeks(week)));
        }
        assertThat(met).isEqualTo(waiting);
    }

    private String bossOf(long guild, TestPlayers.Player player, LocalDate monday) throws Exception {
        clock.set(noon(monday));
        mvc.perform(get("/api/guilds/{id}/raid", guild).session(player.session())).andExpect(status().isOk());
        return jdbc.sql("SELECT boss_code FROM raid WHERE guild_id = :guild AND week_start = :monday")
                .param("guild", guild)
                .param("monday", monday)
                .query(String.class)
                .single();
    }

    private static Instant noon(LocalDate day) {
        return day.atTime(LocalTime.NOON).toInstant(ZoneOffset.UTC);
    }
}
