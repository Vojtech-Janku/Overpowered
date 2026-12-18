package io.github.vojtechjanku.overpowered.e2e;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import com.jayway.jsonpath.JsonPath;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.AriaRole;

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

    /** The server completed the quest but its answer got lost; the player taps Done again. */
    /** What a stat stands for is not on the page until the stat is hovered or tapped. */
    @Test
    void aStatExplainsItselfWhenHoveredOrTapped() {
        Page page = register(uniqueUsername("stat"), "Fighter");
        Locator form = page.getByRole(AriaRole.FORM, new Page.GetByRoleOptions().setName("New quest"));
        form.getByLabel("New quest").fill("Lift the couch");
        form.getByLabel("New quest").press("Enter");
        Locator chip = page.locator("#quests .row").filter(new Locator.FilterOptions().setHasText("Lift the couch"))
                .locator(".chip");
        Locator bubble = page.getByRole(AriaRole.TOOLTIP);
        assertThat(bubble).hasCount(0);

        chip.hover();
        assertThat(bubble).containsText("Strength");
        assertThat(bubble).containsText("Physical strength and body ability");
        page.mouse().move(2, 2);
        assertThat(bubble).isHidden();

        // A tap shows it too, and a tap elsewhere puts it away. A toggle in the form explains its stat as well.
        chip.click();
        assertThat(bubble).isVisible();
        page.locator("h1").click();
        assertThat(bubble).isHidden();
        form.locator("label[data-stat='TEN']").hover();
        assertThat(bubble).containsText("Tenacity");
    }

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
