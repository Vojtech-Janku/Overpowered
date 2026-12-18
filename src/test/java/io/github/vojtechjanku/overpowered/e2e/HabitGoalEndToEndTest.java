package io.github.vojtechjanku.overpowered.e2e;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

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
        assertThat(edit.getByRole(AriaRole.RADIO, new Locator.GetByRoleOptions().setName("Times a week"))).isChecked();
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

        form.getByRole(AriaRole.RADIO, new Locator.GetByRoleOptions().setName("Times a week")).check();
        times.fill("5");
        form.getByRole(AriaRole.RADIO, new Locator.GetByRoleOptions().setName("Times a month")).check();
        assertThat(times).hasValue("5");

        times.fill("20");
        form.getByRole(AriaRole.RADIO, new Locator.GetByRoleOptions().setName("Times a week")).check();
        assertThat(times).hasValue("7");
    }

    private static void addGoalHabit(Page page, String title, String times) {
        page.locator("#all-habits > summary").click();
        Locator form = page.getByRole(AriaRole.FORM, new Page.GetByRoleOptions().setName("New habit"));
        form.getByRole(AriaRole.TEXTBOX).fill(title);
        form.getByRole(AriaRole.RADIO, new Locator.GetByRoleOptions().setName("Times a week")).check();
        form.getByRole(AriaRole.SPINBUTTON, new Locator.GetByRoleOptions().setName("Times")).fill(times);
        button(form, "Add habit").click();
    }

    private static Locator button(Locator scope, String name) {
        return scope.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName(name));
    }
}
