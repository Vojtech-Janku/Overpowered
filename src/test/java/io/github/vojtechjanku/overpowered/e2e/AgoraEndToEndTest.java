package io.github.vojtechjanku.overpowered.e2e;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;

/** The Agora: a few items of each group, and each group's price on its header, cheapest first. */
class AgoraEndToEndTest extends EndToEndTest {

    @Autowired
    JdbcClient jdbc;

    @Test
    void theGroupsShowTheirPriceCheapestFirst() {
        String username = uniqueUsername("shopper");
        Page page = register(username, "Fighter");
        // Day 3, when the Agora opens.
        jdbc.sql("UPDATE app_user SET created_at = created_at - interval '2 days' WHERE username = :username")
                .param("username", username)
                .update();

        goTo(page, "Agora");
        Locator groups = page.locator("details.slot summary");

        assertThat(groups).hasCount(7);
        assertThat(groups.first()).containsText("Gear");
        assertThat(groups.first()).containsText("50 gold");
        assertThat(groups.first()).containsText("owned 0 of 5");
        assertThat(groups.last()).containsText("Effects");
        assertThat(groups.last()).containsText("200 gold");
        assertThat(page.locator("details.slot").first().locator("li.item")).hasCount(5);
    }
}
