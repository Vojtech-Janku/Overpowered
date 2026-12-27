package io.github.vojtechjanku.overpowered.e2e;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.AriaRole;

import java.util.List;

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
        // The pictures stand in one column, whatever the length of the text beside them.
        Locator figures = page.locator(".pick img");
        for (int i = 1; i < 3; i++) {
            org.assertj.core.api.Assertions.assertThat(figures.nth(i).boundingBox().x)
                    .isEqualTo(figures.first().boundingBox().x);
        }
    }

    /** The password is typed twice; a typo is caught before anything is sent. */
    @Test
    void twoDifferentPasswordsDoNotRegister() {
        Page page = newPlayerPage();
        page.navigate(url("/register.html"));
        page.getByLabel("Nickname").fill(uniqueUsername("typo"));
        page.getByLabel("Email").fill("typo@example.com");
        page.getByLabel("Password", new Page.GetByLabelOptions().setExact(true)).fill("correct horse");
        Locator repeat = page.getByLabel("Repeat password");
        repeat.fill("correct hrose");
        page.getByRole(AriaRole.RADIO, new Page.GetByRoleOptions().setName("Fighter")).check();
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Register")).click();

        assertThat(repeat).hasJSProperty("validationMessage", "The two passwords are not the same.");
        assertThat(page).hasURL(url("/register.html"));

        repeat.fill("correct horse");
        assertThat(repeat).hasJSProperty("validationMessage", "");
    }

    /** No spaces in a nickname; the hint under the field says what is allowed. */
    @Test
    void theUsernameHintSaysWhatIsAllowed() {
        Page page = newPlayerPage();
        page.navigate(url("/register.html"));
        Locator username = page.getByLabel("Nickname");

        String hint = "3 to 32 characters: letters, digits, dots, dashes and underscores. No spaces.";
        assertThat(username).hasAccessibleDescription(hint);
        // The browser's own message on a space is the hint too.
        username.fill("two words");
        assertThat(username).hasJSProperty("validationMessage", hint);
        username.fill("two_words");
        assertThat(username).hasJSProperty("validationMessage", "");
    }

    @Test
    void aBardsNewQuestTrainsCharismaUnlessToldOtherwise() {
        Page page = register(uniqueUsername("bard"), "Bard");
        Locator form = page.getByRole(AriaRole.FORM, new Page.GetByRoleOptions().setName("New quest"));

        assertThat(form.getByRole(AriaRole.CHECKBOX, new Locator.GetByRoleOptions().setName("CHA"))).isChecked();
        assertThat(form.getByRole(AriaRole.CHECKBOX, new Locator.GetByRoleOptions().setName("DEX"))).not().isChecked();
    }
}
