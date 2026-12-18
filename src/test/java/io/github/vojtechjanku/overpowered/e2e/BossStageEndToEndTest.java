package io.github.vojtechjanku.overpowered.e2e;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

import java.util.regex.Pattern;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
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
