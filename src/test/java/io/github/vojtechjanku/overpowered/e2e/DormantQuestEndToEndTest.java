package io.github.vojtechjanku.overpowered.e2e;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.AriaRole;
import com.microsoft.playwright.options.BoundingBox;

import org.junit.jupiter.api.Test;

/**
 * Quests for some other day: dragged onto the moon they leave the list, and wait folded away
 * under it until the player opens that and drags them back out.
 */
class DormantQuestEndToEndTest extends EndToEndTest {

    @Test
    void aQuestDraggedOntoTheMoonSleepsUntilItIsDraggedBackOut() {
        Page page = register(uniqueUsername("sleepy"), "Bard");
        page.setViewportSize(1280, 900); // both ends of each drag on the screen
        newQuest(page, "Restore the piano");
        newQuest(page, "Hang the shelf");
        // With nothing asleep there is nothing to see, and the moon is there only during a drag.
        assertThat(page.locator("#dormant")).isHidden();
        assertThat(page.locator("#dormant-moon")).isHidden();

        dragOnto(page, quest(page, "Restore the piano"), "#dormant-moon");

        assertThat(toast(page)).containsText("Restore the piano");
        assertThat(quest(page, "Restore the piano")).hasCount(0);
        assertThat(page.locator("#dormant-moon")).isHidden();
        // Out of sight: folded, with only a count.
        assertThat(page.locator("#dormant > summary")).containsText("Dormant");
        assertThat(page.locator("#dormant > summary")).containsText("1");
        assertThat(asleep(page, "Restore the piano")).isHidden();

        page.reload();
        assertThat(asleep(page, "Restore the piano")).isHidden();
        page.locator("#dormant > summary").click();
        assertThat(asleep(page, "Restore the piano")).isVisible();
        // It can be dropped for good or dragged, but not done.
        assertThat(asleep(page, "Restore the piano").getByRole(AriaRole.BUTTON)).hasCount(1);
        assertThat(asleep(page, "Restore the piano").getByRole(AriaRole.BUTTON)).hasAccessibleName("Drop Restore the piano");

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
        quest(page, "Restore the piano").getByRole(AriaRole.BUTTON,
                new Locator.GetByRoleOptions().setName("Complete Restore the piano")).click();
        assertThat(toast(page)).containsText("+10 CHA");
    }

    /** Once something is asleep, a card can also be dropped on the folded section itself. */
    @Test
    void theFoldedSectionTakesACardToo() {
        Page page = register(uniqueUsername("dozy"), "Bard");
        page.setViewportSize(1280, 900); // both ends of each drag on the screen
        newQuest(page, "Learn to sail");
        newQuest(page, "Build a kayak");
        dragOnto(page, quest(page, "Learn to sail"), "#dormant-moon");
        assertThat(page.locator("#dormant > summary")).containsText("1");

        dragOnto(page, quest(page, "Build a kayak"), "#dormant > summary");

        assertThat(page.locator("#dormant > summary")).containsText("2");
        assertThat(quest(page, "Build a kayak")).hasCount(0);
        page.locator("#dormant > summary").click();
        assertThat(page.locator("#dormant .row strong")).hasText(new String[] {"Learn to sail", "Build a kayak"});
    }

    /** On a phone the list may be out of sight: let go anywhere outside the section, and it wakes up last. */
    @Test
    void onAPhoneItIsEnoughToDragItOutOfTheSection() {
        Page page = register(uniqueUsername("phone"), "Bard");
        page.setViewportSize(375, 700);
        newQuest(page, "Learn to sail");
        newQuest(page, "Build a kayak");
        dragOnto(page, quest(page, "Learn to sail"), "#dormant-moon");
        page.locator("#dormant > summary").click();

        pickUp(page, asleep(page, "Learn to sail"));
        BoundingBox section = page.locator("#dormant").boundingBox();
        page.mouse().move(section.x + 60, section.y - 30);
        page.mouse().up();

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
        page.locator("#dormant > summary").click();

        asleep(page, "Learn to sail").focus();
        page.keyboard().press("d");
        assertThat(quest(page, "Learn to sail")).isVisible();
        assertThat(page.locator("#dormant")).isHidden();
    }

    // --- Helpers ------------------------------------------------------------------------------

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
