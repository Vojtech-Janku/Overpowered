package io.github.vojtechjanku.overpowered.e2e;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.concurrent.atomic.AtomicReference;
import java.util.regex.Pattern;

import com.microsoft.playwright.Dialog;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.AriaRole;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * A questline in the Dungeon: quests stacked under a goal, created there or moved in. No count
 * of done quests: the stack is the progress. The player finishes it by hand, by its deadline, or
 * answers for it once the deadline has passed.
 */
class QuestlineEndToEndTest extends EndToEndTest {

    @Autowired
    JdbcClient jdbc;

    private static final Pattern PROGRESS_COUNT = Pattern.compile("\\d+\\s*(/|of)\\s*\\d+");

    @Test
    void aQuestlineStacksItsQuestsAndIsFinishedByHand() {
        Page page = register(uniqueUsername("goal"), "Fighter");
        Locator questlineForm = page.getByRole(AriaRole.FORM, new Page.GetByRoleOptions().setName("Start a questline"));
        questlineForm.getByLabel("Start a questline").fill("Run a half marathon");
        questlineForm.getByLabel("Start a questline").press("Enter");
        Locator questline = page.locator("#questlines .questline")
                .filter(new Locator.FilterOptions().setHasText("Run a half marathon"));
        assertThat(questline).isVisible();
        // The form's deadline is a week ahead by default.
        assertThat(questline).containsText("7 days left");

        // Created under it, from the quest form.
        Locator questForm = page.getByRole(AriaRole.FORM, new Page.GetByRoleOptions().setName("New quest"));
        questForm.getByRole(AriaRole.COMBOBOX).selectOption(new com.microsoft.playwright.options.SelectOption()
                .setLabel("Run a half marathon"));
        questForm.getByLabel("New quest").fill("Buy running shoes");
        questForm.getByLabel("New quest").press("Enter");
        assertThat(questline.locator(".row").filter(new Locator.FilterOptions().setHasText("Buy running shoes")))
                .isVisible();

        // Created loose, then moved in.
        questForm.getByRole(AriaRole.COMBOBOX).selectOption(new com.microsoft.playwright.options.SelectOption()
                .setLabel("No questline"));
        questForm.getByLabel("New quest").fill("Book a physio");
        questForm.getByLabel("New quest").press("Enter");
        Locator loose = page.locator("#quests .row").filter(new Locator.FilterOptions().setHasText("Book a physio"));
        loose.getByRole(AriaRole.COMBOBOX, new Locator.GetByRoleOptions().setName("Move Book a physio"))
                .selectOption(new com.microsoft.playwright.options.SelectOption().setLabel("Run a half marathon"));
        assertThat(questline.locator(".row")).hasCount(2);
        assertThat(page.locator("#quests")).not().containsText("Book a physio");

        // The stack is the progress: no "1 of 2", and no Finish while a quest is open.
        assertThat(questline).not().containsText(PROGRESS_COUNT);
        assertThat(finish(questline)).hasCount(0);

        complete(page, questline, "Buy running shoes");
        assertThat(finish(questline)).hasCount(0);
        complete(page, questline, "Book a physio");
        assertThat(questline.locator(".row[data-status=DONE]")).hasCount(2);
        assertThat(questline).not().containsText(PROGRESS_COUNT);

        // Started and finished on the same day: it finishes, but pays no Aura.
        finish(questline).click();
        assertThat(toast(page)).hasText("Finished. A questline started today pays no Aura.");
        assertThat(page.locator("#questlines")).not().containsText("Run a half marathon");
        assertThat(page.locator("#quests")).not().containsText("Buy running shoes");
        assertThat(page.locator("#quests")).not().containsText("Book a physio");
    }

    /** A questline with quests holds work done toward a goal: dropping it asks first. An empty one doesn't. */
    @Test
    void droppingAQuestlineWithQuestsAsksFirst() {
        Page page = register(uniqueUsername("drop"), "Bard");
        startQuestline(page, "Write a novel");
        Locator questForm = page.getByRole(AriaRole.FORM, new Page.GetByRoleOptions().setName("New quest"));
        questForm.getByRole(AriaRole.COMBOBOX).selectOption(new com.microsoft.playwright.options.SelectOption()
                .setLabel("Write a novel"));
        questForm.getByLabel("New quest").fill("Outline the plot");
        questForm.getByLabel("New quest").press("Enter");
        Locator questlines = page.locator("#questlines");
        assertThat(questlines).containsText("Outline the plot");

        // Saying no keeps it.
        page.onceDialog(Dialog::dismiss);
        dropButton(page, "Write a novel").click();
        assertThat(questlines).containsText("Write a novel");

        AtomicReference<String> question = new AtomicReference<>();
        page.onceDialog((dialog) -> {
            question.set(dialog.message());
            dialog.accept();
        });
        dropButton(page, "Write a novel").click();
        assertThat(questlines).not().containsText("Write a novel");
        assertThat(page.locator("#quests")).containsText("Outline the plot");
        assertEquals("Drop \"Write a novel\"? Its open quests go back to your quest list, and what it earned "
                + "stays yours.", question.get());

        // Nothing in it: no question (an unanswered dialog would be dismissed and keep it).
        startQuestline(page, "Empty goal");
        dropButton(page, "Empty goal").click();
        assertThat(questlines).not().containsText("Empty goal");
    }

