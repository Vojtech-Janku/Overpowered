package io.github.vojtechjanku.overpowered.e2e;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.microsoft.playwright.CDPSession;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.AriaRole;
import com.microsoft.playwright.options.BoundingBox;
import org.junit.jupiter.api.Test;

/**
 * A player puts the habits in an order by dragging them, under Today's habits or in the list of
 * all habits: it is one order. Every player here is a Bard and starts with "Draw something" and
 * "Write a poem".
 */
class HabitOrderEndToEndTest extends EndToEndTest {

    private static final String DRAW = "Draw something";
    private static final String POEM = "Write a poem";

    @Test
    void aHabitIsDraggedIntoAnotherPlace() {
        Page page = widePage("sorter");
        page.locator("#all-habits > summary").click();
        assertOrder(page, DRAW, POEM);

        BoundingBox to = row(page, "#today", DRAW).boundingBox();
        pickUp(page, row(page, "#today", POEM));
        page.mouse().move(to.x + 80, to.y + 6);
        // A gap shows where it would land.
        assertThat(page.locator("#today > .drop-slot")).isVisible();
        assertThat(page.locator("#today > li").first()).hasClass("drop-slot");
        page.mouse().up();

        assertOrder(page, POEM, DRAW);
        // A drag is no tap: nothing was done.
        assertThat(page.locator("#today .task[data-status='DONE']")).hasCount(0);
        page.reload();
        page.locator("#all-habits > summary").click();
        assertOrder(page, POEM, DRAW);

        // The list of all habits is the same order.
        to = row(page, "#habits", DRAW).boundingBox();
        pickUp(page, row(page, "#habits", POEM));
        page.mouse().move(to.x + 80, to.y + to.height - 4);
        page.mouse().up();
        assertOrder(page, DRAW, POEM);
    }

    /** A habit in a questline is under Today's habits too: moving it there doesn't take it out. */
    @Test
    void orderingAHabitLeavesItInItsQuestline() {
        Page page = widePage("keeper");
        Locator form = openForm(page, "New questline");
        form.getByLabel("Start a questline").fill("Fill a sketchbook");
        form.getByLabel("Start a questline").press("Enter");
        Locator questline = page.locator("#questlines .questline");
        BoundingBox line = questline.boundingBox();
        pickUp(page, row(page, "#today", POEM));
        page.mouse().move(line.x + line.width / 2, line.y + line.height / 2);
        page.mouse().up();
        assertThat(questline.locator(".habits .row")).containsText(POEM);

        BoundingBox to = row(page, "#today", DRAW).boundingBox();
        pickUp(page, row(page, "#today", POEM));
        page.mouse().move(to.x + 80, to.y + 6);
        saved(page, () -> page.mouse().up());

        assertThat(page.locator("#today > li").first()).containsText(POEM);
        page.reload();
        assertThat(page.locator("#today > li").first()).containsText(POEM);
        assertThat(questline.locator(".habits .row")).containsText(POEM);
    }

    /** Under a finger: held for a moment the habit comes loose, and a quick swipe still scrolls. */
    @Test
    void aFingerHoldsAHabitToMoveIt() {
        Page page = register(uniqueUsername("fingers"), "Bard");
        page.setViewportSize(375, 1400);
        CDPSession finger = page.context().newCDPSession(page);
        BoundingBox from = row(page, "#today", POEM).boundingBox();
        BoundingBox to = row(page, "#today", DRAW).boundingBox();

        touch(finger, "touchStart", from.x + 80, from.y + 15);
        assertThat(page.locator(".drag-ghost")).isVisible();
        touch(finger, "touchMove", to.x + 80, to.y + 6);
        assertThat(page.locator("#today > .drop-slot")).isVisible();
        saved(page, () -> touch(finger, "touchEnd", 0, 0));

        assertThat(page.locator("#today > li").first()).containsText(POEM);
        page.reload();
        assertThat(page.locator("#today > li").first()).containsText(POEM);
        assertThat(page.locator("#today .task[data-status='DONE']")).hasCount(0);
    }

    /** From the keyboard: Alt and an arrow. The plain arrows still scroll the page. */
    @Test
    void altAndAnArrowMoveAFocusedHabit() {
        Page page = widePage("typist");
        page.locator("#all-habits > summary").click();
        Locator poem = row(page, "#today", POEM).getByRole(AriaRole.BUTTON);

        poem.focus();
        page.keyboard().press("ArrowUp");
        page.keyboard().press("Alt+ArrowUp");
        assertOrder(page, POEM, DRAW);
        assertThat(poem).isFocused();
        page.keyboard().press("Alt+ArrowDown");
        assertOrder(page, DRAW, POEM);

        Locator edit = page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Edit " + DRAW));
        edit.focus();
        page.keyboard().press("Alt+ArrowDown");
        assertOrder(page, POEM, DRAW);
        assertThat(edit).isFocused();
    }

    // --- Helpers ------------------------------------------------------------------------------

    /** Wide enough for two columns, and tall enough for both ends of a drag. */
    private Page widePage(String name) {
        Page page = register(uniqueUsername(name), "Bard");
        page.setViewportSize(1280, 1000);
        return page;
    }

    private static Locator row(Page page, String list, String habit) {
        return page.locator(list + " > li").filter(new Locator.FilterOptions().setHasText(habit));
    }

    /** Both lists, top to bottom. */
    private static void assertOrder(Page page, String... habits) {
        assertThat(page.locator("#today > li strong")).hasText(habits);
        assertThat(page.locator("#habits > li strong")).hasText(habits);
    }

    private static void pickUp(Page page, Locator card) {
        BoundingBox box = card.boundingBox();
        page.mouse().move(box.x + 80, box.y + 15);
        page.mouse().down();
        page.mouse().move(box.x + 90, box.y + 25);
        assertThat(page.locator(".drag-ghost")).isVisible();
    }

    /** The row is in its new place at once; a reload would cut off the save, so this waits for it. */
    private static void saved(Page page, Runnable drop) {
        page.waitForResponse(response -> response.url().endsWith("/place"), drop);
    }

    private static void touch(CDPSession finger, String type, double x, double y) {
        JsonArray points = new JsonArray();
        if (!type.equals("touchEnd")) {
            JsonObject point = new JsonObject();
            point.addProperty("x", x);
            point.addProperty("y", y);
            points.add(point);
        }
        JsonObject event = new JsonObject();
        event.addProperty("type", type);
        event.add("touchPoints", points);
        finger.send("Input.dispatchTouchEvent", event);
    }
}
