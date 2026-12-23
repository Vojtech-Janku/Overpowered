package io.github.vojtechjanku.overpowered.e2e;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

import java.util.regex.Pattern;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.AriaRole;
import com.microsoft.playwright.options.BoundingBox;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * A wager: a quest dragged onto the coin in the Dungeon, a stake paid, and the quest waits in the
 * Aura Farm, in a folded panel by the guild, for whichever guildmate finishes it first. A dot by
 * the place's name and one on the panel say there is something new; nothing opens by itself.
 */
class WagerEndToEndTest extends EndToEndTest {

    @Autowired
    JdbcClient jdbc;

    @Test
    void aQuestDraggedOntoTheCoinIsWonByTheFirstGuildmateToFinishIt() {
        String aliceName = uniqueUsername("alice");
        String bobName = uniqueUsername("bob");
        Page alice = register(aliceName, "Fighter");
        Page bob = register(bobName, "Fighter");
        guildOf(aliceName, bobName);
        gold(aliceName, 40);
        alice.reload();
        newQuest(alice, "Swim a kilometre");

        // Changing her mind costs nothing.
        dragOntoTheCoin(alice, "Swim a kilometre");
        Locator prompt = alice.getByRole(AriaRole.DIALOG);
        assertThat(prompt).containsText("Swim a kilometre");
        // The stake is the quest's difficulty's: nothing to type.
        assertThat(prompt).containsText("10 of your 40 gold");
        assertThat(prompt).containsText("and 2 Aura");
        assertThat(prompt.locator("input")).hasCount(0);
        prompt.getByRole(AriaRole.BUTTON, named("Cancel")).click();
        assertThat(prompt).isHidden();
        assertThat(quest(alice, "Swim a kilometre")).isVisible();

        dragOntoTheCoin(alice, "Swim a kilometre");
        prompt.getByRole(AriaRole.BUTTON, named("Wager 10 gold")).click();

        assertThat(toast(alice)).containsText("Wagered");
        assertThat(quest(alice, "Swim a kilometre")).hasCount(0);
        assertThat(alice.locator("[data-gold]")).hasText("30");
        // The Dungeon has enough in it: the wagers are in the Aura Farm. Nothing new for her in
        // there, and nothing for her to finish.
        assertThat(alice.locator("#wagers")).hasCount(0);
        goTo(alice, "Aura Farm");
        assertThat(alice.locator("#wagers")).isVisible();
        assertThat(dot(alice)).isHidden();
        assertThat(placeDot(alice)).hasCount(0);
        open(alice);
        assertThat(wager(alice, "Swim a kilometre")).containsText("Yours");
        assertThat(wager(alice, "Swim a kilometre").getByRole(AriaRole.BUTTON)).hasCount(0);

        // Bob: a dot by the place's name, one on the panel, and it stays folded until he opens it.
        bob.reload();
        assertThat(placeDot(bob)).isVisible();
        goTo(bob, "Aura Farm");
        assertThat(dot(bob)).isVisible();
        assertThat(wager(bob, "Swim a kilometre")).isHidden();
        open(bob);
        assertThat(wager(bob, "Swim a kilometre")).isVisible();
        assertThat(wager(bob, "Swim a kilometre")).containsText(Pattern.compile("10 gold \\+ 2 Aura.*" + aliceName + ".*7 days left"));
        assertThat(dot(bob)).isHidden();
        assertThat(placeDot(bob)).hasCount(0);
        bob.reload();
        assertThat(bob.locator("#wagers")).isVisible();
        assertThat(dot(bob)).isHidden();
        assertThat(placeDot(bob)).hasCount(0);

        open(bob);
        wager(bob, "Swim a kilometre").getByRole(AriaRole.BUTTON, named("Complete Swim a kilometre")).click();
        // An easy quest drops 5 gold; the stake comes on top.
        assertThat(toast(bob)).containsText("+2 Aura");
        assertThat(toast(bob)).containsText("+15 gold");
        assertThat(bob.locator("[data-gold]")).hasText("15");
        assertThat(wager(bob, "Swim a kilometre")).containsText("You finished it first");
        // The character on the same page has the Aura too.
        assertThat(bob.locator("#caption")).containsText("2 Aura");

        // News for Alice: her wager was won, and the boss's hits say by whom.
        alice.reload();
        assertThat(placeDot(alice)).isVisible();
        assertThat(dot(alice)).isVisible();
        open(alice);
        assertThat(wager(alice, "Swim a kilometre")).containsText(bobName + " finished it first");
        assertThat(placeDot(alice)).hasCount(0);
        goTo(alice, "Dungeon");
        assertThat(alice.locator(".hits .row").first()).containsText("Swim a kilometre");
    }

