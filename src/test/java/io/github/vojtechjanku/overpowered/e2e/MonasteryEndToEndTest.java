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
import com.microsoft.playwright.options.ReducedMotion;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * The Monastery: after a fall, a reflection wins some Aura back, or the player skips it
 * for nothing; without a fall, breathing and staring into a wall, of which the
 * first of the day brings a little Aura.
 */
class MonasteryEndToEndTest extends EndToEndTest {

    @Autowired
    JdbcClient jdbc;

    @Test
    void aReflectionAfterAFallWinsAuraBack() {
        String username = uniqueUsername("fallen");
        Page page = register(username, "Fighter");
        fellYesterday(username);
        page.reload();

        // The fall cost 5 Aura and the top bar marks the Monastery.
        assertThat(page.locator("[data-aura]")).hasText("-5");
        Locator monastery = page.getByRole(AriaRole.LINK, new Page.GetByRoleOptions().setName("Monastery, a fall to reflect on"));
        assertThat(monastery).isVisible();

        goTo(page, "Monastery");
        assertThat(page.locator("form.reflection")).containsText("The fall took 5 Aura. Finishing the reflection returns 3");
        // Two questions: what happened together with the lesson, and the goal.
        assertThat(page.locator("form.reflection textarea")).hasCount(2);
        page.getByLabel("What happened, and what do you take from it?")
                .fill("Worked late and went to bed without doing anything. Do the habits in the morning.");
        page.getByLabel("What is the goal you are trying to reach?").fill("To be strong enough for the mountains.");
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Finish the reflection")).click();

        assertThat(toast(page)).hasText("The reflection is written. +3 Aura");
        assertThat(page.locator("[data-aura]")).hasText("-2");
        assertThat(page.locator(".places .marker")).hasCount(0);
        assertThat(page.locator("#reflections")).containsText("Do the habits in the morning.");
        // With the fall atoned, the Monastery offers its quiet practices instead.
        assertThat(page.getByRole(AriaRole.HEADING, new Page.GetByRoleOptions().setName("Breathing"))).isVisible();

        // On the Aura Farm, once the avatar has a silhouette, the fall has left no mark on it.
        goTo(page, "Aura Farm");
        pickFirstSilhouette(page);
        assertNoMarkOfTheFall(page);
    }

    @Test
    void aReflectionCanBeSkippedForNoAura() {
        String username = uniqueUsername("skipper");
        Page page = register(username, "Bard");
        fellYesterday(username);
        page.navigate(url("/monastery.html"));

        assertThat(page.locator("form.reflection")).containsText("skipping it returns none.");
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Skip the reflection")).click();

        assertThat(toast(page)).hasText("Skipped.");
        assertThat(page.locator("[data-aura]")).hasText("-5");
        assertThat(page.locator(".places .marker")).hasCount(0);
        assertThat(page.locator("form.reflection")).hasCount(0);
        assertThat(page.getByRole(AriaRole.HEADING, new Page.GetByRoleOptions().setName("Breathing"))).isVisible();
        assertThat(page.locator("#reflections")).containsText("No reflections yet.");

        // A skipped fall leaves no mark on the avatar either.
        goTo(page, "Aura Farm");
        pickFirstSilhouette(page);
        assertNoMarkOfTheFall(page);
    }

    /**
     * The timers run on Playwright's fake clock: a minute and three minutes pass in an instant. The
     * first practice also charges the class skill (ClassSkillIntegrationTest checks the charge).
     */
    @Test
    void theFirstPracticeOfTheDayBringsAuraAndTheNextOneNothing() {
        Page page = register(uniqueUsername("calm"), "Sorcerer");
        page.clock().install();
        page.navigate(url("/monastery.html"));
        Locator breathing = page.locator("section").filter(new Locator.FilterOptions().setHasText("Breathing"));
        Locator wallPanel = page.locator("section").filter(new Locator.FilterOptions().setHasText("Stare into a wall"));
        Locator wall = page.getByRole(AriaRole.DIALOG, new Page.GetByRoleOptions().setName("Stare into a wall"));
        assertThat(breathing.locator(".practice-note"))
                .hasText("The first practice of the day brings +1 Aura and charges your class skill.");

        breathing.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Begin")).click();
        page.clock().runFor(1_000);
        assertThat(breathing).containsText("Breathe in");
        page.clock().runFor(60_000);
        assertThat(breathing.locator(".practice-note")).hasText("Finished. +1 Aura");

        // The wall covers the whole screen, not only the panel it was started from.
        wallPanel.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Begin")).click();
        assertThat(wall).isVisible();
        assertEquals(page.viewportSize().width, wall.boundingBox().width, 1);
        assertEquals(page.viewportSize().height, wall.boundingBox().height, 1);
        page.clock().runFor(3 * 60_000 + 1_000);
        assertThat(wall).isHidden();
        assertThat(wallPanel.locator(".practice-note")).hasText("Finished.");
    }

    /**
     * The circle's slow growing and shrinking is the exercise itself, so it moves even on a phone
     * set to reduce animations (Android's "Remove animations", the iPhone's "Reduce Motion").
     * Real time, not the fake clock: CSS transitions do not follow it.
     */
    @Test
    void theBreathingCircleMovesEvenWhenThePhoneAsksForLessMotion() {
        Page page = register(uniqueUsername("still"), "Bard");
        page.emulateMedia(new Page.EmulateMediaOptions().setReducedMotion(ReducedMotion.REDUCE));
        page.navigate(url("/monastery.html"));
        Locator breathing = page.locator("section").filter(new Locator.FilterOptions().setHasText("Breathing"));
        Locator circle = breathing.locator(".breath-circle");

        double resting = circle.boundingBox().width;
        breathing.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Begin")).click();
        page.waitForTimeout(3_500);
        double breathedIn = circle.boundingBox().width;
        assertTrue(breathedIn > resting * 1.6, "the circle grew from " + resting + " to only " + breathedIn);
    }

