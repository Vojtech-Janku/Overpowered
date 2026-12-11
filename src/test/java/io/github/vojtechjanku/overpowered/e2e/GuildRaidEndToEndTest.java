package io.github.vojtechjanku.overpowered.e2e;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.regex.Pattern;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.AriaRole;

import org.junit.jupiter.api.Test;

/**
 * The frontend's second half, end to end: two players form a guild with an invite code, one
 * checks off a habit, and the other sees that hit on the guild's boss and both on the
 * leaderboard. Story 2's damage, seen through the pages.
 *
 * <p>Two players need two {@code BrowserContext}s: each has its own cookies, so its own
 * session. Two pages of one context would be one player in two tabs.
 */
class GuildRaidEndToEndTest extends EndToEndTest {

    @Test
    void aHabitCheckedOffByOneMemberHitsTheBossTheOtherMemberSees() {
        String aliceName = uniqueUsername("alice");
        String bobName = uniqueUsername("bob");
        Page alice = registerAndStart(aliceName, "Fighter");
        Page bob = registerAndStart(bobName, "Bard");

        // Alice founds the guild and reads its invite code off the page.
        alice.getByRole(AriaRole.LINK, new Page.GetByRoleOptions().setName("Guild").setExact(true)).click();
        alice.getByLabel("Guild name").fill("Night Watch");
        alice.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Create")).click();
        Locator inviteCode = alice.locator(".invite code");
        assertThat(inviteCode).hasText(Pattern.compile("^\\w{8}$"));
        String code = inviteCode.textContent();

        // Bob joins with it.
        bob.getByRole(AriaRole.LINK, new Page.GetByRoleOptions().setName("Guild").setExact(true)).click();
        bob.getByLabel("Invite code").fill(code);
        bob.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Join")).click();
        assertThat(bob.getByRole(AriaRole.HEADING, new Page.GetByRoleOptions().setName("Night Watch")))
                .isVisible();

        // Bob checks off a habit on his status window: that activity's XP is the damage.
        bob.getByRole(AriaRole.LINK, new Page.GetByRoleOptions().setName("Status")).click();
        Locator bobsHabit = bob.locator(".row").first();
        bobsHabit.getByRole(AriaRole.BUTTON).click();
        assertThat(bobsHabit).hasAttribute("data-status", "DONE");

        // Alice reloads the guild page: Bob's hit is there, the boss is below full HP, and the
        // leaderboard has both of them.
        alice.reload();
        Locator hits = alice.locator(".row").filter(new Locator.FilterOptions().setHasText(bobName));
        assertThat(hits).hasCount(1);
        Locator hpBar = alice.locator("progress");
        double max = Double.parseDouble(hpBar.getAttribute("max"));
        double left = ((Number) hpBar.evaluate("bar => bar.value")).doubleValue();
        assertThat(left).isLessThan(max);

        Locator board = alice.locator(".board tbody tr");
        assertThat(board).hasCount(2);
        assertThat(board.filter(new Locator.FilterOptions().setHasText(aliceName))).hasCount(1);
        assertThat(board.filter(new Locator.FilterOptions().setHasText(bobName))).hasCount(1);
    }

    /**
     * navigator.clipboard exists only over HTTPS or on localhost, so a phone opening
     * http://192.168.x.x:8080 doesn't have it. Removed here, because the test runs on localhost.
     */
    @Test
    void theInviteCodeCanBeCopiedWithoutTheClipboardApi() {
        Page page = registerAndStart(uniqueUsername("copy"), "Fighter");
        page.addInitScript("Object.defineProperty(navigator, 'clipboard', { value: undefined })");
        page.navigate(url("/guild.html"));
        page.getByLabel("Guild name").fill("Copycats");
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Create")).click();
        String code = page.locator(".invite code").textContent();

        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Copy")).click();

        assertThat(page.locator("[data-message]")).hasText("Copied.");
        // Paste it somewhere: the only way to see what really is on the clipboard.
        page.evaluate("() => { const box = document.createElement('input'); box.id = 'paste';"
                + " document.body.append(box); box.focus(); }");
        page.keyboard().press("ControlOrMeta+V");
        assertThat(page.locator("#paste")).hasValue(code);
    }
}