    @Test
    void withoutAGuildThereIsNoCoinAndNoPanel() {
        Page page = register(uniqueUsername("loner"), "Fighter");
        newQuest(page, "Read a book");

        pickUp(page, "Read a book");

        assertThat(page.locator(".drag-ghost")).isVisible();
        assertThat(page.locator("#wager-coin")).isHidden();
        page.mouse().up();

        goTo(page, "Aura Farm");
        assertThat(page.locator("#guild-body")).containsText("Join");
        assertThat(page.locator("#wagers")).isHidden();
    }

    /** From the keyboard: W on a focused card asks the same. With too little gold there is nothing to press. */
    @Test
    void tooLittleGoldIsSaidInThePrompt() {
        String poorName = uniqueUsername("poor");
        String mateName = uniqueUsername("mate");
        Page page = register(poorName, "Fighter");
        register(mateName, "Bard");
        guildOf(poorName, mateName);
        page.reload();
        newQuest(page, "Sell the bike");

        quest(page, "Sell the bike").focus();
        page.keyboard().press("w");

        Locator prompt = page.getByRole(AriaRole.DIALOG);
        assertThat(prompt).containsText("10 gold. You have 0");
        assertThat(prompt.getByRole(AriaRole.BUTTON)).hasCount(1);
        prompt.getByRole(AriaRole.BUTTON, named("Close")).click();
        assertThat(quest(page, "Sell the bike")).isVisible();
    }

    // --- Helpers ------------------------------------------------------------------------------

    private static Locator.GetByRoleOptions named(String name) {
        return new Locator.GetByRoleOptions().setName(name);
    }

    private static Locator quest(Page page, String title) {
        return page.locator("#quests .row").filter(new Locator.FilterOptions().setHasText(title));
    }

    private static Locator wager(Page page, String title) {
        return page.locator("#wagers .row").filter(new Locator.FilterOptions().setHasText(title));
    }

    private static Locator dot(Page page) {
        return page.locator("#wagers .fresh-dot");
    }

    /** The dot by the Aura Farm's name, on every page. */
    private static Locator placeDot(Page page) {
        return page.locator(".places a[href='/aura-farm.html'] .marker");
    }

    private static void open(Page page) {
        page.locator("#wagers > summary").click();
    }

    private static void newQuest(Page page, String title) {
        Locator form = page.getByRole(AriaRole.FORM, new Page.GetByRoleOptions().setName("New quest"));
        form.getByLabel("New quest").fill(title);
        form.getByLabel("New quest").press("Enter");
        assertThat(quest(page, title)).isVisible();
    }

    /** Picks the card up with the mouse and moves it a little, so it comes loose. */
    private static void pickUp(Page page, String title) {
        quest(page, title).scrollIntoViewIfNeeded();
        BoundingBox card = quest(page, title).boundingBox();
        page.mouse().move(card.x + 60, card.y + 10);
        page.mouse().down();
        page.mouse().move(card.x + 70, card.y + 20);
    }

    /** The coin is there only while a card is in the air. */
    private static void dragOntoTheCoin(Page page, String title) {
        assertThat(page.locator("#wager-coin")).isHidden();
        pickUp(page, title);
        assertThat(page.locator("#wager-coin")).isVisible();
        BoundingBox coin = page.locator("#wager-coin").boundingBox();
        page.mouse().move(coin.x + coin.width / 2, coin.y + coin.height / 2);
        page.mouse().up();
        assertThat(page.locator("#wager-coin")).isHidden();
    }

    /** Both in one guild, the quick way: founding and joining have a test of their own. */
    private void guildOf(String... usernames) {
        long guildId = jdbc.sql("""
                INSERT INTO guild (name, invite_code, created_at)
                VALUES ('Gamblers', substr(md5(random()::text), 1, 8), now()) RETURNING id
                """).query(Long.class).single();
        for (String username : usernames) {
            jdbc.sql("""
                    INSERT INTO guild_member (user_id, guild_id, joined_at)
                    SELECT id, :guildId, now() FROM app_user WHERE username = :username
                    """).param("guildId", guildId).param("username", username).update();
        }
    }

    /** Gold from something done before. */
    private void gold(String username, int amount) {
        jdbc.sql("""
                WITH deed AS (
                    INSERT INTO activity (user_id, kind, title, day, client_request_id, goal_tap, created_at)
                    SELECT id, 'LOG', 'Old deeds', current_date, gen_random_uuid(), false, now()
                    FROM app_user WHERE username = :username
                    RETURNING id, user_id)
                INSERT INTO gold_event (user_id, amount, source, activity_id, created_at)
                SELECT user_id, :amount, 'ACTIVITY', id, now() FROM deed
                """).param("username", username).param("amount", amount).update();
    }
}
