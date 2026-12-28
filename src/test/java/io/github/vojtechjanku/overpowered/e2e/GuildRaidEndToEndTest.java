package io.github.vojtechjanku.overpowered.e2e;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.regex.Pattern;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.AriaRole;

import org.junit.jupiter.api.Test;

/**
 * Playing together, end to end: two players form a guild in the Aura Farm with an invite
 * code, one completes a habit in the Dungeon, and the other sees that hit on the guild's boss
 * of the week and both of them on the member list.
 *
 * <p>Two players need two {@code BrowserContext}s: each has its own cookies, so its own
 * session. Two pages of one context would be one player in two tabs.
 */
class GuildRaidEndToEndTest extends EndToEndTest {

    @Test
    void aHabitCompletedByOneMemberHitsTheBossTheOtherMemberSees() {
        String aliceName = uniqueUsername("alice");
        String bobName = uniqueUsername("bob");
        Page alice = register(aliceName, "Fighter");
        Page bob = register(bobName, "Bard");

        // No guild, no boss: the Dungeon points to the Aura Farm.
        assertThat(alice.locator("#raid")).containsText("Bosses are fought by a guild.");

        // Alice founds the guild and reads its invite code off the page.
        Page.GetByRoleOptions create = new Page.GetByRoleOptions().setName("Create");
        goTo(alice, "Aura Farm");
        alice.getByLabel("Guild name").fill("Night Watch");
        alice.getByRole(AriaRole.BUTTON, create).click();
        Locator inviteCode = alice.locator(".invite code");
        assertThat(inviteCode).hasText(Pattern.compile("^\\w{8}$"));
        String code = inviteCode.textContent();

        // Bob joins with it.
        goTo(bob, "Aura Farm");
        bob.getByLabel("Invite code").fill(code);
        bob.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Join")).click();
        assertThat(bob.locator(".guild-name")).hasText("Night Watch");

        // Bob completes a habit in the Dungeon: that activity's XP is the damage.
        goTo(bob, "Dungeon");
        String habit = bob.locator("#today strong").first().textContent();
        openHabits(bob).first().click();
        assertThat(toast(bob)).containsText(Pattern.compile("\\d+ damage"));

        // Alice opens the Dungeon: Bob's hit is there and the boss is below full HP.
        goTo(alice, "Dungeon");
        assertThat(alice.locator(".boss-name")).not().isEmpty();
        Locator hits = alice.locator(".hits .row").filter(new Locator.FilterOptions().setHasText(bobName));
        assertThat(hits).hasCount(1);
        // What Bob did is between him and the boss: he sees it on his hit, Alice doesn't on hers.
        assertThat(hits.locator(".hit-title")).hasCount(0);
        assertThat(alice.locator("#raid")).not().containsText(habit);
        assertThat(bob.locator(".hits .row .hit-title")).hasText(habit);
        Locator hpBar = alice.locator("progress.hp");
        double max = Double.parseDouble(hpBar.getAttribute("max"));
        double left = ((Number) hpBar.evaluate("bar => bar.value")).doubleValue();
        assertThat(left).isLessThan(max);

        // And the guild's member list in the Aura Farm has both of them with their Aura, unranked.
        goTo(alice, "Aura Farm");
        Locator members = alice.locator(".members li");
        assertThat(members).hasCount(2);
        assertThat(members.filter(new Locator.FilterOptions().setHasText(aliceName))).hasCount(1);
        assertThat(members.filter(new Locator.FilterOptions().setHasText(bobName))).hasCount(1);
        assertThat(members.locator(".member-aura")).hasText(new String[] {"0 Aura", "0 Aura"});
        assertThat(alice.locator(".board")).hasCount(0);
    }

    /**
     * navigator.clipboard exists only over HTTPS or on localhost, so a phone opening
     * http://192.168.x.x:8080 doesn't have it. Removed here, because the test runs on localhost.
     */
    @Test
    void theInviteCodeCanBeCopiedWithoutTheClipboardApi() {
        Page page = register(uniqueUsername("copy"), "Fighter");
        page.addInitScript("Object.defineProperty(navigator, 'clipboard', { value: undefined })");
        page.navigate(url("/aura-farm.html"));
        page.getByLabel("Guild name").fill("Copycats");
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Create")).click();
        String code = page.locator(".invite code").textContent();

        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Copy").setExact(true)).click();

        assertThat(toast(page)).hasText("Copied.");
        // Paste it somewhere: the only way to see what really is on the clipboard.
        page.evaluate("() => { const box = document.createElement('input'); box.id = 'paste';"
                + " document.body.append(box); box.focus(); }");
        page.keyboard().press("ControlOrMeta+V");
        assertThat(page.locator("#paste")).hasValue(code);
    }
}
