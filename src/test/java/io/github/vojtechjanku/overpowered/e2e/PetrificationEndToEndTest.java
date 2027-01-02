package io.github.vojtechjanku.overpowered.e2e;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.regex.Pattern;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.AriaRole;
import com.microsoft.playwright.options.BoundingBox;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * A break: through the door in the Monastery into the chamber, a day and a sentence, and the player
 * is a statue. The Dungeon greys and takes no click, the guild sees the statue, flexes and kudos go
 * on, and on waking the sentence is shown once.
 */
class PetrificationEndToEndTest extends EndToEndTest {

    private static final LocalDate TODAY = LocalDate.now(ZoneId.of("Europe/Prague"));

    @Autowired
    JdbcClient jdbc;

    @Test
    void aStatueRestsInAGreyDungeonAndWakesToItsOwnWords() {
        String username = uniqueUsername("statue");
        Page page = register(username, "Fighter");

        petrify(page, 3, "The cello concert.");

        // Back in the Monastery, and stone: the practices rest.
        assertThat(chamber(page)).isHidden();
        assertThat(page.locator("[data-stone]")).containsText("You are petrified until");
        assertThat(page.locator("#practice")).hasAttribute("inert", "");

        // The Dungeon is grey, and nothing in it can be clicked.
        goTo(page, "Dungeon");
        assertThat(page.locator("[data-stone]")).containsText("You are petrified until");
        assertThat(page.locator("#today button").first()).isVisible();
        for (String panel : new String[] {"[aria-labelledby=mission-title]", "[aria-labelledby=today-title]",
                "[aria-labelledby=quests-title]", "#all-habits"}) {
            assertThat(page.locator(panel)).hasAttribute("inert", "");
            assertThat(page.locator(panel)).hasCSS("filter", Pattern.compile("grayscale\\(1\\).*"));
        }
        // Neither a real click nor the keyboard reaches a habit.
        Locator habit = openHabits(page).first();
        habit.scrollIntoViewIfNeeded();
        BoundingBox box = habit.boundingBox();
        int before = openHabits(page).count();
        page.mouse().click(box.x + box.width / 2, box.y + box.height / 2);
        assertEquals(false, habit.evaluate("(button) => { button.focus(); return document.activeElement === button; }"));
        page.reload();
        assertThat(openHabits(page)).hasCount(before);

        // A day later than the last one: awake, everything back, and the sentence once.
        jdbc.sql("UPDATE petrification SET until_day = :yesterday, from_day = :before"
                        + " WHERE user_id = (SELECT id FROM app_user WHERE username = :username)")
                .param("yesterday", TODAY.minusDays(1)).param("before", TODAY.minusDays(3))
                .param("username", username).update();
        page.reload();
        assertThat(page.locator("[data-stone]")).containsText("The cello concert.");
        assertThat(openHabits(page).first()).isEnabled();
        assertThat(page.locator("[aria-labelledby=today-title]")).not().hasAttribute("inert", "");
        page.locator("[data-stone]").getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Close")).click();
        assertThat(page.locator("[data-stone]")).isHidden();
        page.reload();
        assertThat(openHabits(page).first()).isVisible();
        assertThat(page.locator("[data-stone]")).isHidden();

        // Fresh out of the stone: the chamber says when it is possible again.
        goTo(page, "Monastery");
        openDoor(page);
        assertThat(chamber(page)).containsText("You can turn to stone again from");
        assertThat(chamber(page).getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Petrify myself"))).hasCount(0);
        page.keyboard().press("Escape");
        assertThat(chamber(page)).isHidden();
    }

    @Test
    void theChamberOffersTwoWeeksAndLetsAStatueOutEarly() {
        Page page = register(uniqueUsername("early"), "Bard");
        goTo(page, "Monastery");
        openDoor(page);

        // The whole screen is the room, and its way out leaves everything as it was.
        assertEquals(page.viewportSize().width, chamber(page).boundingBox().width, 1);
        assertEquals(page.viewportSize().height, chamber(page).boundingBox().height, 1);
        // The old monk first, then what it does.
        assertThat(chamber(page)).containsText(Pattern.compile(
                "An old monk welcomes you into a dark chamber.*When you're petrified, you can't fall", Pattern.DOTALL));
        assertTrue((Boolean) chamber(page).locator("img").evaluate("async (img) => { await img.decode(); return img.naturalWidth > 0; }"));
        Locator until = chamber(page).getByLabel("Petrified until (that day included)");
        assertThat(until).hasAttribute("min", TODAY.toString());
        assertThat(until).hasAttribute("max", TODAY.plusDays(14).toString());
        chamber(page).getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Leave the chamber")).click();
        assertThat(chamber(page)).isHidden();
        assertThat(page.locator("[data-stone]")).isHidden();

        // A second window that was open before still looks awake: it is told why nothing happens.
        Page other = samePlayerIn(page, "Europe/Prague");
        other.navigate(url("/"));
        petrify(page, 7, "A week in the mountains.");
        openHabits(other).first().click();
        assertThat(toast(other)).hasText("You are petrified.");
        openDoor(page);
        assertThat(chamber(page)).containsText("You are petrified until");
        assertThat(chamber(page)).containsText("If you wake up now, today counts like any other day.");
        chamber(page).getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Wake up")).click();
        assertThat(chamber(page)).isHidden();
        assertThat(page.locator("#practice")).not().hasAttribute("inert", "");
        goTo(page, "Dungeon");
        assertThat(openHabits(page).first()).isEnabled();
    }

    @Test
    void theGuildSeesAStatueThatStillFlexes() {
        String username = uniqueUsername("rock");
        Page statue = register(username, "Fighter");
        String code = createGuild(statue, "Quarry");
        String friend = uniqueUsername("mate");
        Page page = register(friend, "Sorcerer");
        goTo(page, "Aura Farm");
        page.getByLabel("Invite code").fill(code);
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Join")).click();
        assertThat(page.locator(".members li")).hasCount(2);
        assertThat(page.locator(".members .stone")).hasCount(0);

        petrify(statue, 2, "Back to the forge.");
        goTo(statue, "Aura Farm");
        statue.locator("#silhouettes").getByRole(AriaRole.BUTTON).first().click();
        // Stone, without a flame, and the picture really loaded.
        Locator own = statue.locator("#avatar .avatar.stone");
        assertThat(own).isVisible();
        assertThat(own.locator(".fx, .glow")).hasCount(0);
        assertThat(statue.locator("#caption")).containsText("Petrified until");
        assertTrue((Boolean) own.locator("img").evaluate("async (img) => { await img.decode(); return img.naturalWidth > 0; }"));

        statue.locator("#flex-form input").fill("Still as a rock.");
        statue.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Flex")).click();
        assertThat(statue.locator("#feed")).containsText("Still as a rock.");

        page.reload();
        Locator member = page.locator(".members li").filter(new Locator.FilterOptions().setHasText(username));
        assertThat(member.locator(".avatar.stone")).isVisible();
        assertThat(member.locator(".member-state")).hasText("Petrified");
        assertThat(page.locator(".members .member-state")).hasCount(1);
        // Why, for whoever points at the statue. A phone has no pointer: a tap tells it.
        Locator reason = member.locator(".member-reason");
        page.mouse().move(0, 0);
        assertThat(reason).isHidden();
        member.hover();
        assertThat(reason).isVisible();
        assertThat(reason).hasText("Back to the forge.");
        assertThat(page.locator(".members .member-reason")).hasCount(1);
        member.getByRole(AriaRole.BUTTON).click();
        assertThat(page.locator(".member-box")).containsText("Petrified");
        assertThat(page.locator(".member-box")).containsText("Back to the forge.");
        // When it ends is the statue's own business.
        assertThat(page.locator(".member-box")).not().containsText("until");
        page.locator(".member-box").click();

        page.locator("#feed").getByRole(AriaRole.BUTTON).first().click();
        assertThat(page.locator("#feed .kudos")).hasAttribute("aria-pressed", "true");
    }

    @Test
    void theDoorIsAPictureThatLoads() {
        Page page = register(uniqueUsername("door"), "Bard");
        goTo(page, "Monastery");
        Locator picture = page.locator("#door image");
        assertThat(picture).hasCount(1);
        Object width = picture.evaluate("""
                async (picture) => {
                  const img = new Image();
                  img.src = picture.getAttribute("href");
                  await img.decode();
                  return img.naturalWidth;
                }""");
        assertEquals(532, width);
        // Its parts are drawn from that one picture, so an id that points nowhere would leave a hole.
        assertTrue((Boolean) page.evaluate("""
                () => [...document.querySelectorAll("#door use")]
                  .every((use) => document.querySelector(use.getAttribute("href")) !== null)"""));
    }

    /** Through the door, a day and a sentence, and out again as stone. */
    private static void petrify(Page page, int days, String words) {
        goTo(page, "Monastery");
        openDoor(page);
        chamber(page).getByLabel("Reason for petrification (your guild can see it)").fill(words);
        chamber(page).getByLabel("Petrified until (that day included)").fill(TODAY.plusDays(days).toString());
        chamber(page).getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Petrify myself")).click();
        assertThat(page.locator("[data-stone]")).isVisible();
    }

    private static void openDoor(Page page) {
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Petrification chamber")).click();
        assertThat(chamber(page)).isVisible();
    }

    private static Locator chamber(Page page) {
        return page.getByRole(AriaRole.DIALOG, new Page.GetByRoleOptions().setName("Petrification chamber"));
    }

    private static String createGuild(Page page, String name) {
        goTo(page, "Aura Farm");
        page.getByLabel("Guild name").fill(name);
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Create")).click();
        Locator code = page.locator("#guild-invite code");
        assertThat(code).not().isEmpty();
        return code.textContent();
    }
}
