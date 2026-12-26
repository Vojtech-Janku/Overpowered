package io.github.vojtechjanku.overpowered.e2e;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

import java.time.LocalDate;
import java.time.ZoneId;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.AriaRole;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * The class skill under the boss: disabled until charged, then one use. The Monastery exercise
 * that charges it is put in by SQL, as a practice on a past day, so the test doesn't sit through
 * a minute of breathing.
 */
class ClassSkillEndToEndTest extends EndToEndTest {

    @Autowired
    JdbcClient jdbc;

    @Test
    void aChargedFighterLandsADevastatingBlow() {
        String username = uniqueUsername("blow");
        Page page = register(username, "Fighter");
        foundGuild(page, "Heavy Hands");
        goTo(page, "Dungeon"); // the first look at the raid starts it
        meet(username, "SEALED_KNIGHT");
        page.reload();
        Locator skill = page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Use Devastating Blow"));
        assertThat(skill).isDisabled();
        // The button wears the skill's own emblem and colours, and still says its name.
        assertThat(skill).hasAttribute("data-skill", "DEVASTATING_BLOW");
        assertThat(skill.locator(".skill-emblem svg")).hasCount(1);
        assertThat(skill).containsText("Devastating Blow");
        Locator toCharge = page.locator("#raid")
                .getByRole(AriaRole.LINK, new Locator.GetByRoleOptions().setName("Charge it in the Monastery"));
        assertThat(toCharge).hasAttribute("href", "/monastery.html");
        assertThat(page.locator("#raid .buff")).hasCount(0);
        assertThat(page.locator("#raid")).not().containsText("null");

        charge(username);
        page.reload();
        assertThat(skill).isEnabled();
        assertThat(page.locator("#raid .skill")).containsText("Charged");
        assertThat(toCharge).hasCount(0);
        skill.click();

        assertThat(toast(page)).containsText("Devastating Blow");
        assertThat(toast(page)).containsText("20 damage");
        assertThat(page.locator(".boss-stage .skill-effect[data-skill='DEVASTATING_BLOW']")).hasCount(1);
        assertThat(page.locator(".hits .row").first()).containsText("Devastating Blow");
        assertThat(skill).isDisabled();
        // That charge came from a past day: today's practice can charge it again.
        assertThat(toCharge).isVisible();
    }

    /** Today's practice gave the charge just spent: the next one comes tomorrow. */
    @Test
    void aChargeSpentTodayComesBackTomorrow() {
        String username = uniqueUsername("tomorrow");
        Page page = register(username, "Fighter");
        foundGuild(page, "Early Birds");
        goTo(page, "Dungeon");
        charge(username, LocalDate.now(ZoneId.of("Europe/Prague")));
        page.reload();

        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Use Devastating Blow")).click();

        assertThat(page.locator("#raid .skill")).containsText("Charges again tomorrow");
        assertThat(page.locator("#raid .skill").getByRole(AriaRole.LINK)).hasCount(0);
    }

    @Test
    void aBardsShoutShowsOnTheRaid() {
        String username = uniqueUsername("shout");
        Page page = register(username, "Bard");
        foundGuild(page, "Loud Voices");
        goTo(page, "Dungeon");
        charge(username);
        page.reload();

        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Use Inspiring Shout")).click();

        assertThat(page.locator("#raid .buff")).containsText("Inspired by " + displayName(username));
    }

    /** Yesterday's morale shows by the boss, until he is beaten: there is nothing left to hit. */
    @Test
    void theGuildsMoraleShowsOnTheRaid() {
        String username = uniqueUsername("morale");
        Page page = register(username, "Bard");
        foundGuild(page, "High Spirits");
        goTo(page, "Dungeon");
        assertThat(page.locator("#raid .boss-name")).isVisible();
        assertThat(page.locator("#raid .buff")).hasCount(0);

        jdbc.sql("""
                INSERT INTO activity (user_id, kind, title, day, client_request_id, created_at)
                SELECT id, 'MISSION', 'Call grandma', :yesterday, gen_random_uuid(), now()
                FROM app_user WHERE username = :username
                """)
                .param("yesterday", LocalDate.now(ZoneId.of("Europe/Prague")).minusDays(1))
                .param("username", username)
                .update();
        jdbc.sql("""
                INSERT INTO xp_event (user_id, stat, amount, source, period_start, created_at)
                SELECT id, 'CHA', 312, 'STREAK', :day, now() FROM app_user WHERE username = :username
                """)
                .param("day", LocalDate.now().minusDays(9))
                .param("username", username)
                .update();
        page.reload();
        // Level 3, times one person, times half a percent, rounded up.
        assertThat(page.locator("#raid .buff")).hasText("Morale +2%: 1 fought yesterday with 3 CHA");

        jdbc.sql("""
                UPDATE raid SET hp_remaining = 0, status = 'DEFEATED'
                WHERE guild_id = (SELECT m.guild_id FROM guild_member m JOIN app_user u ON u.id = m.user_id
                                  WHERE u.username = :username)
                """).param("username", username).update();
        page.reload();
        assertThat(page.locator("#raid .boss-name")).containsText("defeated");
        assertThat(page.locator("#raid .buff")).hasCount(0);
    }

    private void foundGuild(Page page, String name) {
        goTo(page, "Aura Farm");
        page.getByLabel("Guild name").fill(name);
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Create")).click();
        assertThat(page.locator(".guild-name")).hasText(name);
    }

    /** A practice on a past day and the charge it left, as the day's first practice does. */
    private void charge(String username) {
        charge(username, LocalDate.now().minusDays(30));
    }

    /** A practice on {@code day}, the player's own day, and the charge it left. */
    private void charge(String username, LocalDate day) {
        jdbc.sql("""
                WITH practice AS (
                    INSERT INTO activity (user_id, kind, title, day, client_request_id, created_at)
                    SELECT id, 'PRACTICE', 'Breathing, 1 min', :day, gen_random_uuid(), now()
                    FROM app_user WHERE username = :username
                    RETURNING id, user_id)
                INSERT INTO skill_charge (activity_id, user_id, created_at)
                SELECT id, user_id, now() FROM practice
                """)
                .param("day", day)
                .param("username", username)
                .update();
    }

    /** This week's boss depends on the date, so the test chooses one with art. */
    private void meet(String username, String bossCode) {
        jdbc.sql("""
                UPDATE raid SET boss_code = :bossCode
                WHERE guild_id = (SELECT m.guild_id FROM guild_member m JOIN app_user u ON u.id = m.user_id
                                  WHERE u.username = :username)
                """)
                .param("bossCode", bossCode)
                .param("username", username)
                .update();
    }

    private String displayName(String username) {
        return jdbc.sql("SELECT display_name FROM app_user WHERE username = :username")
                .param("username", username)
                .query(String.class)
                .single();
    }
}
