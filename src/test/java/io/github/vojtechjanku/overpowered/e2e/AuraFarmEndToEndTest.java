package io.github.vojtechjanku.overpowered.e2e;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.AriaRole;

import org.junit.jupiter.api.Test;

/** The Aura Farm: the avatar's silhouette, a flex in the feed, and kudos from a guildmate. */
class AuraFarmEndToEndTest extends EndToEndTest {

    @Test
    void aPickedSilhouetteStaysAndAFlexEarnsAuraInTheFeed() {
        Page page = register(uniqueUsername("farm"), "Bard");
        goTo(page, "Aura Farm");

        // A new Bard: the first silhouette, the Bard's aura, nothing earned yet.
        Locator avatar = page.locator(".avatar");
        assertThat(avatar).hasAttribute("data-class", "BARD");
        assertThat(avatar.locator(".figure")).hasAttribute("src", "/img/silhouettes/1.svg");
        assertThat(page.locator("[data-aura]")).hasText("0");

        Locator fourth = page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Silhouette 4"));
        fourth.click();
        assertThat(avatar.locator(".figure")).hasAttribute("src", "/img/silhouettes/4.svg");
        page.reload();
        assertThat(fourth).hasAttribute("aria-pressed", "true");
        assertThat(avatar.locator(".figure")).hasAttribute("src", "/img/silhouettes/4.svg");

        page.getByLabel("What did you just do?").fill("Drew the view from my window.");
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Flex").setExact(true)).click();

        assertThat(toast(page)).hasText("Flexed. +2 Aura");
        Locator newest = page.locator(".feed > li").first();
        assertThat(newest).containsText("Drew the view from my window.");
        assertThat(newest).containsText("+2 Aura");
        assertThat(page.locator("[data-aura]")).hasText("2");
    }

    @Test
    void aGuildmatesKudosIsOneMoreAura() {
        Page alice = register(uniqueUsername("alice"), "Fighter");
        Page bob = register(uniqueUsername("bob"), "Sorcerer");
        goTo(alice, "Aura Farm");
        alice.getByLabel("Guild name").fill("Kudos Club");
        alice.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Create")).click();
        String code = alice.locator(".invite code").textContent();
        goTo(bob, "Aura Farm");
        bob.getByLabel("Invite code").fill(code);
        bob.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Join")).click();
        assertThat(bob.locator(".guild-name")).hasText("Kudos Club");

        alice.getByLabel("What did you just do?").fill("Ran 5 km in the rain.");
        alice.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Flex").setExact(true)).click();
        assertThat(alice.locator("[data-aura]")).hasText("2");

        // Bob sees it in his feed, with Alice's class, and gives kudos once.
        bob.reload();
        Locator flex = bob.locator(".feed > li").filter(new Locator.FilterOptions().setHasText("Ran 5 km in the rain."));
        assertThat(flex).containsText("Fighter");
        Locator kudos = flex.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Give kudos to"));
        kudos.click();
        assertThat(kudos).hasText("Kudos given · 1");
        assertThat(kudos).isDisabled();

        alice.reload();
        assertThat(alice.locator("[data-aura]")).hasText("3");
        assertThat(alice.locator(".feed > li").first()).containsText("Kudos 1");
    }
}
