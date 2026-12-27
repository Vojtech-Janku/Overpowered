package io.github.vojtechjanku.overpowered.e2e;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

import java.sql.Types;
import java.util.regex.Pattern;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.assertions.LocatorAssertions;
import com.microsoft.playwright.options.AriaRole;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;

/** The boss of the week in the raid panel: resting, and taking the hit of a finished habit. */
class BossStageEndToEndTest extends EndToEndTest {

    @Autowired
    JdbcClient jdbc;

    @Test
    void theBossRestsTakesTheHitAndStandsAgain() {
        String username = uniqueUsername("raider");
        Page page = register(username, "Fighter");
        goTo(page, "Aura Farm");
        page.getByLabel("Guild name").fill("Stage Crew");
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Create")).click();
        assertThat(page.locator(".guild-name")).hasText("Stage Crew");
        goTo(page, "Dungeon"); // the first look at the raid starts it
        assertThat(page.locator(".boss-name")).not().isEmpty();
        Locator stage = page.locator("#raid .boss-stage");

        // This week's boss depends on the date, so the test chooses it. One without art: no stage.
        meet(username, "SHAMBLER");
        page.reload();
        assertThat(page.locator(".boss-name")).containsText("Shambler");
        assertThat(stage).hasCount(0);
        // The first bosses stand for no vice yet: the line is left out, not shown as "null".
        assertThat(page.locator(".boss-vice")).hasCount(0);
        assertThat(page.locator("#raid")).not().containsText("null");

        // The applause, the Flagellant saint and the Tweaker have their pictures too, and they load.
        for (String[] boss : new String[][] {
                {"APPLAUSE", "applause"}, {"FLAGELLANT_SAINT", "flagellant-saint"}, {"TWEAKER", "tweaker"}}) {
            meet(username, boss[0]);
            page.reload();
            assertThat(stage.locator("img[data-pose='idle']"))
                    .hasAttribute("src", "/img/bosses/" + boss[1] + "/idle.webp");
            page.waitForFunction("() => [...document.querySelectorAll('.boss-stage img')]"
                    + ".every((img) => img.complete && img.naturalWidth > 0)");
        }

        // The lender of days has a picture of his own for the defeat, not the hit one drained of colour.
        meet(username, "LENDER_OF_DAYS");
        page.reload();
        assertThat(stage.locator("img[data-pose='defeated']"))
                .hasAttribute("src", "/img/bosses/lender-of-days/defeated.webp");
        assertThat(stage.locator("img.stand-in")).hasCount(0);
        page.waitForFunction("() => [...document.querySelectorAll('.boss-stage img')]"
                + ".every((img) => img.complete && img.naturalWidth > 0)");

        meet(username, "SEALED_KNIGHT");
        page.reload();
        assertThat(stage).hasAttribute("data-pose", "idle");
        assertThat(stage.locator("img[data-pose='idle']")).hasAttribute("src", "/img/bosses/sealed-knight/idle.webp");
        page.waitForFunction("() => [...document.querySelectorAll('.boss-stage img')]"
                + ".every((img) => img.complete && img.naturalWidth > 0)");

        openHabits(page).first().click();
        assertThat(stage).hasAttribute("data-pose", "hit");
        assertThat(stage.locator(".boss-damage")).hasText(Pattern.compile("−\\d+"));
        assertThat(stage).hasAttribute("data-pose", "idle");
    }

    /** A habit with a streak lands harder: the number on the boss and the toast both say by how much. */
    @Test
    void aStreakShowsInTheHit() {
        String username = uniqueUsername("streaky");
        Page page = register(username, "Sorcerer");
        goTo(page, "Aura Farm");
        page.getByLabel("Guild name").fill("Day After Day");
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Create")).click();
        assertThat(page.locator(".guild-name")).hasText("Day After Day");
        goTo(page, "Dungeon");
        assertThat(page.locator("#raid .boss-name")).not().isEmpty();
        meet(username, "SEALED_KNIGHT");
        jdbc.sql("""
                INSERT INTO habit_instance (habit_id, user_id, period_start, status, completed_at)
                SELECT h.id, h.user_id, current_date - d, 'DONE', now()
                FROM habit h JOIN app_user u ON u.id = h.user_id, generate_series(2, 4) AS d
                WHERE u.username = :username
                """).param("username", username).update();
        page.reload();

        openHabits(page).first().click();

        Locator number = page.locator("#raid .boss-damage");
        assertThat(number).containsText("+3 streak");
        assertThat(number).hasAttribute("data-kind", "magical");
        assertThat(page.locator(".toast")).containsText("13 damage (3 from the streak)");
    }

