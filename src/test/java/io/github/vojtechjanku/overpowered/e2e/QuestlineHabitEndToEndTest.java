package io.github.vojtechjanku.overpowered.e2e;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.microsoft.playwright.CDPSession;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.AriaRole;
import com.microsoft.playwright.options.BoundingBox;
import java.util.ArrayList;
import java.util.List;
import org.assertj.core.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * A habit dragged onto a questline lasts as long as the questline: it is still done under Today's
 * habits, the questline counts it, and finishing the questline switches it off.
 */
class QuestlineHabitEndToEndTest extends EndToEndTest {

    /** One of the Bard's starter habits, due every day. */
    private static final String HABIT = "Draw something";

    @Test
    void aHabitDraggedOntoAQuestlineEndsWithIt() {
        Page page = widePage("runner");
        startQuestline(page, "Fill a sketchbook");
        assertThat(questline(page)).containsText("Drag a quest or a habit here");

        drag(page, today(page), questline(page));

        assertThat(toast(page)).containsText("switches off when the questline ends");
        assertThat(inQuestline(page)).containsText("Not done yet");
        // The drag was no tap: the habit is still there to be done, in its usual place.
        assertThat(today(page).locator(".task")).hasAttribute("data-status", "OPEN");
        today(page).getByRole(AriaRole.BUTTON).click();
        assertThat(inQuestline(page)).containsText("Done once");
        page.reload();
        assertThat(inQuestline(page)).containsText("Done once");

        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Finish Fill a sketchbook")).click();
        assertThat(toast(page)).containsText(HABIT);
        assertThat(page.locator("#questlines .questline")).hasCount(0);
        page.locator("#all-habits > summary").click();
        assertThat(page.getByRole(AriaRole.SWITCH, new Page.GetByRoleOptions().setName(HABIT + " is on")))
                .not().isChecked();
    }

    @Test
    void aHabitIsTakenOutByItsButtonOrByDraggingItBack() {
        Page page = widePage("quitter");
        startQuestline(page, "Fill a sketchbook");

        drag(page, today(page), questline(page));
        assertThat(inQuestline(page)).isVisible();
        // Folded, the questline hides its habits too.
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Fold Fill a sketchbook").setExact(true)).click();
        assertThat(inQuestline(page)).isHidden();
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Unfold Fill a sketchbook")).click();
        inQuestline(page).getByRole(AriaRole.BUTTON,
                new Locator.GetByRoleOptions().setName("Take " + HABIT + " out of the questline")).click();
        assertThat(inQuestline(page)).hasCount(0);
        assertThat(today(page)).isVisible();

        drag(page, today(page), questline(page));
        assertThat(inQuestline(page)).isVisible();
        drag(page, inQuestline(page), page.locator("#today-title"));
        assertThat(inQuestline(page)).hasCount(0);

        // A habit in the folded list can be dragged as well.
        page.locator("#all-habits > summary").click();
        drag(page, page.locator("#habits .row").filter(new Locator.FilterOptions().setHasText(HABIT)), questline(page));
        assertThat(inQuestline(page)).isVisible();
    }

    /** Picked up and put back where it was: neither moved nor ticked. */
    @Test
    void aHabitPutBackWhereItWasIsNotTicked() {
        Page page = widePage("undecided");
        startQuestline(page, "Fill a sketchbook");
        BoundingBox row = today(page).boundingBox();
        page.mouse().move(row.x + 80, row.y + 15);
        page.mouse().down();
        page.mouse().move(row.x + 120, row.y + 25);
        assertThat(page.locator(".drag-ghost")).isVisible();
        page.mouse().up();
        assertThat(page.locator(".drag-ghost")).hasCount(0);
        page.reload();
        assertThat(today(page).locator(".task")).hasAttribute("data-status", "OPEN");
    }

    /** From the keyboard: Q takes a focused habit to the next questline, and past the last one out. */
    @Test
    void theKeyQMovesAHabitThroughTheQuestlines() {
        Page page = widePage("typist");
        startQuestline(page, "Fill a sketchbook");

        today(page).getByRole(AriaRole.BUTTON).focus();
        page.keyboard().press("q");
        assertThat(inQuestline(page)).isVisible();
        assertThat(today(page).getByRole(AriaRole.BUTTON)).isFocused();
        page.keyboard().press("q");
        assertThat(inQuestline(page)).hasCount(0);
    }

    /**
     * Under a finger the circle ticks the habit, and the rest of the row doesn't: a tap there is an
     * accident. Holding the row for a moment picks it up.
     */
    @Test
    void aFingerHoldsAHabitToDragItAndTapsItsCircleToTickIt() {
        Page page = register(uniqueUsername("thumb"), "Bard");
        page.setViewportSize(375, 1400);
        startQuestline(page, "Fill a sketchbook");
        CDPSession finger = page.context().newCDPSession(page);
        BoundingBox from = today(page).boundingBox();
        BoundingBox to = questline(page).boundingBox();

        touch(finger, "touchStart", from.x + 80, from.y + 15);
        assertThat(page.locator(".drag-ghost")).isVisible();
        touch(finger, "touchMove", to.x + 80, to.y + 20);
        touch(finger, "touchEnd", 0, 0);
        assertThat(inQuestline(page)).containsText("Not done yet");

        List<String> ticks = new ArrayList<>();
        page.onRequest(request -> {
            if (request.url().endsWith("/complete")) ticks.add(request.url());
        });
        from = today(page).boundingBox();
        touch(finger, "touchStart", from.x + 80, from.y + 15);
        touch(finger, "touchEnd", 0, 0);
        page.waitForTimeout(500); // long enough for a tick to have been sent
        Assertions.assertThat(ticks).isEmpty();

        // A thumb is no needle: right beside the circle counts as well.
        from = today(page).boundingBox();
        touch(finger, "touchStart", from.x + 6, from.y + from.height / 2);
        touch(finger, "touchEnd", 0, 0);
        assertThat(inQuestline(page)).containsText("Done once");
    }

    // --- Helpers ------------------------------------------------------------------------------

    /** Wide enough for two columns, and tall enough for both ends of a drag. */
    private Page widePage(String name) {
        Page page = register(uniqueUsername(name), "Bard");
        page.setViewportSize(1280, 1000);
        return page;
    }

    private static Locator today(Page page) {
        return page.locator("#today li").filter(new Locator.FilterOptions().setHasText(HABIT));
    }

    private static Locator questline(Page page) {
        return page.locator("#questlines .questline")
                .filter(new Locator.FilterOptions().setHasText("Fill a sketchbook"));
    }

    private static Locator inQuestline(Page page) {
        return questline(page).locator(".habits .row").filter(new Locator.FilterOptions().setHasText(HABIT));
    }

    private static void startQuestline(Page page, String title) {
        Locator form = openForm(page, "New questline");
        form.getByLabel("Start a questline").fill(title);
        form.getByLabel("Start a questline").press("Enter");
        assertThat(questline(page)).isVisible();
    }

    private static void drag(Page page, Locator card, Locator target) {
        BoundingBox from = card.boundingBox();
        BoundingBox to = target.boundingBox();
        page.mouse().move(from.x + 80, from.y + 15);
        page.mouse().down();
        page.mouse().move(from.x + 90, from.y + 25);
        page.mouse().move(to.x + to.width / 2, to.y + to.height / 2);
        page.mouse().up();
        assertThat(page.locator(".drag-ghost")).hasCount(0);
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
