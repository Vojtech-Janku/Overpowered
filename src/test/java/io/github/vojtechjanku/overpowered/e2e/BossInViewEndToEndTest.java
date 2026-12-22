package io.github.vojtechjanku.overpowered.e2e;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

import java.util.regex.Pattern;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.AriaRole;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * On a phone the Dungeon is one long list, with the raid panel far down. A small bar with the
 * boss stays at the top of the screen, so finishing a habit visibly hits it. The end-to-end tests
 * run at phone width (420 pixels).
 */
class BossInViewEndToEndTest extends EndToEndTest {

    @Autowired
    JdbcClient jdbc;

    @Test
    void onAPhoneTheBossStaysInViewAndTakesTheHit() {
        String username = uniqueUsername("inview");
        Page page = register(username, "Fighter");
        goTo(page, "Aura Farm");
        page.getByLabel("Guild name").fill("Always Watching");
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Create")).click();
        assertThat(page.locator(".guild-name")).hasText("Always Watching");
        goTo(page, "Dungeon"); // the first look at the raid starts it
        assertThat(page.locator("#raid .boss-name")).not().isEmpty();
        // This week's boss depends on the date: the test chooses one with pictures.
        jdbc.sql("""
                UPDATE raid SET boss_code = 'SEALED_KNIGHT'
                WHERE guild_id = (SELECT m.guild_id FROM guild_member m JOIN app_user u ON u.id = m.user_id
                                  WHERE u.username = :username)
                """)
                .param("username", username)
                .update();
        page.reload();

        Locator bar = page.locator("#boss-bar");
        assertThat(bar).isVisible();
        assertThat(bar.locator(".bar-name")).hasText("The sealed knight");
        assertThat(bar.locator(".boss-stage img[data-pose='idle']")).hasAttribute("src", "/img/bosses/sealed-knight/idle.webp");
        assertThat(bar).isInViewport();

        // Scrolled to the bottom of the page, the bar is still on the screen.
        page.evaluate("() => window.scrollTo(0, document.documentElement.scrollHeight)");
        assertThat(bar).isInViewport();
        page.evaluate("() => window.scrollTo(0, 0)");

        String hpBefore = bar.locator(".bar-hp-text").textContent();
        openHabits(page).first().click();
        assertThat(bar.locator(".boss-stage")).hasAttribute("data-pose", "hit");
        assertThat(bar.locator(".boss-damage")).hasText(Pattern.compile("−\\d+"));
        assertThat(bar.locator(".bar-hp-text")).not().hasText(hpBefore);
    }

    @Test
    void onAWideScreenTheBarStaysAway() {
        String username = uniqueUsername("wide");
        Page page = register(username, "Bard");
        goTo(page, "Aura Farm");
        page.getByLabel("Guild name").fill("Wide Screens");
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Create")).click();
        assertThat(page.locator(".guild-name")).hasText("Wide Screens");
        page.setViewportSize(1280, 800);
        goTo(page, "Dungeon");
        assertThat(page.locator("#raid .boss-name")).not().isEmpty();

        assertThat(page.locator("#boss-bar")).isHidden();
    }

    @Test
    void withoutAGuildThereIsNoBar() {
        Page page = register(uniqueUsername("alone"), "Sorcerer");

        assertThat(page.locator("#raid")).containsText("guild");
        assertThat(page.locator("#boss-bar")).isHidden();
    }
}
