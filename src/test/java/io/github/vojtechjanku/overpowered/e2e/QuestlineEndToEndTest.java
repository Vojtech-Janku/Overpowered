package io.github.vojtechjanku.overpowered.e2e;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import java.util.regex.Pattern;

import com.microsoft.playwright.Dialog;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.assertions.LocatorAssertions;
import com.microsoft.playwright.options.AriaRole;
import com.microsoft.playwright.options.BoundingBox;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * A questline in the Dungeon: quests are cards, stacked under a goal by dragging them in. No count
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
        Locator questlineForm = openForm(page, "New questline");
        questlineForm.getByLabel("Start a questline").fill("Run a half marathon");
        questlineForm.getByLabel("Start a questline").press("Enter");
        Locator questline = page.locator("#questlines .questline")
                .filter(new Locator.FilterOptions().setHasText("Run a half marathon"));
        assertThat(questline).isVisible();
        // The form's deadline is a week ahead by default.
        assertThat(questline).containsText("7 days left");

        // A quest is created loose and dragged in: no questline to choose in the form, no menu on the card.
        assertThat(page.locator("#quest-form select, #quests select, #questlines select")).hasCount(0);
        newQuest(page, "Buy running shoes");
        newQuest(page, "Book a physio");
        dragInto(page, "Buy running shoes", "Run a half marathon");
        dragInto(page, "Book a physio", "Run a half marathon");
        assertThat(questline.locator(".row strong")).hasText(new String[] {"Buy running shoes", "Book a physio"});
        assertThat(page.locator("#quests")).not().containsText("Book a physio");

        // Dragged above the other card: the order changes, and it is still there after a reload.
        Locator shoes = questline.locator(".row").filter(new Locator.FilterOptions().setHasText("Buy running shoes"));
        questline.locator(".row").filter(new Locator.FilterOptions().setHasText("Book a physio"))
                .dragTo(shoes, new Locator.DragToOptions().setSourcePosition(60, 10).setTargetPosition(60, 3));
        saved(page);
        assertThat(questline.locator(".row strong")).hasText(new String[] {"Book a physio", "Buy running shoes"});
        page.reload();
        assertThat(questline.locator(".row strong")).hasText(new String[] {"Book a physio", "Buy running shoes"});

        // Dragged out to the quest list and back in.
        newQuest(page, "Stretch");
        questline.locator(".row").filter(new Locator.FilterOptions().setHasText("Buy running shoes"))
                .dragTo(page.locator("#quests .row").filter(new Locator.FilterOptions().setHasText("Stretch")),
                        new Locator.DragToOptions().setSourcePosition(60, 10).setTargetPosition(60, 3));
        saved(page);
        assertThat(page.locator("#quests .row strong")).hasText(new String[] {"Buy running shoes", "Stretch"});
        assertThat(questline.locator(".row")).hasCount(1);
        dragInto(page, "Buy running shoes", "Run a half marathon");
        assertThat(questline.locator(".row")).hasCount(2);
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Drop Stretch").setExact(true)).click();
        assertThat(page.locator("#quests")).not().containsText("Stretch");

        // The stack is the progress: no "1 of 2", and no Finish while a quest is open.
        assertThat(questline).not().containsText(PROGRESS_COUNT);
        assertThat(finish(questline)).hasCount(0);

        complete(page, questline, "Buy running shoes");
        assertThat(finish(questline)).hasCount(0);
        complete(page, questline, "Book a physio");
        assertThat(doneQuests(questline)).hasCount(2);
        assertThat(questline).not().containsText(PROGRESS_COUNT);

        // Started and finished on the same day: it finishes, but pays no Aura.
        finish(questline).click();
        assertThat(toast(page)).hasText("Finished. A questline started today pays no Aura.");
        assertThat(page.locator("#questlines")).not().containsText("Run a half marathon");
        assertThat(page.locator("#quests")).not().containsText("Buy running shoes");
        assertThat(page.locator("#quests")).not().containsText("Book a physio");
    }

    /**
     * A done quest gives its room to the open ones: a thin line under them, with nothing but its
     * name. The open ones are still dragged into an order, and a new one still goes in when
     * everything else is done.
     */
    @Test
    void aDoneQuestBecomesAThinLineUnderTheOpenOnes() {
        Page page = register(uniqueUsername("thin"), "Bard");
        startQuestline(page, "Play at the party");
        for (String title : List.of("Pick a song", "Learn the chords", "Play it for a friend")) {
            newQuest(page, title);
            dragInto(page, title, "Play at the party");
        }
        Locator questline = questline(page, "Play at the party");
        Locator open = questline.locator(".row strong");
        double card = questline.locator(".row").first().boundingBox().height;

        complete(page, questline, "Pick a song");
        assertThat(open).hasText(new String[] {"Learn the chords", "Play it for a friend"});
        assertThat(doneQuests(questline)).hasText(new String[] {"Pick a song"});
        BoundingBox line = doneQuests(questline).first().boundingBox();
        BoundingBox last = questline.locator(".row").last().boundingBox();
        assertTrue(line.height < card / 2, "a done quest takes " + line.height + " px, a card " + card);
        assertTrue(line.y > last.y + last.height, "a done quest is not under the open ones");

        // The open ones are put in order around it.
        questline.locator(".row").filter(new Locator.FilterOptions().setHasText("Play it for a friend"))
                .dragTo(questline.locator(".row").first(),
                        new Locator.DragToOptions().setSourcePosition(60, 10).setTargetPosition(60, 3));
        saved(page);
        page.reload();
        assertThat(open).hasText(new String[] {"Play it for a friend", "Learn the chords"});

        // Folded, the questline shows its head alone.
        foldButton(page, "Fold Play at the party").click();
        assertThat(doneQuests(questline).first()).isHidden();
        foldButton(page, "Unfold Play at the party").click();

        // With everything done there is no card left, and a new one still goes in.
        complete(page, questline, "Play it for a friend");
        complete(page, questline, "Learn the chords");
        assertThat(questline.locator(".row")).hasCount(0);
        newQuest(page, "Play one more");
        dragInto(page, "Play one more", "Play at the party");
        assertThat(open).hasText(new String[] {"Play one more"});
        assertThat(doneQuests(questline)).hasCount(3);
    }

    /** A questline with quests holds work done toward a goal: dropping it asks first. An empty one doesn't. */
    @Test
    void droppingAQuestlineWithQuestsAsksFirst() {
        Page page = register(uniqueUsername("drop"), "Bard");
        startQuestline(page, "Write a novel");
        newQuest(page, "Outline the plot");
        dragInto(page, "Outline the plot", "Write a novel");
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
        newQuest(page, "Juggle three balls");
        dragInto(page, "Juggle three balls", "Learn to juggle");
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
     * A questline folds to its head: the title, the time left, the actions and how many quests are
     * open in it. It stays folded through a reload and the redraws after a quest is done, takes a
     * card dropped on its head, and is forgotten once it is gone.
     */
    @Test
    void aQuestlineFoldsToItsHead() {
        Page page = register(uniqueUsername("fold"), "Bard");
        startQuestline(page, "Learn Spanish");
        startQuestline(page, "Run a marathon");
        newQuest(page, "Learn 20 words");
        newQuest(page, "Watch a film in Spanish");
        newQuest(page, "Buy shoes");
        dragInto(page, "Learn 20 words", "Learn Spanish");
        dragInto(page, "Buy shoes", "Run a marathon");
        Locator spanish = questline(page, "Learn Spanish");
        Locator marathon = questline(page, "Run a marathon");
        String spanishId = spanish.getAttribute("data-id");

        // Open by default.
        assertThat(foldButton(page, "Fold Learn Spanish")).hasAttribute("aria-expanded", "true");
        assertThat(spanish.getByText("Learn 20 words")).isVisible();
        assertThat(spanish).not().containsText("open quest", new LocatorAssertions.ContainsTextOptions().setUseInnerText(true));

        foldButton(page, "Fold Learn Spanish").click();
        Locator unfold = foldButton(page, "Unfold Learn Spanish");
        assertThat(unfold).hasAttribute("aria-expanded", "false");
        assertThat(spanish.getByText("Learn 20 words")).isHidden();
        assertThat(spanish).containsText("1 open quest");
        assertThat(spanish).containsText("7 days left");
        assertThat(dropButton(page, "Learn Spanish")).isVisible();
        assertThat(marathon.getByText("Buy shoes")).isVisible();

        // A card dropped on the folded head goes in.
        page.locator("#quests .row").filter(new Locator.FilterOptions().setHasText("Watch a film in Spanish"))
                .dragTo(spanish, new Locator.DragToOptions().setSourcePosition(60, 10));
        saved(page);
        assertThat(page.locator("#quests")).not().containsText("Watch a film in Spanish");
        assertThat(spanish).containsText("2 open quests");

        // Still folded after a reload, and after the lists are drawn again.
        page.reload();
        assertThat(unfold).hasAttribute("aria-expanded", "false");
        assertThat(spanish.getByText("Learn 20 words")).isHidden();
        complete(page, marathon, "Buy shoes");
        assertThat(spanish.getByText("Learn 20 words")).isHidden();
        assertThat(spanish).containsText("2 open quests");

        // A questline that is gone is forgotten.
        startQuestline(page, "Empty goal");
        foldButton(page, "Fold Empty goal").click();
        assertEquals(2, foldedIds(page).size());
        dropButton(page, "Empty goal").click();
        assertThat(page.locator("#questlines")).not().containsText("Empty goal");
        assertEquals(List.of(spanishId), foldedIds(page));

        // Unfolded from the keyboard: the quests are back, in the order they went in.
        unfold.press("Enter");
        assertThat(foldButton(page, "Fold Learn Spanish")).hasAttribute("aria-expanded", "true");
        assertThat(spanish.locator(".row strong")).hasText(new String[] {"Learn 20 words", "Watch a film in Spanish"});
        page.reload();
        assertThat(spanish.getByText("Learn 20 words")).isVisible();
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
        Locator deadline = openForm(page, "New questline").getByLabel("Deadline");
        assertThat(deadline).hasAttribute("min", today.toString());
        assertThat(deadline).hasValue(today.plusDays(7).toString());
        startQuestline(page, "Learn to whistle");
        assertThat(page.locator("#questlines")).containsText("7 days left");
    }

    private static void startQuestline(Page page, String title) {
        Locator form = openForm(page, "New questline");
        form.getByLabel("Start a questline").fill(title);
        form.getByLabel("Start a questline").press("Enter");
        assertThat(page.locator("#questlines")).containsText(title);
    }

    /** A new quest from the form: it lands on the quest list, outside any questline. */
    private static void newQuest(Page page, String title) {
        Locator form = openForm(page, "New quest");
        form.getByLabel("New quest").fill(title);
        form.getByLabel("New quest").press("Enter");
        assertThat(page.locator("#quests .row").filter(new Locator.FilterOptions().setHasText(title))).isVisible();
    }

    /**
     * Drags a card from the quest list to the bottom edge of a questline, under its cards: it
     * lands last in it. (A card goes before the first one whose middle is below the pointer.)
     */
    private static void dragInto(Page page, String quest, String questlineTitle) {
        Locator questline = page.locator("#questlines .questline")
                .filter(new Locator.FilterOptions().setHasText(questlineTitle));
        page.locator("#quests .row").filter(new Locator.FilterOptions().setHasText(quest))
                .dragTo(questline, new Locator.DragToOptions().setSourcePosition(60, 10)
                        .setTargetPosition(60, questline.boundingBox().height - 3));
        saved(page);
        assertThat(questline.locator(".row").filter(new Locator.FilterOptions().setHasText(quest))).isVisible();
    }

    /** Waits until a dropped card is saved and the lists are drawn again. */
    private static void saved(Page page) {
        assertThat(page.locator(".panel[aria-busy=true]")).hasCount(0);
    }

    private static Locator questline(Page page, String title) {
        return page.locator("#questlines .questline").filter(new Locator.FilterOptions().setHasText(title));
    }

    /** "Fold <title>" or "Unfold <title>". */
    private static Locator foldButton(Page page, String name) {
        return page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName(name).setExact(true));
    }

    /** The questlines folded on this device, as their ids. */
    @SuppressWarnings("unchecked")
    private static List<String> foldedIds(Page page) {
        return (List<String>) page.evaluate(
                "() => JSON.parse(localStorage.getItem('overpowered.foldedQuestlines') ?? '[]').map(String)");
    }

    private static Locator dropButton(Page page, String title) {
        return page.getByRole(AriaRole.BUTTON,
                new Page.GetByRoleOptions().setName("Drop questline " + title).setExact(true));
    }

    private static void complete(Page page, Locator questline, String title) {
        questline.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Complete " + title)).click();
        assertThat(doneQuests(questline).filter(new Locator.FilterOptions().setHasText(title))).isVisible();
    }

    /** What is done in the questline: a thin line each, under the cards of the open quests. */
    private static Locator doneQuests(Locator questline) {
        return questline.locator(".quests-done li");
    }

    private static Locator finish(Locator questline) {
        return questline.getByRole(AriaRole.BUTTON,
                new Locator.GetByRoleOptions().setName(Pattern.compile("^Finish")));
    }
}