    /**
     * Staring into a wall: always three minutes, a blank wall with no clock, and no way out
     * until the time is up, by button, Escape or Tab to the page beneath.
     */
    @Test
    void theWallTakesThreeMinutesAndCannotBeLeft() {
        Page page = register(uniqueUsername("wall"), "Fighter");
        page.clock().install();
        page.navigate(url("/monastery.html"));
        Locator wallPanel = page.locator("section").filter(new Locator.FilterOptions().setHasText("Stare into a wall"));
        Locator wall = page.getByRole(AriaRole.DIALOG, new Page.GetByRoleOptions().setName("Stare into a wall"));

        assertThat(wallPanel).containsText("Three minutes. Find an actual wall and stare into it. "
                + "Let yourself be bored - that is where new ideas come from.");
        // One length, so there is nothing to choose.
        assertThat(wallPanel.getByRole(AriaRole.RADIO)).hasCount(0);

        wallPanel.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Begin")).click();
        assertThat(wall).isVisible();
        assertThat(wall.getByRole(AriaRole.BUTTON)).hasCount(0);
        assertThat(wall.locator("[role=timer]")).hasCount(0);

        page.keyboard().press("Escape");
        assertThat(wall).isVisible();
        for (int i = 0; i < 5; i++) {
            page.keyboard().press("Tab");
            assertTrue((Boolean) page.evaluate("!document.activeElement || document.activeElement === document.body"
                    + " || document.querySelector('.wall').contains(document.activeElement)"));
        }

        page.clock().runFor(3 * 60_000 - 2_000);
        assertThat(wall).isVisible();
        page.clock().runFor(3_000);
        assertThat(wall).isHidden();
        assertThat(wallPanel.locator(".practice-note")).hasText("Finished. +1 Aura");
    }

    /** A preference, off for a new player. Counted in tones: what the page asks the browser to sound. */
    @Test
    void aBellEndsTheWallForAPlayerWhoWantsOne() {
        Page page = register(uniqueUsername("bell"), "Bard");
        page.addInitScript("""
                window.tones = 0;
                const start = OscillatorNode.prototype.start;
                OscillatorNode.prototype.start = function (...args) { window.tones++; return start.apply(this, args); };
                """);
        page.clock().install();
        page.navigate(url("/monastery.html"));
        stareIntoTheWall(page);
        assertEquals(0, page.evaluate("tones"));

        // Turning it on lets it be heard, and turning it off doesn't.
        page.navigate(url("/account.html"));
        Locator bell = page.getByRole(AriaRole.SWITCH, new Page.GetByRoleOptions().setName("Bell at the wall"));
        assertThat(bell).not().isChecked();
        bell.click();
        page.waitForFunction("tones > 0");
        int once = (Integer) page.evaluate("tones");
        page.reload();
        assertThat(bell).isChecked();

        page.navigate(url("/monastery.html"));
        stareIntoTheWall(page);
        page.waitForFunction("tones > 0");
        assertEquals(once, page.evaluate("tones"));

        page.navigate(url("/account.html"));
        assertThat(bell).isChecked();
        bell.click();
        assertThat(bell).isEnabled();
        assertEquals(0, page.evaluate("tones"));
        page.reload();
        assertThat(bell).not().isChecked();
    }

    /** From Begin to the end of the three minutes. Nothing sounds on the way. */
    private static void stareIntoTheWall(Page page) {
        Locator wallPanel = page.locator("section").filter(new Locator.FilterOptions().setHasText("Stare into a wall"));
        wallPanel.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Begin")).click();
        page.clock().runFor(3 * 60_000 - 2_000);
        assertEquals(0, page.evaluate("tones"));
        page.clock().runFor(3_000);
        assertThat(wallPanel.locator(".practice-note")).containsText("Finished.");
    }

    /** A fall is a MISSED_DAY Aura event for that day, as the daily reset writes it. */
    private void fellYesterday(String username) {
        LocalDate yesterday = LocalDate.now(ZoneId.of("Europe/Prague")).minusDays(1);
        jdbc.sql("""
                INSERT INTO xp_event (user_id, stat, amount, source, period_start, created_at)
                SELECT id, 'AURA', -5, 'MISSED_DAY', :day, now() FROM app_user WHERE username = :username
                """)
                .param("day", yesterday)
                .param("username", username)
                .update();
    }

    /** A new player's avatar appears once a silhouette is picked, on the first Aura Farm visit. */
    private static void pickFirstSilhouette(Page page) {
        page.locator("#silhouettes").getByRole(AriaRole.BUTTON).first().click();
        assertThat(page.locator(".avatar")).isVisible();
    }

    /** Neither the picture, the line below it nor its spoken name shows the fall. */
    private static void assertNoMarkOfTheFall(Page page) {
        assertThat(page.locator(".avatar .crack")).hasCount(0);
        assertThat(page.locator("#caption")).not().containsText("crack");
        assertThat(page.locator(".avatar")).not().hasAttribute("aria-label", Pattern.compile("crack"));
    }
}