    /**
     * Once the deadline has passed, the card asks. "I made it" needs the quests ticked first;
     * "I didn't" fails it, costs Aura and sends its open quests back to the list.
     */
    @Test
    void anOverdueQuestlineAsksWhetherYouMadeIt() {
        String username = uniqueUsername("late");
        Page page = register(username, "Fighter");
        startQuestline(page, "Learn to juggle");
        Locator questForm = page.getByRole(AriaRole.FORM, new Page.GetByRoleOptions().setName("New quest"));
        questForm.getByRole(AriaRole.COMBOBOX).selectOption(new com.microsoft.playwright.options.SelectOption()
                .setLabel("Learn to juggle"));
        questForm.getByLabel("New quest").fill("Juggle three balls");
        questForm.getByLabel("New quest").press("Enter");
        assertThat(page.locator("#questlines")).containsText("Juggle three balls");

        // A week ahead by default: 8 days back is yesterday.
        jdbc.sql("""
                        UPDATE questline SET deadline = deadline - 8
                        WHERE title = 'Learn to juggle'
                          AND user_id = (SELECT id FROM app_user WHERE username = :username)
                        """)
                .param("username", username)
                .update();
        page.reload();

        Locator questline = page.locator("#questlines .questline")
                .filter(new Locator.FilterOptions().setHasText("Learn to juggle"));
        assertThat(questline).containsText("Did you make it by");
        assertThat(questline).containsText("counts as failed");
        assertThat(dropButton(page, "Learn to juggle")).hasCount(0);
        assertThat(page.getByRole(AriaRole.BUTTON,
                new Page.GetByRoleOptions().setName("I made it: Learn to juggle").setExact(true))).isDisabled();
        assertThat(questline).containsText("Tick its quests first.");

        page.getByRole(AriaRole.BUTTON,
                new Page.GetByRoleOptions().setName("I didn't make it: Learn to juggle").setExact(true)).click();
        assertThat(toast(page)).hasText("-10 Aura");
        assertThat(page.locator("#questlines")).not().containsText("Learn to juggle");
        assertThat(page.locator("#quests")).containsText("Juggle three balls");
    }

    /**
     * The deadline picker counts from the player's own day, not the device's: a player travelling
     * west of home would otherwise pick a "today" the server calls yesterday. Kiritimati (UTC+14)
     * and Pago Pago (UTC-11) are always on different days.
     */
    @Test
    void theDeadlinePickerCountsFromThePlayersOwnDay() {
        String username = uniqueUsername("zone");
        Page home = register(username, "Bard");
        jdbc.sql("UPDATE app_user SET timezone = 'Pacific/Kiritimati' WHERE username = :username")
                .param("username", username)
                .update();
        Page page = samePlayerIn(home, "Pacific/Pago_Pago");
        page.navigate(url("/"));

        LocalDate today = LocalDate.now(ZoneId.of("Pacific/Kiritimati"));
        Locator deadline = page.getByLabel("Deadline");
        assertThat(deadline).hasAttribute("min", today.toString());
        assertThat(deadline).hasValue(today.plusDays(7).toString());
        startQuestline(page, "Learn to whistle");
        assertThat(page.locator("#questlines")).containsText("7 days left");
    }

    private static void startQuestline(Page page, String title) {
        Locator form = page.getByRole(AriaRole.FORM, new Page.GetByRoleOptions().setName("Start a questline"));
        form.getByLabel("Start a questline").fill(title);
        form.getByLabel("Start a questline").press("Enter");
        assertThat(page.locator("#questlines")).containsText(title);
    }

    private static Locator dropButton(Page page, String title) {
        return page.getByRole(AriaRole.BUTTON,
                new Page.GetByRoleOptions().setName("Drop questline " + title).setExact(true));
    }

    private static void complete(Page page, Locator questline, String title) {
        questline.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Complete " + title)).click();
        assertThat(questline.locator(".row[data-status=DONE]").filter(new Locator.FilterOptions().setHasText(title)))
                .isVisible();
    }

    private static Locator finish(Locator questline) {
        return questline.getByRole(AriaRole.BUTTON,
                new Locator.GetByRoleOptions().setName(Pattern.compile("^Finish")));
    }
}
