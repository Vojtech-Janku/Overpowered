package io.github.vojtechjanku.overpowered.e2e;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.AriaRole;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;

/** The Aura Farm: the avatar's silhouette, a flex in the feed, and kudos from a guildmate. */
class AuraFarmEndToEndTest extends EndToEndTest {

    @Autowired
    JdbcClient jdbc;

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
        String[] names = {"Hand raised", "Dancing", "Lute", "Seated, thinking", "Arms wide"};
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

    /** The clock ring floats behind the head, over the figure's own picture: it gets a larger one, at the same scale. */
    @Test
    void theClockRingGetsRoomAboveTheHeadAndTheFigureKeepsItsSize() {
        String username = uniqueUsername("halo");
        Page page = register(username, "Bard");
        goTo(page, "Aura Farm");
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Hand raised")).click();
        Locator figure = page.locator(".avatar .figure");
        assertThat(figure).hasAttribute("src", "/avatar/bard-1.svg");
        var before = figure.boundingBox();

        jdbc.sql("""
                INSERT INTO player_item (user_id, item_id, slot, equipped, bought_at)
                SELECT u.id, i.id, i.slot, true, now() FROM app_user u, item i
                WHERE u.username = :username AND i.art = 'broken-clock-ring'
                """).param("username", username).update();
        page.reload();

        assertThat(figure).hasAttribute("src", "/avatar/bard-1.svg?wear=broken-clock-ring&wide=true");
        var after = figure.boundingBox();
        // The figure's own picture is 200 by 300, the larger one 224 by 348: 12 more at the sides, 48 more above.
        double unit = before.height / 300;
        var close = org.assertj.core.data.Offset.offset(0.5);
        org.assertj.core.api.Assertions.assertThat(after.height).isCloseTo(348 * unit, close);
        org.assertj.core.api.Assertions.assertThat(after.width).isCloseTo(224 * unit, close);
        org.assertj.core.api.Assertions.assertThat(after.x).isCloseTo(before.x - 12 * unit, close);
        org.assertj.core.api.Assertions.assertThat(after.y).isCloseTo(before.y - 48 * unit, close);
        // The Bard's illusions wear it too, in the same frame.
        Locator illusion = page.locator(".avatar .illusion").first();
        assertThat(illusion).hasAttribute("style", java.util.regex.Pattern.compile("effects=false&wide=true"));
        org.assertj.core.api.Assertions.assertThat(((Number) illusion.evaluate("e => e.offsetHeight")).doubleValue())
                .isCloseTo(after.height, org.assertj.core.data.Offset.offset(1.0));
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
        assertThat(lost.filter(new Locator.FilterOptions().setHasText("the Aura you have"))).containsText("−10%");
        assertThat(earned.filter(new Locator.FilterOptions().setHasText("A reflection in the Monastery"))).containsText("+50%");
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

    /**
     * The guild is a section of its own under the player. Everyone in it stands there as their avatar;
     * the others are greyed, so the player stays the one who shines.
     */
    @Test
    void theGuildStandsUnderThePlayerAndOnlyThePlayersOwnAvatarHasItsColours() {
        Page alice = register(uniqueUsername("alice"), "Fighter");
        String bobName = uniqueUsername("bob");
        Page bob = register(bobName, "Sorcerer");
        goTo(alice, "Aura Farm");
        alice.getByLabel("Guild name").fill("Group Photo");
        alice.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Create")).click();
        String code = alice.locator(".invite code").textContent();
        goTo(bob, "Aura Farm");
        bob.getByLabel("Invite code").fill(code);
        bob.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Join")).click();
        assertThat(bob.locator(".guild-name")).hasText("Group Photo");
        // Bob's pick shows on him in the guild at once, not only on top of the page.
        bob.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Tall staff")).click();
        assertThat(bob.locator(".members li.me .figure")).hasAttribute("src", "/avatar/sorcerer-3.svg");
        jdbc.sql("""
                INSERT INTO player_item (user_id, item_id, slot, equipped, bought_at)
                SELECT u.id, i.id, i.slot, true, now() FROM app_user u, item i
                WHERE u.username = :username AND i.art = 'deep-hood'
                """).param("username", bobName).update();

        alice.reload();
        Locator members = alice.locator(".members li");
        assertThat(members).hasCount(2);
        assertThat(members.nth(1).locator(".figure")).hasAttribute("src", "/avatar/sorcerer-3.svg?wear=deep-hood");
        var grey = java.util.regex.Pattern.compile("grayscale");
        assertThat(members.nth(0)).hasClass("me");
        assertThat(members.nth(0).locator(".avatar")).not().hasCSS("filter", grey);
        assertThat(members.nth(1).locator(".avatar")).hasCSS("filter", grey);
        // Alice has no silhouette yet: a faint Fighter stands in for her.
        assertThat(members.nth(0).locator(".avatar")).hasClass(java.util.regex.Pattern.compile("unpicked"));

        // Everything about the player first, then the guild: on a computer and on a phone.
        for (int width : new int[] {1280, 375}) {
            alice.setViewportSize(width, 800);
            double guildTop = alice.locator("#guild").boundingBox().y;
            for (String own : new String[] {"#silhouette-picker", "#gear", "#stats"}) {
                var box = alice.locator(own).boundingBox();
                org.assertj.core.api.Assertions.assertThat(box.y + box.height).as(own).isLessThanOrEqualTo(guildTop);
            }
            org.assertj.core.api.Assertions.assertThat(alice.locator(".feed").boundingBox().y).isGreaterThan(guildTop);
            org.assertj.core.api.Assertions.assertThat((Integer) alice.evaluate("document.documentElement.scrollWidth"))
                    .isLessThanOrEqualTo(width);
            // Wagers and the invite code are left of the flexes; on a phone they come after them.
            var invite = alice.locator("#guild-invite").boundingBox();
            var flexes = alice.locator("section:has(> #flex-title)").boundingBox();
            if (width == 1280) {
                org.assertj.core.api.Assertions.assertThat(invite.x + invite.width).isLessThanOrEqualTo(flexes.x);
            } else {
                org.assertj.core.api.Assertions.assertThat(invite.y).isGreaterThanOrEqualTo(flexes.y + flexes.height);
            }
        }

        // A tap shows Bob large, in his colours, with what he wears. The next tap puts him away.
        members.nth(1).getByRole(AriaRole.BUTTON).click();
        Locator box = alice.getByRole(AriaRole.DIALOG, new Page.GetByRoleOptions().setName(bobName));
        assertThat(box).containsText("Sorcerer");
        assertThat(box).containsText("0 Aura");
        assertThat(box).containsText("A deep hood with only darkness where the face should be.");
        assertThat(box.locator(".avatar")).not().hasCSS("filter", grey);
        box.locator(".avatar").click();
        assertThat(box).hasCount(0);
    }
}
