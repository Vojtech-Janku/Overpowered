package io.github.vojtechjanku.overpowered.market;

import static org.assertj.core.api.Assertions.assertThat;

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

/**
 * V43 takes the items the Agora stopped selling (V24) from whoever still had them, and gives back the
 * gold. It runs here on a second copy of the tables, in a schema of its own, stopped at V42 and filled
 * by hand.
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class WithdrawnItemsMigrationTest {

    private static final String SCHEMA = "before_v43";
    private static final String BLINDFOLD = "A blindfold of white cloth.";
    private static final String HELMET = "A helmet with two long curved horns.";

    @Autowired
    DataSource dataSource;

    @Autowired
    JdbcClient jdbc;

    @BeforeEach
    void theTablesAsTheyWere() {
        flyway("42").migrate();
    }

    @AfterEach
    void dropThem() {
        jdbc.sql("DROP SCHEMA " + SCHEMA + " CASCADE").update();
    }

    @Test
    void whoeverBoughtAWithdrawnItemGetsBackWhatTheyPaid() {
        player("ada", 200);
        buys("ada", BLINDFOLD, 65, true); // not today's price: what counts is what was paid
        buys("ada", HELMET, 80, false);
        player("ben", 100);
        buys("ben", HELMET, 80, true);

        flyway("43").migrate();

        assertThat(items("ada")).containsExactly(HELMET);
        assertThat(gold("ada")).isEqualTo(120);
        assertThat(items("ben")).containsExactly(HELMET);
        assertThat(gold("ben")).isEqualTo(20);
    }

    @Test
    void whatABossDroppedStays() {
        player("ada", 50);
        jdbc.sql("""
                INSERT INTO s.player_item (user_id, item_id, slot, equipped, bought_at)
                SELECT u.id, i.id, i.slot, true, now() FROM s.app_user u, s.item i WHERE i.name = 'Vestments of the Saint'
                """.replace("s.", SCHEMA + ".")).update();

        flyway("43").migrate();

        assertThat(items("ada")).containsExactly("A torn black robe with gold trim and crimson stoles.");
        assertThat(gold("ada")).isEqualTo(50);
    }

    private void player(String username, int gold) {
        jdbc.sql("""
                WITH player AS (
                    INSERT INTO s.app_user (username, password_hash, display_name, timezone, class_code, created_at, first_day)
                    VALUES (:name, 'x', :name, 'Europe/Prague', 'BARD', now(), current_date) RETURNING id
                ), activity AS (
                    INSERT INTO s.activity (user_id, kind, title, day, client_request_id, created_at)
                    SELECT id, 'MISSION', 'Sing', current_date, gen_random_uuid(), now() FROM player RETURNING id
                )
                INSERT INTO s.gold_event (user_id, amount, source, activity_id, created_at)
                SELECT player.id, :gold, 'ACTIVITY', activity.id, now() FROM player, activity
                """.replace("s.", SCHEMA + "."))
                .param("name", username)
                .param("gold", gold)
                .update();
    }

    private void buys(String username, String item, int price, boolean equipped) {
        int bought = jdbc.sql("""
                WITH bought AS (
                    INSERT INTO s.player_item (user_id, item_id, slot, equipped, bought_at)
                    SELECT u.id, i.id, i.slot, :equipped, now() FROM s.app_user u, s.item i
                    WHERE u.username = :name AND i.description = :item RETURNING user_id, item_id
                )
                INSERT INTO s.gold_event (user_id, amount, source, item_id, created_at)
                SELECT user_id, -:price, 'PURCHASE', item_id, now() FROM bought
                """.replace("s.", SCHEMA + "."))
                .param("name", username)
                .param("item", item)
                .param("price", price)
                .param("equipped", equipped)
                .update();
        assertThat(bought).isEqualTo(1);
    }

    private List<String> items(String username) {
        return jdbc.sql("""
                SELECT i.description FROM s.player_item p JOIN s.item i ON i.id = p.item_id
                JOIN s.app_user u ON u.id = p.user_id WHERE u.username = :name
                """.replace("s.", SCHEMA + "."))
                .param("name", username).query(String.class).list();
    }

    private int gold(String username) {
        return jdbc.sql("""
                SELECT SUM(g.amount) FROM s.gold_event g JOIN s.app_user u ON u.id = g.user_id WHERE u.username = :name
                """.replace("s.", SCHEMA + "."))
                .param("name", username).query(Integer.class).single();
    }

    private Flyway flyway(String target) {
        return Flyway.configure().dataSource(dataSource).schemas(SCHEMA).target(target).load();
    }
}
