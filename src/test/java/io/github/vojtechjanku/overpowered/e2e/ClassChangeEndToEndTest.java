package io.github.vojtechjanku.overpowered.e2e;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

import com.microsoft.playwright.Dialog;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.AriaRole;

import org.junit.jupiter.api.Test;

/** Changing class on the Aura Farm: asked once, then the new class's silhouettes to pick from. */
class ClassChangeEndToEndTest extends EndToEndTest {

    @Test
    void aFighterBecomesABardAndPicksABardSilhouette() {
        Page page = register(uniqueUsername("change"), "Fighter");
        goTo(page, "Aura Farm");
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Blade lowered")).click();
        Locator avatar = page.locator(".avatar");
        // Both ways to change the character are together, under the avatar.
        assertThat(page.locator("section:has(#avatar) > #silhouette-picker + #class-change")).hasCount(1);
        assertThat(avatar).hasAttribute("data-class", "FIGHTER");

        // The other classes are behind "Change class"; the player's own class is not offered.
        page.getByText("Change class").click();
        Locator options = page.locator("#class-options").getByRole(AriaRole.BUTTON);
        assertThat(options).hasCount(2);
        assertThat(options.filter(new Locator.FilterOptions().setHasText("Fighter"))).hasCount(0);

        // Saying no changes nothing.
        page.onceDialog(Dialog::dismiss);
        options.filter(new Locator.FilterOptions().setHasText("Bard")).click();
        assertThat(avatar).hasAttribute("data-class", "FIGHTER");

        // Saying yes makes a Bard, without a silhouette: the picker opens with the Bard's poses.
        page.onceDialog(Dialog::accept);
        options.filter(new Locator.FilterOptions().setHasText("Bard")).click();
        assertThat(avatar).hasCount(0);
        assertThat(page.locator("#silhouette-title")).hasText("Choose your silhouette");
        assertThat(page.locator("#caption")).containsText("Bard");
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Dancing")).click();
        assertThat(avatar).hasAttribute("data-class", "BARD");
        assertThat(avatar.locator(".figure")).hasAttribute("src", "/avatar/bard-2.svg");
    }
}
