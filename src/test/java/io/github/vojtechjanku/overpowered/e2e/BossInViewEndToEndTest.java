package io.github.vojtechjanku.overpowered.e2e;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.regex.Pattern;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.AriaRole;
import com.microsoft.playwright.options.BoundingBox;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * On a phone the Dungeon is one long list, with the raid panel far down. A small bar with the
 * boss stays at the bottom of the screen, so finishing a habit visibly hits it. The end-to-end
 * tests run at phone width (420 pixels).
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
        assertThat(bottomGap(page, bar)).isBetween(0.0, 16.0);

        // Scrolled to the end of the page, the bar is still at the bottom of the screen, and the
        // last panel ends above it.
        page.evaluate("() => window.scrollTo(0, document.documentElement.scrollHeight)");
        assertThat(bottomGap(page, bar)).isBetween(0.0, 16.0);
        assertThat(page.locator("#all-habits").boundingBox().y + page.locator("#all-habits").boundingBox().height)
                .isLessThanOrEqualTo(bar.boundingBox().y);
        page.evaluate("() => window.scrollTo(0, 0)");

        // The bar's boss takes the hit as the raid panel's does: the hit picture for a moment,
        // then the resting one again.
        Locator idle = bar.locator(".boss-stage img[data-pose='idle']");
        Locator hit = bar.locator(".boss-stage img[data-pose='hit']");
        assertThat(hit).hasAttribute("src", "/img/bosses/sealed-knight/hit.webp");
        assertThat(hit).hasCSS("opacity", "0");
        String hpBefore = bar.locator(".bar-hp-text").textContent();
        openHabits(page).first().click();
        assertThat(bar.locator(".boss-stage")).hasAttribute("data-pose", "hit");
        assertThat(hit).isVisible();
        assertThat(hit).hasCSS("opacity", "1");
        assertThat(idle).hasCSS("opacity", "0");
        assertThat(bar.locator(".boss-damage")).hasText(Pattern.compile("−\\d+"));
        assertThat(bar.locator(".bar-hp-text")).not().hasText(hpBefore);
        // The reward's toast shows above the bar, not over it.
        assertThat(toast(page)).isVisible();
        assertThat(toast(page).boundingBox().y + toast(page).boundingBox().height).isLessThanOrEqualTo(bar.boundingBox().y);

        assertThat(bar.locator(".boss-stage")).hasAttribute("data-pose", "idle");
        assertThat(idle).hasCSS("opacity", "1");
        assertThat(hit).hasCSS("opacity", "0");
    }

    /** From the bar's bottom edge to the bottom of the window, in CSS pixels. */
    private static double bottomGap(Page page, Locator bar) {
        BoundingBox box = bar.boundingBox();
        return page.viewportSize().height - (box.y + box.height);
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
