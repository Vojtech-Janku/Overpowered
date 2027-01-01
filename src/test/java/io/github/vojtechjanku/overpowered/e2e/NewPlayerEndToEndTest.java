package io.github.vojtechjanku.overpowered.e2e;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.AriaRole;

import java.util.List;
import java.util.regex.Pattern;

import org.junit.jupiter.api.Test;

/** What a brand-new player sees: every place in the bar, and their class's main stat ticked. */
class NewPlayerEndToEndTest extends EndToEndTest {

    /** The Agora (the market) is in the bar from day 1, so a new player knows it exists, but locked until day 3. */
    @Test
    void theAgoraIsInTheBarButLockedUntilTheThirdDay() {
        Page page = register(uniqueUsername("newbie"), "Fighter");
        Locator places = page.getByRole(AriaRole.NAVIGATION, new Page.GetByRoleOptions().setName("Places"));

        assertThat(places.getByRole(AriaRole.LINK)).hasCount(4);
        assertThat(places.getByRole(AriaRole.LINK, new Locator.GetByRoleOptions().setName("Agora, not open yet")))
                .isVisible();

        goTo(page, "Agora");
        assertThat(page.locator("main")).containsText("The Agora opens on your day 3. Today is day 1.");
        assertThat(page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Buy"))).hasCount(0);
    }

    /** At sign-up every class shows one of its figures, not only words, and it loads without a login. */
    @Test
    void everyClassShowsItsSilhouetteAtRegistration() {
        Page page = newPlayerPage();
        page.navigate(url("/register.html"));
        assertThat(page.locator(".pick")).hasCount(3);
        for (String picture : List.of("fighter-4", "sorcerer-3", "bard-5")) {
            Locator figure = page.locator(".pick img[src='/img/silhouettes/%s.svg']".formatted(picture));
            assertThat(figure).isVisible();
            assertThat(figure).hasJSProperty("complete", true);
            assertThat(figure).not().hasJSProperty("naturalWidth", 0);
        }
        // The three stand side by side, on a narrow phone too.
        page.setViewportSize(360, 640);
        Locator figures = page.locator(".pick img");
        for (int i = 1; i < 3; i++) {
            assertEquals(figures.first().boundingBox().y, figures.nth(i).boundingBox().y);
            assertTrue(figures.nth(i).boundingBox().x > figures.nth(i - 1).boundingBox().x);
        }
    }

    /** The class picked is described under the figures, and the page below doesn't move between them. */
    @Test
    void thePickedClassIsDescribedUnderTheFigures() {
        Page page = newPlayerPage();
        page.navigate(url("/register.html"));
        Locator about = page.locator("#class-about");
        assertThat(about.getByText("Pick one to read about it.")).isVisible();
        // This server has no keys from Google, so the page doesn't offer it.
        assertThat(page.getByText("Continue with Google")).isHidden();
        Locator button = page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Register"));
        double place = button.boundingBox().y;

        pick(page, "Fighter");
        assertThat(about.getByText("Steel your body and overcome any obstacle.")).isVisible();
        assertThat(about.getByText("Pick one to read about it.")).isHidden();
        pick(page, "Bard");
        assertThat(about.getByText("Master of the perception and emotions.")).isVisible();
        assertThat(about.getByText("Steel your body")).isHidden();
        assertThat(radio(page, "Bard")).hasAccessibleDescription(Pattern.compile("^Master of the perception"));
        assertEquals(place, button.boundingBox().y);
    }

    /** The password is typed once, and the player can look at it. */
    @Test
    void thePasswordCanBeShown() {
        Page page = newPlayerPage();
        page.navigate(url("/register.html"));
        Locator password = page.getByLabel("Password", new Page.GetByLabelOptions().setExact(true));
        password.fill("correct horse");
        assertThat(password).hasAttribute("type", "password");

        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Show password")).click();
        assertThat(password).hasAttribute("type", "text");
        assertThat(password).hasValue("correct horse");
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Hide password")).click();
        assertThat(password).hasAttribute("type", "password");
    }

    /** What a nickname may hold is said only to a player who types something else. */
    @Test
    void theNicknameRuleShowsOnlyWhenItIsBroken() {
        Page page = newPlayerPage();
        page.navigate(url("/register.html"));
        Locator nickname = page.getByLabel("Nickname");
        String rule = "3 to 32 characters: letters, digits, dots, dashes and underscores. No spaces.";

        assertThat(nickname).hasAccessibleDescription("The name your friends see.");
        nickname.fill("two words");
        assertThat(nickname).hasAccessibleDescription(rule);
        // The browser's own message is the rule too.
        assertThat(nickname).hasJSProperty("validationMessage", rule);
        // Still typing: too short to send, and nothing wrong to point at yet.
        nickname.fill("tw");
        assertThat(nickname).hasAccessibleDescription("The name your friends see.");
        assertThat(nickname).hasJSProperty("validationMessage", rule);
        nickname.fill("two_words");
        assertThat(nickname).hasAccessibleDescription("The name your friends see.");
        assertThat(nickname).hasJSProperty("validationMessage", "");
    }

    /** Said at the nickname: the button is at the bottom of a page longer than a phone. */
    @Test
    void aTakenNicknameIsSaidAtTheNickname() {
        String taken = uniqueUsername("taken");
        register(taken, "Bard");

        Page page = newPlayerPage();
        page.setViewportSize(360, 640);
        page.navigate(url("/register.html"));
        Locator nickname = page.getByLabel("Nickname");
        nickname.fill(taken);
        page.getByLabel("Email").fill("second@example.com");
        page.getByLabel("Password", new Page.GetByLabelOptions().setExact(true)).fill("correct horse");
        pick(page, "Fighter");
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Register")).click();

        assertThat(nickname).hasJSProperty("validationMessage", "That nickname is taken.");
        assertThat(nickname).isFocused();
        assertThat(nickname).isInViewport();
        nickname.fill(uniqueUsername("free"));
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Register")).click();
        page.waitForURL(url("/"));
    }

    @Test
    void aBardsNewQuestTrainsCharismaUnlessToldOtherwise() {
        Page page = register(uniqueUsername("bard"), "Bard");
        Locator form = openForm(page, "New quest");

        assertThat(form.getByRole(AriaRole.CHECKBOX, new Locator.GetByRoleOptions().setName("CHA"))).isChecked();
        assertThat(form.getByRole(AriaRole.CHECKBOX, new Locator.GetByRoleOptions().setName("DEX"))).not().isChecked();
    }

    private static Locator radio(Page page, String className) {
        return page.getByRole(AriaRole.RADIO, new Page.GetByRoleOptions().setName(className));
    }

    /** A tap on the card, as a player does it: the radio button itself is not seen. */
    private static void pick(Page page, String className) {
        page.locator(".pick").filter(new Locator.FilterOptions().setHasText(className)).click();
        assertThat(radio(page, className)).isChecked();
    }
}
