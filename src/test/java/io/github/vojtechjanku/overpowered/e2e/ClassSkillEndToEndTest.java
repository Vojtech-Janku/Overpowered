package io.github.vojtechjanku.overpowered.e2e;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

import java.time.LocalDate;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.AriaRole;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * The class skill under the boss: disabled until charged, then one use. The Aura that charges it
 * is put in by SQL, as a perfect day in the past, so the test doesn't play for days.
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
        assertThat(page.locator("#raid .buff")).hasCount(0);
        assertThat(page.locator("#raid")).not().containsText("null");

        charge(username);
        page.reload();
        assertThat(skill).isEnabled();
        skill.click();

        assertThat(toast(page)).containsText("Devastating Blow");
        assertThat(toast(page)).containsText("20 damage");
        assertThat(page.locator(".boss-stage .skill-effect[data-skill='DEVASTATING_BLOW']")).hasCount(1);
        assertThat(page.locator(".hits .row").first()).containsText("Devastating Blow");
        assertThat(skill).isDisabled();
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

    private void foundGuild(Page page, String name) {
        goTo(page, "Aura Farm");
        page.getByLabel("Guild name").fill(name);
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Create")).click();
        assertThat(page.locator(".guild-name")).hasText(name);
    }

    /** 20 Aura on a past day: a full charge. */
    private void charge(String username) {
        jdbc.sql("""
                INSERT INTO xp_event (user_id, stat, amount, source, period_start, created_at)
                SELECT id, 'AURA', 20, 'PERFECT_DAY', :day, now() FROM app_user WHERE username = :username
                """)
                .param("day", LocalDate.now().minusDays(30))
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
