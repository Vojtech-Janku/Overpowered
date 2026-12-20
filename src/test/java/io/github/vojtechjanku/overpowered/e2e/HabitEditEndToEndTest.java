package io.github.vojtechjanku.overpowered.e2e;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.concurrent.atomic.AtomicReference;

import com.microsoft.playwright.Dialog;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.AriaRole;

import org.junit.jupiter.api.Test;

/**
 * A habit is edited and deleted where it is listed: for an edit the row turns into the add form,
 * filled in; a delete asks first.
 */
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

    @Test
    void aHabitIsDeletedAfterAskingAndLeavesTodaysList() {
        Page page = register(uniqueUsername("delete"), "Bard");
        page.locator("#all-habits > summary").click();
        Locator habits = page.locator("#habits");

        // Saying no keeps it.
        page.onceDialog(Dialog::dismiss);
        deleteButton(page, "Write a poem").click();
        assertThat(habits).containsText("Write a poem");

        AtomicReference<String> question = new AtomicReference<>();
        page.onceDialog((dialog) -> {
            question.set(dialog.message());
            dialog.accept();
        });
        deleteButton(page, "Write a poem").click();

        assertThat(habits).not().containsText("Write a poem");
        assertThat(page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Complete Write a poem")))
                .hasCount(0);
        assertEquals("Delete \"Write a poem\"? What it already earned stays yours.", question.get());
        // Focus goes to the habit that took its place.
        assertThat(deleteButton(page, "Draw something")).isFocused();
    }

    private static Locator deleteButton(Page page, String habit) {
        return page.locator("#habits").getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Delete " + habit));
    }

    /** Escape in the stats box closes the box; the edit under it stays, with what was typed. */
    @Test
    void escapeInTheStatsBoxKeepsTheEdit() {
        Page page = register(uniqueUsername("editq"), "Bard");
        page.locator("#all-habits > summary").click();
        editButton(page, "Write a poem").click();
        Locator form = page.getByRole(AriaRole.FORM, new Page.GetByRoleOptions().setName("Edit Write a poem"));
        form.getByRole(AriaRole.TEXTBOX).fill("Write a sonnet");
        form.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("What the stats mean")).click();
        Locator box = page.getByRole(AriaRole.DIALOG, new Page.GetByRoleOptions().setName("What the stats mean"));
        assertThat(box).isVisible();

        page.keyboard().press("Escape");

        assertThat(box).isHidden();
        assertThat(form.getByRole(AriaRole.TEXTBOX)).hasValue("Write a sonnet");
    }

    private static Locator editButton(Page page, String habit) {
        return page.locator("#habits").getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Edit " + habit));
    }
}
