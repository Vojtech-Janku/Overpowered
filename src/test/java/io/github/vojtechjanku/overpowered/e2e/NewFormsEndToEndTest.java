package io.github.vojtechjanku.overpowered.e2e;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.ZoneId;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.AriaRole;

import org.junit.jupiter.api.Test;

/**
 * The Dungeon's forms wait behind + Habit, + Quest and + Questline: closed on every visit, opened
 * by their own button and closed by it or by Escape, and none of them minds the others.
 */
class NewFormsEndToEndTest extends EndToEndTest {

    @Test
    void eachButtonOpensAndClosesItsOwnForm() {
        Page page = register(uniqueUsername("tidy"), "Fighter");
        for (String name : new String[] {"New habit", "New quest", "New questline"}) {
            assertThat(form(page, name)).isHidden();
            assertThat(button(page, name)).hasAttribute("aria-expanded", "false");
        }

        // Open and ready to type.
        button(page, "New quest").click();
        assertThat(form(page, "New quest")).isVisible();
        assertThat(button(page, "New quest")).hasAttribute("aria-expanded", "true");
        assertThat(title(page, "New quest")).isFocused();
        assertThat(form(page, "New questline")).isHidden();
        title(page, "New quest").fill("Tune the ce");

        // Another form opens beside it, and the first one stays.
        button(page, "New questline").click();
        assertThat(title(page, "New questline")).isFocused();
        assertThat(form(page, "New quest")).isVisible();

        // Closed by its button, it keeps what was typed.
        button(page, "New quest").click();
        assertThat(form(page, "New quest")).isHidden();
        assertThat(form(page, "New questline")).isVisible();
        button(page, "New quest").click();
        assertThat(title(page, "New quest")).hasValue("Tune the ce");

        page.keyboard().press("Escape");
        assertThat(form(page, "New quest")).isHidden();
        assertThat(button(page, "New quest")).isFocused();
        assertThat(form(page, "New questline")).isVisible();

        page.reload();
        assertThat(openHabits(page).first()).isVisible();
        assertThat(form(page, "New questline")).isHidden();
    }

    /** Quests often come several at a time, questlines don't. */
    @Test
    void theQuestFormStaysForTheNextOneAndTheQuestlineFormCloses() {
        Page page = register(uniqueUsername("several"), "Fighter");
        button(page, "New quest").click();
        for (String quest : new String[] {"Tune the cello", "Buy new strings"}) {
            page.keyboard().type(quest);
            page.keyboard().press("Enter");
            assertThat(page.locator("#quests")).containsText(quest);
            assertThat(title(page, "New quest")).isEmpty();
            assertThat(title(page, "New quest")).isFocused();
        }

        button(page, "New questline").click();
        page.route("**/api/me/questlines", route -> route.abort(), new Page.RouteOptions().setTimes(1));
        title(page, "New questline").fill("Play in the park");
        title(page, "New questline").press("Enter");
        // Not saved: it stays open, with the title in it.
        assertThat(toast(page)).hasText("Connection lost. Try again.");
        assertThat(title(page, "New questline")).hasValue("Play in the park");

        title(page, "New questline").press("Enter");
        assertThat(page.locator("#questlines")).containsText("Play in the park");
        assertThat(form(page, "New questline")).isHidden();
        assertThat(button(page, "New questline")).isFocused();
        button(page, "New questline").click();
        assertThat(title(page, "New questline")).isEmpty();
    }

    /** + Habit sits under today's habits; a new habit that isn't due today says where it went. */
    @Test
    void aHabitIsAddedUnderTodaysHabits() {
        Page page = register(uniqueUsername("under"), "Bard");
        assertThat(page.locator("section:has(#today)")
                .getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("New habit"))).isVisible();
        button(page, "New habit").click();
        title(page, "New habit").fill("Stretch");
        title(page, "New habit").press("Enter");
        assertThat(page.locator("#today")).containsText("Stretch");
        assertThat(toast(page)).hasCount(0);
        assertThat(title(page, "New habit")).isFocused();

        DayOfWeek today = LocalDate.now(ZoneId.of("Europe/Prague")).getDayOfWeek();
        String notToday = today == DayOfWeek.SATURDAY || today == DayOfWeek.SUNDAY ? "Weekdays" : "Weekend";
        title(page, "New habit").fill("Visit grandma");
        form(page, "New habit").getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName(notToday)).click();
        title(page, "New habit").press("Enter");
        assertThat(toast(page)).hasText("Added. It will show here on its days.");
        assertThat(page.locator("#today")).not().containsText("Visit grandma");
        page.locator("#all-habits > summary").click();
        assertThat(page.locator("#habits")).containsText("Visit grandma");
    }

    private static Locator button(Page page, String name) {
        return page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName(name).setExact(true));
    }

    /** By its label, not its role: a hidden form has none. */
    private static Locator form(Page page, String name) {
        return page.locator("form[aria-label='" + name + "']");
    }

    private static Locator title(Page page, String name) {
        return form(page, name).locator("[name=title]");
    }
}
