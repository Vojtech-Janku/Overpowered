package io.github.vojtechjanku.overpowered.e2e;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.AriaRole;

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

    @Test
    void aBardsNewQuestTrainsCharismaUnlessToldOtherwise() {
        Page page = register(uniqueUsername("bard"), "Bard");
        Locator form = page.getByRole(AriaRole.FORM, new Page.GetByRoleOptions().setName("New quest"));

        assertThat(form.getByRole(AriaRole.CHECKBOX, new Locator.GetByRoleOptions().setName("CHA"))).isChecked();
        assertThat(form.getByRole(AriaRole.CHECKBOX, new Locator.GetByRoleOptions().setName("DEX"))).not().isChecked();
    }
}
