package io.github.vojtechjanku.overpowered.e2e;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static org.assertj.core.api.Assertions.assertThat;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Route;
import com.microsoft.playwright.options.AriaRole;

import org.junit.jupiter.api.Test;

/** A habit can have a goal of N times a week or a month instead of days. */
class HabitGoalEndToEndTest extends EndToEndTest {

    @Test
    void aWeekGoalHabitShowsItsProgressAndKeepsItsGoalWhenEdited() {
        Page page = register(uniqueUsername("goal"), "Bard");
        addGoalHabit(page, "Cello", "3");
        page.locator("#all-habits > summary").click();

        Locator habitRow = page.locator("#habits .row").filter(new Locator.FilterOptions().setHasText("Cello"));
        assertThat(habitRow.locator(".days")).hasText("3× a week");

        Locator todayRow = page.locator("#today li").filter(new Locator.FilterOptions().setHasText("Cello"));
        assertThat(todayRow).containsText("0 of 3 this week");
        button(todayRow, "Count Cello (0 today)").click();
        assertThat(todayRow).containsText("1 of 3 this week");

        button(habitRow, "Edit Cello").click();
        Locator edit = page.getByRole(AriaRole.FORM, new Page.GetByRoleOptions().setName("Edit Cello"));
        assertThat(howOften(edit)).hasValue("WEEK");
        assertThat(edit.getByRole(AriaRole.SPINBUTTON, new Locator.GetByRoleOptions().setName("Times")))
                .hasValue("3");
    }

    @Test
    void aOnceAWeekGoalIsMetByOneTick() {
        Page page = register(uniqueUsername("once"), "Bard");
        addGoalHabit(page, "Cello", "1");

        Locator todayRow = page.locator("#today li").filter(new Locator.FilterOptions().setHasText("Cello"));
        button(todayRow, "Count Cello (0 today)").click();

        assertThat(todayRow).containsText("1 of 1 this week");
        assertThat(todayRow).containsText("goal met");
        assertThat(toast(page)).containsText("+10 Aura");
    }

    /**
     * A goal habit has no limit a day: each tap counts once more, and the circle shows today's
     * taps. After a tap the row rests for three seconds, so a double tap counts once. The wait
     * runs on Playwright's fake clock.
     */
    @Test
    void aGoalHabitCountsEveryTapAfterAShortWait() {
        Page page = register(uniqueUsername("taps"), "Bard");
        page.clock().install();
        page.navigate(url("/"));
        addGoalHabit(page, "Cello", "3");
        Locator todayRow = page.locator("#today li").filter(new Locator.FilterOptions().setHasText("Cello"));

        // The circle counts, the rest of the row doesn't.
        todayRow.getByText("Cello").click();
        button(todayRow, "Count Cello (0 today)").click();
        Locator once = button(todayRow, "Count Cello (1 today)");
        assertThat(once).hasText("1");
        assertThat(todayRow).containsText("1 of 3 this week");
        assertThat(once).isDisabled();

        page.clock().runFor(3_000);
        assertThat(once).isEnabled();
        once.click();
        assertThat(button(todayRow, "Count Cello (2 today)")).isVisible();
        assertThat(todayRow).containsText("2 of 3 this week");
    }

    /** A tap the server counted but whose answer never came is sent again with the same tapId. */
    @Test
    void aTapWhoseAnswerWasLostIsResentNotCountedTwice() {
        Page page = register(uniqueUsername("lost"), "Bard");
        page.clock().install();
        page.navigate(url("/"));
        addGoalHabit(page, "Cello", "3");
        Locator todayRow = page.locator("#today li").filter(new Locator.FilterOptions().setHasText("Cello"));

        page.route("**/api/habits/*/complete", (Route route) -> {
            route.fetch(); // the server counts the tap ...
            route.abort(); // ... and the answer is lost on the way back
        });
        button(todayRow, "Count Cello (0 today)").click();
        assertThat(toast(page)).isVisible();
        page.unroute("**/api/habits/*/complete");

        page.clock().runFor(3_000);
        button(todayRow, "Count Cello (0 today)").click();
        assertThat(button(todayRow, "Count Cello (1 today)")).isVisible();
        assertThat(todayRow).containsText("1 of 3 this week");
    }

