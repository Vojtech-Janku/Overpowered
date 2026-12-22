package io.github.vojtechjanku.overpowered.e2e;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.util.List;

import com.jayway.jsonpath.JsonPath;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.AriaRole;
import com.microsoft.playwright.options.BoundingBox;

import org.junit.jupiter.api.Test;

/**
 * A quest in the Dungeon: created in one line, completed with one tap, paid as the reward
 * says. And story 1 in the browser: a completion whose answer is lost counts once.
 */
class QuestEndToEndTest extends EndToEndTest {

    @Test
    void aQuestIsCreatedInOneLineAndPaysItsStats() {
        Page page = register(uniqueUsername("quest"), "Fighter");
        Locator form = page.getByRole(AriaRole.FORM, new Page.GetByRoleOptions().setName("New quest"));

        // The class's main stat is already ticked; a second stat and a difficulty are one tap each.
        assertThat(form.getByRole(AriaRole.CHECKBOX, new Locator.GetByRoleOptions().setName("STR"))).isChecked();
        form.getByRole(AriaRole.RADIO, new Locator.GetByRoleOptions().setName("Hard")).check();
        form.getByRole(AriaRole.CHECKBOX, new Locator.GetByRoleOptions().setName("TEN")).check();
        form.getByLabel("New quest").fill("Write the cover letter");
        form.getByLabel("New quest").press("Enter");

        Locator quest = page.locator("#quests .row").filter(new Locator.FilterOptions().setHasText("Write the cover letter"));
        assertThat(quest).containsText("Hard");
        assertThat(form.getByLabel("New quest")).isEmpty();

        quest.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Complete Write the cover letter")).click();

        // HARD is 50 XP, split evenly over the two stats; 20 gold, and no Dexterity bonus yet.
        // No guild, so no damage.
        assertThat(toast(page)).hasText("+25 STR +25 TEN · +20 gold");
        assertThat(quest).hasAttribute("data-status", "DONE");
        assertThat(page.locator("[data-gold]")).hasText("20");

        // The stats on the Aura Farm moved by exactly that. Level 1 takes 60 XP.
        goTo(page, "Aura Farm");
        assertThat(page.locator(".stat[data-stat=STR]")).containsText("25 / 60 XP");
        assertThat(page.locator(".stat[data-stat=TEN]")).containsText("25 / 60 XP");
        assertThat(page.locator(".stat[data-stat=INT]")).containsText("0 / 60 XP");
    }

    /** The quests come first in their panel; the forms that start new ones sit under them. */
    @Test
    void theFormsSitUnderTheQuests() {
        Page page = register(uniqueUsername("order"), "Fighter");
        Locator form = page.getByRole(AriaRole.FORM, new Page.GetByRoleOptions().setName("New quest"));
        form.getByLabel("New quest").fill("Tune the cello");
        form.getByLabel("New quest").press("Enter");
        assertThat(page.locator("#quests .row")).hasCount(1);

        // In the order they are on the page.
        Object order = page.locator("section:has(#quests)")
                .locator("#questlines, #quests, #quest-form, #questline-form")
                .evaluateAll("nodes => nodes.map((node) => node.id)");
        assertThat(order).isEqualTo(List.of("questlines", "quests", "quest-form", "questline-form"));
    }

    /**
     * Add sits on the title's line, at its right, in the new-quest and new-habit forms alike: on a
     * desktop's half-width column and on a phone, it never drops to a line of its own.
     */
    @Test
    void addSitsBesideTheTitle() {
        Page page = register(uniqueUsername("oneline"), "Fighter");
        page.locator("#all-habits > summary").click();
        for (int width : new int[] {1280, 420, 360}) {
            page.setViewportSize(width, 900);
            for (String kind : List.of("quest", "habit")) {
                Locator form = page.getByRole(AriaRole.FORM, new Page.GetByRoleOptions().setName("New " + kind));
                BoundingBox title = form.getByLabel("New " + kind).boundingBox();
                BoundingBox add = form.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Add " + kind))
                        .boundingBox();
                String where = "the " + kind + " form at " + width + " px";
                assertThat(add.y + add.height / 2).as(where).isCloseTo(title.y + title.height / 2, within(2.0));
                assertThat(add.x).as(where).isGreaterThan(title.x + title.width);
            }
        }
    }