    /** The Saint falls and leaves his robe: the card says so on any page until it is put on or closed. */
    @Test
    void aBeatenSaintLeavesHisRobeAndTheCardPutsItOn() {
        String username = uniqueUsername("looter");
        Page page = register(username, "Fighter");
        goTo(page, "Aura Farm");
        page.getByLabel("Guild name").fill("Finders");
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Create")).click();
        assertThat(page.locator(".guild-name")).hasText("Finders");
        goTo(page, "Dungeon");
        assertThat(page.locator("#raid .boss-name")).not().isEmpty();
        meet(username, "FLAGELLANT_SAINT");
        jdbc.sql("UPDATE raid SET hp_remaining = 1 WHERE guild_id = (SELECT m.guild_id FROM guild_member m "
                        + "JOIN app_user u ON u.id = m.user_id WHERE u.username = :username)")
                .param("username", username)
                .update();
        page.reload();
        Locator card = page.locator(".loot");
        assertThat(card).isHidden();

        openHabits(page).first().click();
        // First the boss falls; the card comes when the toast of the killing blow is gone.
        assertThat(page.locator(".toast")).containsText("killing blow");
        assertThat(card).isHidden();
        assertThat(card).isVisible(new LocatorAssertions.IsVisibleOptions().setTimeout(10_000));
        assertThat(card).containsText("Dropped by Flagellant saint");
        assertThat(page.locator("#raid .boss-tagline")).hasText(Pattern.compile(
                "^You restrained the saint so he can no longer harm himself\\. .* the wounds he caused\\.$"));
        assertThat(card).containsText("Vestments of the Saint");
        page.waitForFunction("() => { const img = document.querySelector('.loot img'); return img.complete && img.naturalWidth > 0 }");

        // Not answered yet: the next page still tells it.
        goTo(page, "Aura Farm");
        assertThat(card).isVisible();
        assertThat(page.locator("#gear")).not().containsText("Vestments of the Saint");
        card.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Put it on")).click();
        assertThat(card).isHidden();
        assertThat(page.locator("#gear")).containsText("Vestments of the Saint");
        page.reload();
        assertThat(page.locator("#gear")).containsText("Vestments of the Saint");
        assertThat(card).isHidden();
    }

    /** A beaten boss stays on display for the rest of the week, and says so. */
    @Test
    void aBeatenBossStaysOnDisplayDefeated() {
        String username = uniqueUsername("victor");
        Page page = register(username, "Fighter");
        goTo(page, "Aura Farm");
        page.getByLabel("Guild name").fill("Last Hit");
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Create")).click();
        assertThat(page.locator(".guild-name")).hasText("Last Hit");
        goTo(page, "Dungeon"); // the first look at the raid starts it
        assertThat(page.locator("#raid .boss-name")).not().isEmpty();
        meet(username, "SEALED_KNIGHT");
        jdbc.sql("UPDATE raid SET hp_remaining = 1 WHERE guild_id = (SELECT m.guild_id FROM guild_member m "
                        + "JOIN app_user u ON u.id = m.user_id WHERE u.username = :username)")
                .param("username", username)
                .update();
        page.reload();
        Locator name = page.locator("#raid .boss-name");
        Locator tagline = page.locator("#raid .boss-tagline");
        Locator stage = page.locator("#raid .boss-stage");
        assertThat(name).hasText("The sealed knight");

        // The killing blow: the boss takes the hit, then lies defeated.
        openHabits(page).first().click();
        assertThat(stage).hasAttribute("data-pose", "hit");
        assertThat(stage).hasAttribute("data-pose", "defeated");
        assertThat(stage.locator("img[data-pose='defeated']")).hasCSS("opacity", "1");
        assertThat(name).hasText("The sealed knight, defeated");
        // The phone's bar shows the boss fall, then goes: there is no fight to keep in view.
        assertThat(page.locator("#boss-bar .boss-stage")).hasAttribute("data-pose", "defeated");
        assertThat(page.locator("#boss-bar")).isHidden();

        // Its own text for the defeat takes the place of the usual one, which stays until there is one.
        defeatedText("SEALED_KNIGHT", null);
        page.reload();
        assertThat(tagline).containsText("A knight who had his armour welded shut");
        try {
            defeatedText("SEALED_KNIGHT", "The armour lies open.");
            page.reload();
            assertThat(name).hasText("The sealed knight, defeated");
            assertThat(tagline).hasText("The armour lies open.");
            assertThat(stage).hasAttribute("data-pose", "defeated");
            assertThat(page.locator("#boss-bar")).isHidden();
            page.waitForFunction("() => [...document.querySelectorAll('.boss-stage img')]"
                    + ".every((img) => img.complete && img.naturalWidth > 0)");
        } finally {
            defeatedText("SEALED_KNIGHT", null);
        }
    }

    private void defeatedText(String bossCode, String text) {
        jdbc.sql("UPDATE boss SET defeated_text = :text WHERE code = :code")
                .param("text", text, Types.VARCHAR)
                .param("code", bossCode)
                .update();
    }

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
}
