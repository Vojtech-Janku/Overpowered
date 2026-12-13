package io.github.vojtechjanku.overpowered.e2e;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.AriaRole;

import org.junit.jupiter.api.Test;

/** A habit is edited where it is listed: the row turns into the add form, filled in. */
class HabitEditEndToEndTest extends EndToEndTest {

    @Test
    void aHabitIsEditedInPlaceAndTodaysListFollows() {
        Page page = register(uniqueUsername("edit"), "Bard");
        page.locator("#all-habits > summary").click();
        Locator habits = page.locator("#habits");
        Locator form = page.getByRole(AriaRole.FORM, new Page.GetByRoleOptions().setName("Edit Write a poem"));
        Locator title = form.getByRole(AriaRole.TEXTBOX);

        // Escape leaves the habit as it was.
        editButton(page, "Write a poem").click();
        assertThat(title).hasValue("Write a poem");
        assertThat(title).isFocused();
        title.fill("Something else");
        title.press("Escape");
        assertThat(form).hasCount(0);
        assertThat(editButton(page, "Write a poem")).isFocused();

        editButton(page, "Write a poem").click();
        title.fill("Write a sonnet");
        form.getByRole(AriaRole.RADIO, new Locator.GetByRoleOptions().setName("Hard")).check();
        form.getByRole(AriaRole.CHECKBOX, new Locator.GetByRoleOptions().setName("TEN")).check();
        form.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Save")).click();

        assertThat(form).hasCount(0);
        Locator row = habits.locator(".row").filter(new Locator.FilterOptions().setHasText("Write a sonnet"));
        assertThat(row.locator(".tag")).hasText("Hard");
        assertThat(row.locator(".chip[data-stat='TEN']")).isVisible();
        assertThat(habits).not().containsText("Write a poem");
        // Today's list shows the habit as it is now.
        assertThat(page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Complete Write a sonnet")))
                .isVisible();

        // A title another habit has is refused, and the form keeps what was typed.
        editButton(page, "Draw something").click();
        Locator other = page.getByRole(AriaRole.FORM, new Page.GetByRoleOptions().setName("Edit Draw something"));
        other.getByRole(AriaRole.TEXTBOX).fill("Write a sonnet");
        other.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Save")).click();
        assertThat(toast(page)).hasText("You already have a habit with that name.");
        assertThat(other.getByRole(AriaRole.TEXTBOX)).hasValue("Write a sonnet");
    }

    private static Locator editButton(Page page, String habit) {
        return page.locator("#habits").getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Edit " + habit));
    }
}