    /** Nothing pops up over a stat; the "?" by the stat picker shows all five at once. */
    @Test
    void theStatsAreExplainedBehindAQuestionMark() {
        Page page = register(uniqueUsername("stat"), "Fighter");
        Locator form = page.getByRole(AriaRole.FORM, new Page.GetByRoleOptions().setName("New quest"));
        form.getByLabel("New quest").fill("Lift the couch");
        form.getByLabel("New quest").press("Enter");
        Locator chip = page.locator("#quests .row").filter(new Locator.FilterOptions().setHasText("Lift the couch"))
                .locator(".chip");
        Locator tooltip = page.getByRole(AriaRole.TOOLTIP);
        chip.hover();
        assertThat(tooltip).hasCount(0);
        chip.click();
        assertThat(tooltip).hasCount(0);

        Locator help = form.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("What the stats mean"));
        Locator box = page.getByRole(AriaRole.DIALOG, new Page.GetByRoleOptions().setName("What the stats mean"));
        help.click();
        assertThat(box).isVisible();
        for (String name : List.of("Strength", "Intelligence", "Charisma", "Dexterity", "Tenacity")) {
            assertThat(box).containsText(name);
        }
        assertThat(box).containsText("Physical strength and body ability");

        // Escape puts it away, and so does a tap anywhere else.
        page.keyboard().press("Escape");
        assertThat(box).isHidden();
        help.click();
        assertThat(box).isVisible();
        page.mouse().click(5, 400);
        assertThat(box).isHidden();
    }

    /** The tap that puts the box away does only that: the link under it is not followed. */
    @Test
    void tappingOutsideTheStatsBoxOnlyClosesIt() {
        Page page = register(uniqueUsername("tap"), "Fighter");
        Locator box = page.getByRole(AriaRole.DIALOG, new Page.GetByRoleOptions().setName("What the stats mean"));
        page.getByRole(AriaRole.FORM, new Page.GetByRoleOptions().setName("New quest"))
                .getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("What the stats mean")).click();
        assertThat(box).isVisible();

        // The top bar stays at the top of the window, outside the box.
        var link = page.getByRole(AriaRole.NAVIGATION, new Page.GetByRoleOptions().setName("Places"))
                .getByRole(AriaRole.LINK, new Locator.GetByRoleOptions().setName("Aura Farm"))
                .boundingBox();
        page.mouse().click(link.x + link.width / 2, link.y + link.height / 2);

        assertThat(box).isHidden();
        assertThat(page).hasURL(url("/"));
    }

    /**
     * The quest form's "?" and the habit form's open the one box, and on a phone it fits the
     * screen: upright, and on its side, where it is too tall and scrolls instead.
     */
    @Test
    void theStatsBoxFitsAPhoneAndBothQuestionMarksOpenIt() {
        Page page = register(uniqueUsername("phone"), "Fighter");
        page.setViewportSize(375, 800);
        Locator box = page.getByRole(AriaRole.DIALOG, new Page.GetByRoleOptions().setName("What the stats mean"));
        page.getByRole(AriaRole.FORM, new Page.GetByRoleOptions().setName("New quest"))
                .getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("What the stats mean")).click();
        assertThat(box).isVisible();
        page.keyboard().press("Escape");
        assertThat(box).isHidden();

        page.locator("#all-habits > summary").click();
        page.getByRole(AriaRole.FORM, new Page.GetByRoleOptions().setName("New habit"))
                .getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("What the stats mean")).click();
        assertThat(box).isVisible();
        assertThat(page.locator(".stat-help")).hasCount(1);
        var bounds = box.boundingBox();
        assertThat(bounds.x).isGreaterThanOrEqualTo(0);
        assertThat(bounds.x + bounds.width).isLessThanOrEqualTo(375);
        assertThat(((Number) page.evaluate("document.documentElement.scrollWidth")).intValue()).isLessThanOrEqualTo(375);

        page.setViewportSize(568, 320);
        var side = box.boundingBox();
        assertThat(side.y).isGreaterThanOrEqualTo(0);
        assertThat(side.y + side.height).isLessThanOrEqualTo(320);
        assertThat((Boolean) box.evaluate("box => box.scrollHeight > box.clientHeight")).isTrue();
    }

    /** The server completed the quest but its answer got lost; the player taps Done again. */
    @Test
    void aCompletionWhoseAnswerWasLostCountsOnce() {
        Page page = register(uniqueUsername("retry"), "Fighter");
        Locator form = page.getByRole(AriaRole.FORM, new Page.GetByRoleOptions().setName("New quest"));
        form.getByLabel("New quest").fill("Book the dentist");
        form.getByLabel("New quest").press("Enter");
        Locator done = page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Complete Book the dentist"));

        page.route("**/api/me/quests/*/complete", route -> {
            route.fetch(); // the server gets the request and completes the quest...
            route.abort(); // ...but the page never sees the answer
        }, new Page.RouteOptions().setTimes(1));
        done.click();
        assertThat(toast(page)).hasText("Connection lost. Try again.");

        // The retry gets the stored reward back, and nothing is paid twice.
        done.click();
        assertThat(toast(page)).hasText("+10 STR · +5 gold");
        String status = page.request().get(url("/api/me/status")).text();
        assertThat((Integer) JsonPath.read(status, "$.gold")).isEqualTo(5);
        List<Integer> strengthXp = JsonPath.read(status, "$.stats[?(@.code == 'STR')].totalXp");
        assertThat(strengthXp).containsExactly(10);
    }
}