    /**
     * Once the list shows the lost tap counted (another habit's tick redrew it), the kept tapId is
     * stale: the next tap is a new one and counts.
     */
    @Test
    void aLostTapIsNotResentOnceTheListShowsItCounted() {
        Page page = register(uniqueUsername("stale"), "Bard");
        page.clock().install();
        page.navigate(url("/"));
        addGoalHabit(page, "Cello", "3");
        Locator todayRow = page.locator("#today li").filter(new Locator.FilterOptions().setHasText("Cello"));

        page.route("**/api/habits/*/complete", (Route route) -> {
            route.fetch();
            route.abort();
        });
        button(todayRow, "Count Cello (0 today)").click();
        assertThat(toast(page)).isVisible();
        page.unroute("**/api/habits/*/complete");

        button(page.locator("#today"), "Complete Draw something").click();
        Locator once = button(todayRow, "Count Cello (1 today)");
        assertThat(once).isVisible();

        page.clock().runFor(3_000);
        once.click();
        assertThat(button(todayRow, "Count Cello (2 today)")).isVisible();
        assertThat(todayRow).containsText("2 of 3 this week");
    }

    /** A gateway error does not say whether the server counted the tap: it is resent, not counted twice. */
    @Test
    void aTapAnsweredWithAGatewayErrorIsResentNotCountedTwice() {
        Page page = register(uniqueUsername("gateway"), "Bard");
        page.clock().install();
        page.navigate(url("/"));
        addGoalHabit(page, "Cello", "3");
        Locator todayRow = page.locator("#today li").filter(new Locator.FilterOptions().setHasText("Cello"));

        page.route("**/api/habits/*/complete", (Route route) -> {
            route.fetch(); // the server counts the tap ...
            route.fulfill(new Route.FulfillOptions().setStatus(502).setBody("Bad Gateway")); // ... the proxy fails
        });
        button(todayRow, "Count Cello (0 today)").click();
        assertThat(toast(page)).isVisible();
        page.unroute("**/api/habits/*/complete");

        page.clock().runFor(3_000);
        button(todayRow, "Count Cello (0 today)").click();
        assertThat(button(todayRow, "Count Cello (1 today)")).isVisible();
        assertThat(todayRow).containsText("1 of 3 this week");
    }

    @Test
    void switchingTheModeKeepsATypedNumber() {
        Page page = register(uniqueUsername("mode"), "Bard");
        Locator form = openForm(page, "New habit");
        Locator times = form.getByRole(AriaRole.SPINBUTTON, new Locator.GetByRoleOptions().setName("Times"));

        howOften(form).selectOption("Times a month");
        times.fill("20");
        howOften(form).selectOption("Times a week");
        assertThat(times).hasValue("20");
    }

    /** More than once a day is fine: ten times a week. */
    @Test
    void aGoalMayAskForMoreThanOnceADay() {
        Page page = register(uniqueUsername("often"), "Bard");
        Locator form = openForm(page, "New habit");

        form.getByLabel("New habit").fill("Stretch");
        howOften(form).selectOption("Times a week");
        form.getByRole(AriaRole.SPINBUTTON, new Locator.GetByRoleOptions().setName("Times")).fill("10");
        button(form, "Add habit").click();

        assertThat(page.locator("#today")).containsText("0 of 10 this week");
    }

    /**
     * "How often" is one menu that starts on the days, and it stays inside a 375px phone even in a
     * wide font, as on a phone or a Linux machine without the narrow font the page asks for first.
     */
    @Test
    void howOftenIsOneMenuThatStartsOnTheDaysAndFitsAPhone() {
        Page page = register(uniqueUsername("narrow"), "Bard");
        page.setViewportSize(375, 800);
        page.addStyleTag(new Page.AddStyleTagOptions()
                .setContent("body, body * { font-family: 'DejaVu Sans', Verdana, sans-serif !important; }"));
        Locator form = openForm(page, "New habit");
        Locator menu = howOften(form);

        assertThat(menu).hasValue("DAYS");
        assertThat(menu.locator("option")).hasText(new String[] {"On these days", "Times a week", "Times a month"});
        var formBox = form.boundingBox();
        var menuBox = menu.boundingBox();
        assertThat(menuBox.x + menuBox.width).isLessThanOrEqualTo(formBox.x + formBox.width);
        assertThat(((Number) page.evaluate("document.documentElement.scrollWidth")).intValue()).isLessThanOrEqualTo(375);
    }

    private static void addGoalHabit(Page page, String title, String times) {
        Locator form = openForm(page, "New habit");
        form.getByRole(AriaRole.TEXTBOX).fill(title);
        howOften(form).selectOption("Times a week");
        form.getByRole(AriaRole.SPINBUTTON, new Locator.GetByRoleOptions().setName("Times")).fill(times);
        button(form, "Add habit").click();
    }

    private static Locator howOften(Locator form) {
        return form.getByRole(AriaRole.COMBOBOX, new Locator.GetByRoleOptions().setName("How often"));
    }

    private static Locator button(Locator scope, String name) {
        return scope.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName(name));
    }
}
