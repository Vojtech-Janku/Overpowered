package io.github.vojtechjanku.overpowered.e2e;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.AriaRole;

import org.junit.jupiter.api.Test;

/** The Aura Farm: the avatar's silhouette, a flex in the feed, and kudos from a guildmate. */
class AuraFarmEndToEndTest extends EndToEndTest {

    @Test
    void theSilhouetteIsPickedOnTheFirstVisitAndAFlexEarnsAuraInTheFeed() {
        Page page = register(uniqueUsername("farm"), "Bard");
        goTo(page, "Aura Farm");

        // A new Bard has no silhouette yet: the picker is open, with the Bard's five poses, and the
        // avatar waits for it.
        Locator avatar = page.locator(".avatar");
        Locator pickerTitle = page.locator("#silhouette-title");
        Locator poses = page.locator("#silhouettes").getByRole(AriaRole.BUTTON);
        Locator dancing = page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Dancing"));
        assertThat(pickerTitle).hasText("Choose your silhouette");
        assertThat(poses).hasCount(5);
        String[] names = {"Hand raised", "Dancing", "Lute", "Seated, thinking", "Fiddle"};
        for (int i = 0; i < 5; i++) {
            assertThat(poses.nth(i)).hasAccessibleName(names[i]);
        }
        assertThat(avatar).hasCount(0);
        assertThat(page.locator("[data-aura]")).hasText("0");

        // The pick shows the avatar, with the Bard's aura, and folds the picker away.
        dancing.click();
        assertThat(avatar).hasAttribute("data-class", "BARD");
        assertThat(avatar.locator(".figure")).hasAttribute("src", "/avatar/bard-2.svg");
        assertThat(pickerTitle).hasText("Change silhouette");
        assertThat(dancing).isHidden();

        // It stays, folded away, and can be changed later.
        page.reload();
        assertThat(avatar.locator(".figure")).hasAttribute("src", "/avatar/bard-2.svg");
        assertThat(dancing).isHidden();
        pickerTitle.click();
        assertThat(dancing).hasAttribute("aria-pressed", "true");
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Lute")).click();
        assertThat(avatar.locator(".figure")).hasAttribute("src", "/avatar/bard-3.svg");

        page.getByLabel("What achievement do you want to share?").fill("Drew the view from my window.");
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Flex").setExact(true)).click();

        assertThat(toast(page)).hasText("Flexed. +2 Aura");
        Locator newest = page.locator(".feed > li").first();
        assertThat(newest).containsText("Drew the view from my window.");
        assertThat(newest).containsText("+2 Aura");
        assertThat(page.locator("[data-aura]")).hasText("2");
    }

    /**
     * The character speaks for itself: no line under the title and no heading over the avatar on
     * the screen. A screen reader still hears the avatar's panel called "Your character".
     */
    @Test
    void theAvatarStandsWithoutHeadings() {
        Page page = register(uniqueUsername("quiet"), "Fighter");
        goTo(page, "Aura Farm");
        // The texts are filled in by the page's script: wait for them before looking for one.
        assertThat(page.locator("h1")).hasText("Aura Farm");

        assertThat(page.getByText("Where you flex.")).hasCount(0);
        assertThat(page.getByRole(AriaRole.REGION, new Page.GetByRoleOptions().setName("Your character"))).hasCount(1);
        var heading = page.getByRole(AriaRole.HEADING, new Page.GetByRoleOptions().setName("Your character"));
        org.assertj.core.api.Assertions.assertThat(heading.boundingBox().height).isLessThanOrEqualTo(1);
    }

    /** Each class has its own five poses, side by side in one row; a Fighter sees the Fighter's. */
    @Test
    void aFighterIsOfferedFighterPoses() {
        Page page = register(uniqueUsername("poses"), "Fighter");
        goTo(page, "Aura Farm");

        Locator poses = page.locator("#silhouettes").getByRole(AriaRole.BUTTON);
        String[] names = {"Blade lowered", "Fists up", "Blade on the shoulders", "Foot on a rock", "Crouched lunge"};
        assertThat(poses).hasCount(5);
        for (int i = 0; i < 5; i++) {
            assertThat(poses.nth(i)).hasAccessibleName(names[i]);
            assertThat(poses.nth(i).locator("img")).hasAttribute("src", "/img/silhouettes/fighter-%d.svg".formatted(i + 1));
        }
        org.assertj.core.api.Assertions.assertThat(poses.nth(4).boundingBox().y).isEqualTo(poses.nth(0).boundingBox().y);
    }

    /** The stat list explains nothing by itself; the "?" in the Stats panel shows all five. */
    @Test
    void theAuraFarmExplainsTheStatsBehindAQuestionMark() {
        Page page = register(uniqueUsername("stats"), "Sorcerer");
        goTo(page, "Aura Farm");
        page.locator(".stat[data-stat='INT']").hover();
        assertThat(page.getByRole(AriaRole.TOOLTIP)).hasCount(0);

        page.locator("section:has(#stats)")
                .getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("What the stats mean")).click();

        Locator box = page.getByRole(AriaRole.DIALOG, new Page.GetByRoleOptions().setName("What the stats mean"));
        assertThat(box).containsText("Tenacity");
        assertThat(box).containsText("constitution and willpower in one");
    }

    /** The "?" by the player's Aura says what it is, everything that earns it and everything that costs it. */
    @Test
    void theAuraFarmExplainsAuraBehindAQuestionMark() {
        Page page = register(uniqueUsername("aura"), "Bard");
        page.setViewportSize(375, 800);
        goTo(page, "Aura Farm");
        page.locator("#caption")
                .getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("What Aura is")).click();

        Locator box = page.getByRole(AriaRole.DIALOG, new Page.GetByRoleOptions().setName("What Aura is"));
        assertThat(box).containsText("You can't claim it, only earn it");
        Locator earned = box.locator("ul").first().getByRole(AriaRole.LISTITEM);
        assertThat(earned).hasCount(10);
        assertThat(earned.filter(new Locator.FilterOptions().setHasText("the guild's boss"))).containsText("+20");
        assertThat(earned.filter(new Locator.FilterOptions().setHasText("A wager won"))).containsText("+2 / 4 / 6");
        assertThat(earned.filter(new Locator.FilterOptions().setHasText("first 3 flexes"))).containsText("+2");
        Locator lost = box.locator("ul").last().getByRole(AriaRole.LISTITEM);
        assertThat(lost).hasCount(2);
        assertThat(lost.filter(new Locator.FilterOptions().setHasText("A failed questline"))).containsText("−10");
        // Every rule the server knows has its words here.
        assertThat(box).not().containsText("undefined");

        var bounds = box.boundingBox();
        org.assertj.core.api.Assertions.assertThat(bounds.x).isGreaterThanOrEqualTo(0);
        org.assertj.core.api.Assertions.assertThat(bounds.x + bounds.width).isLessThanOrEqualTo(375);
        page.keyboard().press("Escape");
        assertThat(box).isHidden();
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

        alice.getByLabel("What achievement do you want to share?").fill("Ran 5 km in the rain.");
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
