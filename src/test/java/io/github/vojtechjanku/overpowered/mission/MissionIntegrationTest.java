package io.github.vojtechjanku.overpowered.mission;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import com.jayway.jsonpath.JsonPath;

import io.github.vojtechjanku.overpowered.TestPlayers;
import io.github.vojtechjanku.overpowered.TestPlayers.Player;
import io.github.vojtechjanku.overpowered.TestcontainersConfiguration;
import io.github.vojtechjanku.overpowered.mission.MissionService.Mission;
import io.github.vojtechjanku.overpowered.progression.Stat;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/**
 * Today's mission: one for everyone on the same date, paid once, with Aura on top of the XP.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class MissionIntegrationTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcClient jdbc;

    @Autowired
    MissionService missions;

    TestPlayers players;

    @BeforeEach
    void setUp() {
        players = new TestPlayers(mvc, jdbc);
    }

    @Test
    void everyoneOnTheSameDateGetsTheSameMission() throws Exception {
        String bard = today(players.register("BARD"));
        String fighter = today(players.register("FIGHTER"));

        assertThat(bard).isEqualTo(fighter);
        assertThat(JsonPath.<String>read(bard, "$.text")).isNotBlank();
        assertThat(JsonPath.<String>read(bard, "$.kind")).isIn("KNOW", "SKILL", "EXPERIENCE", "FEAT", "CONNECTION");
        assertThat(JsonPath.<String>read(bard, "$.stat")).isIn("INT", "DEX", "TEN", "STR", "CHA");
        assertThat(JsonPath.<Boolean>read(bard, "$.done")).isFalse();
    }

    @Test
    void anotherDateIsAnotherMission() throws Exception {
        // 25 hours apart: whatever the time now, the two players are on different dates.
        String ahead = today(players.register("BARD", "Pacific/Kiritimati"));
        String behind = today(players.register("BARD", "Pacific/Pago_Pago"));

        assertThat(JsonPath.<String>read(ahead, "$.day")).isNotEqualTo(JsonPath.<String>read(behind, "$.day"));
        assertThat(JsonPath.<String>read(ahead, "$.text")).isNotEqualTo(JsonPath.<String>read(behind, "$.text"));
    }

    @Test
    void theFiveKindsTakeTurnsOneForEachStat() {
        LocalDate first = LocalDate.of(2026, 11, 30);

        List<Mission> fiveDays = first.datesUntil(first.plusDays(5)).map(missions::missionOn).toList();

        assertThat(fiveDays).extracting(Mission::kind)
                .containsExactly("KNOW", "SKILL", "EXPERIENCE", "FEAT", "CONNECTION");
        assertThat(fiveDays).extracting(Mission::statCode)
                .containsExactly(Stat.INT, Stat.DEX, Stat.TEN, Stat.STR, Stat.CHA);
    }

    /** The lists are of different lengths, and still no kind comes two days in a row, at any point. */
    @Test
    void aDayIsNeverOfTheSameKindAsTheDayBefore() {
        LocalDate first = LocalDate.of(2026, 11, 30);

        List<String> year = first.datesUntil(first.plusYears(1)).map(day -> missions.missionOn(day).kind()).toList();

        for (int day = 5; day < year.size(); day++) {
            assertThat(year.subList(day - 4, day + 1)).as("the five days up to day %d", day).doesNotHaveDuplicates();
        }
    }

    @Test
    void everyMissionOfAKindComesOnceBeforeAnyOfThemComesAgain() {
        LocalDate first = LocalDate.of(2026, 11, 30);
        Map<String, List<String>> byKind = first.datesUntil(first.plusYears(1)).map(missions::missionOn)
                .collect(Collectors.groupingBy(Mission::kind, Collectors.mapping(Mission::text, Collectors.toList())));

        assertThat(byKind).hasSize(5);
        byKind.forEach((kind, texts) -> {
            int count = jdbc.sql("SELECT COUNT(*) FROM mission WHERE kind = :kind").param("kind", kind)
                    .query(Integer.class).single();
            assertThat(texts.subList(0, count)).as(kind).doesNotHaveDuplicates();
            assertThat(texts.get(count)).as(kind).isEqualTo(texts.getFirst());
        });
    }

    @Test
    void thePoolIsTheOwnersList() {
        Map<String, Integer> counts = jdbc.sql("SELECT kind, COUNT(*) FROM mission GROUP BY kind")
                .query((row, n) -> Map.entry(row.getString(1), row.getInt(2))).list().stream()
                .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));

        assertThat(counts).isEqualTo(
                Map.of("KNOW", 16, "SKILL", 15, "EXPERIENCE", 15, "FEAT", 15, "CONNECTION", 22));
        assertThat(jdbc.sql("SELECT text FROM mission").query(String.class).list())
                .contains("Learn to make a coin vanish from your hand.", "Touch some grass.")
                .doesNotContain("Walk ten thousand steps today.");
    }

    @Test
    void completingTheMissionPaysXpAuraAndGold() throws Exception {
        var player = players.register("SORCERER");
        String stat = JsonPath.read(today(player), "$.stat");

        complete(player)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mission.done").value(true))
                .andExpect(jsonPath("$.reward.xp.length()").value(1))
                .andExpect(jsonPath("$.reward.xp[0].stat").value(stat))
                .andExpect(jsonPath("$.reward.xp[0].amount").value(15))
                .andExpect(jsonPath("$.reward.aura").value(3))
                .andExpect(jsonPath("$.reward.gold").value(5));

        assertThat(players.totalXp(player, stat)).isEqualTo(15);
        assertThat(players.totalXp(player, "AURA")).isEqualTo(3);
        assertThat(players.gold(player)).isEqualTo(5);
        mvc.perform(get("/api/missions/today").session(player.session()))
                .andExpect(jsonPath("$.done").value(true));
    }

    @Test
    void completingTwiceGivesTheSameAnswerAndPaysOnce() throws Exception {
        var player = players.register("BARD");

        String first = complete(player).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        String second = complete(player).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();

        assertThat(second).isEqualTo(first);
        assertThat(players.totalXp(player, "AURA")).isEqualTo(3);
        assertThat(players.gold(player)).isEqualTo(5);
        assertThat(jdbc.sql("SELECT COUNT(*) FROM activity WHERE user_id = :userId AND kind = 'MISSION'")
                .param("userId", player.id())
                .query(Integer.class)
                .single()).isEqualTo(1);
    }

    @Test
    void missionsNeedALogin() throws Exception {
        mvc.perform(get("/api/missions/today")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/missions/today/complete").with(csrf())).andExpect(status().isUnauthorized());
    }

    private String today(Player player) throws Exception {
        return mvc.perform(get("/api/missions/today").session(player.session()))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
    }

    private ResultActions complete(Player player) throws Exception {
        return mvc.perform(post("/api/missions/today/complete").session(player.session()).with(csrf()));
    }
}
