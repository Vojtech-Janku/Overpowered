package io.github.vojtechjanku.overpowered.market;

import java.util.List;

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
 * V37 brings the Saint's robe, and gives it to those who beat him earlier in the week it runs in. It
 * runs here on a second copy of the tables, in a schema of its own, stopped at V36 and filled by hand.
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class BossLootMigrationTest {

    private static final String SCHEMA = "before_v37";

    @Autowired
    DataSource dataSource;

    @Autowired
    JdbcClient jdbc;

    @BeforeEach
    void theTablesAsTheyWere() {
        flyway("36").migrate();
    }

    @AfterEach
    void dropThem() {
        jdbc.sql("DROP SCHEMA " + SCHEMA + " CASCADE").update();
    }

    @Test
    void whoeverBeatTheSaintInTheWeekOfTheRobeGetsIt() {
        raid("winner", "FLAGELLANT_SAINT", "DEFEATED", "2026-12-21");
        raid("fighting", "FLAGELLANT_SAINT", "ACTIVE", "2026-12-21");
        raid("other", "SEALED_KNIGHT", "DEFEATED", "2026-12-21");
        raid("before", "FLAGELLANT_SAINT", "DEFEATED", "2026-12-14");

        flyway("37").migrate();

        List<String> owners = jdbc.sql("SELECT u.username FROM " + SCHEMA + ".player_item p JOIN " + SCHEMA
                        + ".app_user u ON u.id = p.user_id WHERE p.unseen AND NOT p.equipped")
                .query(String.class).list();
        assertThat(owners).containsExactly("winner");
    }

    /** A guild of one, who hit the boss of the week that starts on that Monday. */
    private void raid(String username, String boss, String status, String monday) {
        jdbc.sql("""
                WITH player AS (
                    INSERT INTO s.app_user (username, password_hash, display_name, timezone, class_code, created_at)
                    VALUES (:name, 'x', :name, 'Europe/Prague', 'BARD', now()) RETURNING id
                ), guild AS (
                    INSERT INTO s.guild (name, invite_code, created_at)
                    SELECT :name, :name, now() FROM player RETURNING id
                ), raid AS (
                    INSERT INTO s.raid (guild_id, week_start, boss_code, max_hp, hp_remaining, status)
                    SELECT id, CAST(:monday AS date), :boss, 100,
                           CASE WHEN :status = 'DEFEATED' THEN 0 ELSE 50 END, :status FROM guild RETURNING id
                ), activity AS (
                    INSERT INTO s.activity (user_id, kind, title, day, client_request_id, created_at)
                    SELECT id, 'MISSION', 'Sing', current_date, gen_random_uuid(), now() FROM player RETURNING id
                ), member AS (
                    INSERT INTO s.guild_member (user_id, guild_id, joined_at) SELECT player.id, guild.id, now() FROM player, guild
                )
                INSERT INTO s.raid_hit (raid_id, activity_id, user_id, damage, killing_blow, created_at)
                SELECT raid.id, activity.id, player.id, 50, :status = 'DEFEATED', now() FROM raid, activity, player
                """.replace("s.", SCHEMA + "."))
                .param("name", username)
                .param("boss", boss)
                .param("status", status)
                .param("monday", monday)
                .update();
    }

    private Flyway flyway(String target) {
        return Flyway.configure().dataSource(dataSource).schemas(SCHEMA).target(target).load();
    }
}
