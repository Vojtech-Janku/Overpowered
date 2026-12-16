package io.github.vojtechjanku.overpowered.e2e;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

import java.util.regex.Pattern;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.AriaRole;

import org.junit.jupiter.api.Test;

/**
 * A questline in the Dungeon: quests stacked under a goal, created there or moved in. No count
 * of done quests: the stack is the progress. The player finishes it by hand.
 */
class QuestlineEndToEndTest extends EndToEndTest {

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

        finish(questline).click();
        assertThat(toast(page)).hasText("+10 Aura");
        assertThat(page.locator("#questlines")).not().containsText("Run a half marathon");
        assertThat(page.locator("#quests")).not().containsText("Buy running shoes");
        assertThat(page.locator("#quests")).not().containsText("Book a physio");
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
