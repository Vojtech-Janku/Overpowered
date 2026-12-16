package io.github.vojtechjanku.overpowered.e2e;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.ZoneId;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.AriaRole;

import org.junit.jupiter.api.Test;

/** A habit's days are picked in its form; a habit not due today waits for its days. */
class HabitDaysEndToEndTest extends EndToEndTest {

    private static final String[] DAY_NAMES =
            {"Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday"};

    @Test
    void aHabitDueOnOtherDaysWaitsForThem() {
        Page page = register(uniqueUsername("days"), "Bard");
        page.locator("#all-habits > summary").click();
        Locator newHabit = page.getByRole(AriaRole.FORM, new Page.GetByRoleOptions().setName("New habit"));
        // The browser's timezone is Prague (EndToEndTest), so this is the player's today.
        DayOfWeek today = LocalDate.now(ZoneId.of("Europe/Prague")).getDayOfWeek();
        String notToday = today == DayOfWeek.SATURDAY || today == DayOfWeek.SUNDAY ? "Weekdays" : "Weekend";

        newHabit.getByRole(AriaRole.TEXTBOX).fill("Stretch");
        button(newHabit, notToday).click();
        button(newHabit, "Add habit").click();

        Locator row = page.locator("#habits .row").filter(new Locator.FilterOptions().setHasText("Stretch"));
        assertThat(row.locator(".days")).hasText(notToday);
        assertThat(completeStretch(page)).hasCount(0);

        // Every day: on today's list at once, and no days shown on the row.
        button(row, "Edit Stretch").click();
        Locator edit = page.getByRole(AriaRole.FORM, new Page.GetByRoleOptions().setName("Edit Stretch"));
        button(edit, "Every day").click();
        button(edit, "Save").click();
        assertThat(completeStretch(page)).isVisible();
        assertThat(row.locator(".days")).hasCount(0);

        // No day ticked: the form says so and sends nothing.
        for (String day : DAY_NAMES) {
            newHabit.getByRole(AriaRole.CHECKBOX, new Locator.GetByRoleOptions().setName(day).setExact(true)).uncheck();
        }
        newHabit.getByRole(AriaRole.TEXTBOX).fill("Never");
        button(newHabit, "Add habit").click();
        assertThat(toast(page)).hasText("Pick at least one day.");
        assertThat(page.locator("#habits")).not().containsText("Never");
    }

    private static Locator button(Locator scope, String name) {
        return scope.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName(name).setExact(true));
    }

    private static Locator completeStretch(Page page) {
        return page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Complete Stretch"));
    }
}
