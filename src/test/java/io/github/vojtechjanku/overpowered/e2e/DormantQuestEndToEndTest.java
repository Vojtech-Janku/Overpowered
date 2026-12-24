package io.github.vojtechjanku.overpowered.e2e;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.AriaRole;
import com.microsoft.playwright.options.BoundingBox;

import org.junit.jupiter.api.Test;

/**
 * Quests for some other day: dragged onto the moon they leave the quests, and nothing about them is
 * left there. A small moon by the page's title opens them, only when the player wants to see them.
 */
class DormantQuestEndToEndTest extends EndToEndTest {

    @Test
    void aQuestDraggedOntoTheMoonSleepsUntilItIsDraggedBackOut() {
        Page page = widePage("sleepy");
        newQuest(page, "Restore the piano");
        newQuest(page, "Hang the shelf");
        // With nothing asleep there is no moon by the title, and the big one is there only during a drag.
        assertThat(moon(page)).isHidden();
        assertThat(page.locator("#dormant")).isHidden();
        assertThat(page.locator("#dormant-moon")).isHidden();

        dragOnto(page, quest(page, "Restore the piano"), "#dormant-moon");

        assertThat(toast(page)).containsText("Restore the piano");
        assertThat(quest(page, "Restore the piano")).hasCount(0);
        assertThat(page.locator("#dormant-moon")).isHidden();
        // Out of sight: only the moon by the title says there is something, and not how much.
        assertThat(moon(page)).isVisible();
        assertThat(moon(page)).hasText("");
        assertThat(moon(page)).hasAttribute("aria-expanded", "false");
        assertThat(page.locator("#dormant")).isHidden();
        assertThat(questPanel(page)).not().containsText("Dormant");

        moon(page).click();
        assertThat(moon(page)).hasAttribute("aria-expanded", "true");
        assertThat(asleep(page, "Restore the piano")).isVisible();
        moon(page).click();
        assertThat(page.locator("#dormant")).isHidden();
        // Opened is for now only: the page starts with it closed.
        moon(page).click();
        assertThat(page.locator("#dormant")).isVisible();
        page.reload();
        assertThat(moon(page)).isVisible();
        assertThat(page.locator("#dormant")).isHidden();

        // It can be woken, dropped for good or dragged, but not done.
        moon(page).click();
        assertThat(asleep(page, "Restore the piano").getByRole(AriaRole.BUTTON)).hasCount(2);
        assertThat(button(asleep(page, "Restore the piano"), "Wake Restore the piano")).isVisible();
        assertThat(button(asleep(page, "Restore the piano"), "Drop Restore the piano")).isVisible();

        // Already asleep: no moon for it, and no coin.
        pickUp(page, asleep(page, "Restore the piano"));
        assertThat(page.locator(".drag-ghost")).isVisible();
        assertThat(page.locator("#dormant-moon")).isHidden();
        assertThat(page.locator("#wager-coin")).isHidden();
        BoundingBox shelf = quest(page, "Hang the shelf").boundingBox();
        page.mouse().move(shelf.x + 60, shelf.y + 3);
        page.mouse().up();

        assertThat(page.locator("#quests .row strong")).hasText(new String[] {"Restore the piano", "Hang the shelf"});
        assertThat(page.locator("#dormant")).isHidden();
        assertThat(moon(page)).isHidden();
        button(quest(page, "Restore the piano"), "Complete Restore the piano").click();
        assertThat(toast(page)).containsText("+10 CHA");
    }

    /** While they are open, a card can also be dropped among the dormant quests, at a chosen place. */
    @Test
    void theOpenDormantQuestsTakeACardToo() {
        Page page = widePage("dozy");
        newQuest(page, "Learn to sail");
        newQuest(page, "Build a kayak");
        dragOnto(page, quest(page, "Learn to sail"), "#dormant-moon");
        moon(page).click();

        pickUp(page, quest(page, "Build a kayak"));
        BoundingBox sail = asleep(page, "Learn to sail").boundingBox();
        page.mouse().move(sail.x + 60, sail.y + 3);
        page.mouse().up();

        assertThat(page.locator("#dormant .row strong")).hasText(new String[] {"Build a kayak", "Learn to sail"});
        assertThat(quest(page, "Build a kayak")).hasCount(0);
    }

    /** On a phone the quests are further down than a drag is comfortable: one tap wakes it. */
    @Test
    void onAPhoneATapWakesIt() {
        Page page = register(uniqueUsername("phone"), "Bard");
        page.setViewportSize(375, 700);
        newQuest(page, "Learn to sail");
        newQuest(page, "Build a kayak");
        dragOnto(page, quest(page, "Learn to sail"), "#dormant-moon");
        assertThat(quest(page, "Learn to sail")).hasCount(0);

        moon(page).click();
        button(asleep(page, "Learn to sail"), "Wake Learn to sail").click();

        assertThat(toast(page)).containsText("back on your quests");
        assertThat(page.locator("#quests .row strong")).hasText(new String[] {"Build a kayak", "Learn to sail"});
        assertThat(page.locator("#dormant")).isHidden();
    }

    /** From the keyboard: D puts a focused card to sleep, and wakes one that is. */
    @Test
    void theKeyboardPutsAQuestToSleepAndWakesIt() {
        Page page = register(uniqueUsername("keys"), "Bard");
        newQuest(page, "Learn to sail");

        quest(page, "Learn to sail").focus();
        page.keyboard().press("d");
        assertThat(quest(page, "Learn to sail")).hasCount(0);
        moon(page).click();

        asleep(page, "Learn to sail").focus();
        page.keyboard().press("d");
        assertThat(quest(page, "Learn to sail")).isFocused();
        assertThat(page.locator("#dormant")).isHidden();
    }

    // --- Helpers ------------------------------------------------------------------------------

    /** Both ends of each drag on the screen. */
    private Page widePage(String name) {
        Page page = register(uniqueUsername(name), "Bard");
        page.setViewportSize(1280, 1000);
        return page;
    }

    private static Locator moon(Page page) {
        return page.locator(".place-head #dormant-toggle");
    }

    private static Locator questPanel(Page page) {
        return page.locator(".panel").filter(new Locator.FilterOptions().setHas(page.locator("#quests")));
    }

    private static Locator button(Locator within, String name) {
        return within.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName(name).setExact(true));
    }

    private static Locator quest(Page page, String title) {
        return page.locator("#quests .row").filter(new Locator.FilterOptions().setHasText(title));
    }

    private static Locator asleep(Page page, String title) {
        return page.locator("#dormant .row").filter(new Locator.FilterOptions().setHasText(title));
    }

    private static void newQuest(Page page, String title) {
        Locator form = page.getByRole(AriaRole.FORM, new Page.GetByRoleOptions().setName("New quest"));
        form.getByLabel("New quest").fill(title);
        form.getByLabel("New quest").press("Enter");
        assertThat(quest(page, title)).isVisible();
    }

    /** Picks the card up with the mouse and moves it a little, so it comes loose. */
    private static void pickUp(Page page, Locator card) {
        card.scrollIntoViewIfNeeded();
        BoundingBox box = card.boundingBox();
        page.mouse().move(box.x + 60, box.y + 10);
        page.mouse().down();
        page.mouse().move(box.x + 70, box.y + 20);
    }

    private static void dragOnto(Page page, Locator card, String target) {
        pickUp(page, card);
        assertThat(page.locator(target)).isVisible();
        BoundingBox box = page.locator(target).boundingBox();
        page.mouse().move(box.x + box.width / 2, box.y + box.height / 2);
        page.mouse().up();
    }
}
