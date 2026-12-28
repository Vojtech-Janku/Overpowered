package io.github.vojtechjanku.overpowered.guild;

import java.time.Clock;
import java.time.LocalDate;

import javax.sql.DataSource;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;

import io.github.vojtechjanku.overpowered.TestcontainersConfiguration;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * V45 gives every boss less HP per member, and shrinks the fight of the week it runs in to match. It
 * runs here on a second copy of the tables, in a schema of its own, stopped at V44 and filled by hand.
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class BossHpMigrationTest {

    private static final String SCHEMA = "before_v45";

    private final LocalDate thisWeek = RaidService.weekStart(Clock.systemUTC());

    @Autowired
    DataSource dataSource;

    @Autowired
    JdbcClient jdbc;

    @BeforeEach
    void theTablesAsTheyWere() {
        flyway("44").migrate();
    }

    @AfterEach
    void dropThem() {
        jdbc.sql("DROP SCHEMA " + SCHEMA + " CASCADE").update();
    }

    @Test
    void everyBossTakesBetween200And500PerMemberAndTheTougherOnesStillTakeMore() {
        flyway("45").migrate();

        assertThat(jdbc.sql("SELECT code FROM " + SCHEMA + ".boss ORDER BY hp_per_member, code").query(String.class).list())
                .containsExactly("SHAMBLER", "PALE_WEAVE", "ABANDONED_BODY", "APPLAUSE", "FLAGELLANT_SAINT", "PROCESSION",
                        "LENDER_OF_DAYS", "REFLECTIONS", "CORRECTOR", "SEALED_KNIGHT", "OBSCOURGE", "SLEEPING_DRAGON",
                        "PALE_MOTHER", "TWEAKER");
        assertThat(hpPerMember("SHAMBLER")).isEqualTo(200);
        assertThat(hpPerMember("LENDER_OF_DAYS")).isEqualTo(260);
        assertThat(hpPerMember("TWEAKER")).isEqualTo(500);
    }

    @Test
    void thisWeeksFightShrinksAndKeepsTheDamageDealt() {
        // Seven members at 700 each, and 400 damage dealt so far.
        long raid = raid("seven", thisWeek, 4900, 4500, "ACTIVE");

        flyway("45").migrate();

        assertThat(hp(raid)).isEqualTo("1420/1820 ACTIVE");
    }

    @Test
    void aBossThatWouldBeDeadAlreadyWaitsForOneMoreHit() {
        long raid = raid("strong", thisWeek, 700, 300, "ACTIVE");

        flyway("45").migrate();

        assertThat(hp(raid)).isEqualTo("1/260 ACTIVE");
    }

    @Test
    void fightsThatAreOverStayAsTheyWere() {
        long beaten = raid("beaten", thisWeek, 1400, 0, "DEFEATED");
        long escaped = raid("escaped", thisWeek.minusWeeks(1), 1400, 200, "ESCAPED");
        // Over as well: the job that lets it escape has not run yet.
        long late = raid("late", thisWeek.minusWeeks(1), 1400, 200, "ACTIVE");

        flyway("45").migrate();

        assertThat(hp(beaten)).isEqualTo("0/1400 DEFEATED");
        assertThat(hp(escaped)).isEqualTo("200/1400 ESCAPED");
        assertThat(hp(late)).isEqualTo("200/1400 ACTIVE");
    }

    /** The lender of days before a guild of its own. */
    private long raid(String guild, LocalDate monday, int maxHp, int hpRemaining, String status) {
        return jdbc.sql("""
                WITH guild AS (
                    INSERT INTO s.guild (name, invite_code, created_at) VALUES (:guild, :guild, now()) RETURNING id
                )
                INSERT INTO s.raid (guild_id, week_start, boss_code, max_hp, hp_remaining, status)
                SELECT id, :monday, 'LENDER_OF_DAYS', :maxHp, :hpRemaining, :status FROM guild RETURNING id
                """.replace("s.", SCHEMA + "."))
                .param("guild", guild)
                .param("monday", monday)
                .param("maxHp", maxHp)
                .param("hpRemaining", hpRemaining)
                .param("status", status)
                .query(Long.class).single();
    }

    private String hp(long raid) {
        return jdbc.sql("SELECT hp_remaining || '/' || max_hp || ' ' || status FROM " + SCHEMA + ".raid WHERE id = :raid")
                .param("raid", raid)
                .query(String.class).single();
    }

    private int hpPerMember(String boss) {
        return jdbc.sql("SELECT hp_per_member FROM " + SCHEMA + ".boss WHERE code = :boss")
                .param("boss", boss)
                .query(Integer.class).single();
    }

    private Flyway flyway(String target) {
        return Flyway.configure().dataSource(dataSource).schemas(SCHEMA).target(target).load();
    }
}
