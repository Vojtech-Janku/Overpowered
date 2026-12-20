package io.github.vojtechjanku.overpowered.e2e;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static org.assertj.core.api.Assertions.assertThat;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.AriaRole;

import org.junit.jupiter.api.Test;

/** A habit can have a goal of N times a week or a month instead of days. */
class HabitGoalEndToEndTest extends EndToEndTest {

    @Test
    void aWeekGoalHabitShowsItsProgressAndKeepsItsGoalWhenEdited() {
        Page page = register(uniqueUsername("goal"), "Bard");
        addGoalHabit(page, "Cello", "3");

        Locator habitRow = page.locator("#habits .row").filter(new Locator.FilterOptions().setHasText("Cello"));
        assertThat(habitRow.locator(".days")).hasText("3× a week");

        Locator todayRow = page.locator("#today li").filter(new Locator.FilterOptions().setHasText("Cello"));
        assertThat(todayRow).containsText("0 of 3 this week");
        button(todayRow, "Complete Cello").click();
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
        button(todayRow, "Complete Cello").click();

        assertThat(todayRow).containsText("1 of 1 this week");
        assertThat(todayRow).containsText("goal met");
        assertThat(toast(page)).containsText("+10 Aura");
    }

    @Test
    void switchingTheModeKeepsATypedNumberWithinTheNewLimit() {
        Page page = register(uniqueUsername("mode"), "Bard");
        page.locator("#all-habits > summary").click();
        Locator form = page.getByRole(AriaRole.FORM, new Page.GetByRoleOptions().setName("New habit"));
        Locator times = form.getByRole(AriaRole.SPINBUTTON, new Locator.GetByRoleOptions().setName("Times"));

        howOften(form).selectOption("Times a week");
        times.fill("5");
        howOften(form).selectOption("Times a month");
        assertThat(times).hasValue("5");

        times.fill("20");
        howOften(form).selectOption("Times a week");
        assertThat(times).hasValue("7");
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
        page.locator("#all-habits > summary").click();
        Locator form = page.getByRole(AriaRole.FORM, new Page.GetByRoleOptions().setName("New habit"));
        Locator menu = howOften(form);

        assertThat(menu).hasValue("DAYS");
        assertThat(menu.locator("option")).hasText(new String[] {"On these days", "Times a week", "Times a month"});
        var formBox = form.boundingBox();
        var menuBox = menu.boundingBox();
        assertThat(menuBox.x + menuBox.width).isLessThanOrEqualTo(formBox.x + formBox.width);
        assertThat(((Number) page.evaluate("document.documentElement.scrollWidth")).intValue()).isLessThanOrEqualTo(375);
    }

    private static void addGoalHabit(Page page, String title, String times) {
        page.locator("#all-habits > summary").click();
        Locator form = page.getByRole(AriaRole.FORM, new Page.GetByRoleOptions().setName("New habit"));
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
