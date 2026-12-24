package io.github.vojtechjanku.overpowered.e2e;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.AriaRole;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * The Agora: a few items of each group, each with its picture, and each group's price on its header,
 * cheapest first. A bought item, once worn, is part of the avatar.
 */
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

    @Test
    void anItemShowsItsPictureAndTheAvatarWearsIt() {
        String username = uniqueUsername("lantern");
        Page page = register(username, "Fighter");
        jdbc.sql("UPDATE app_user SET created_at = created_at - interval '2 days' WHERE username = :username")
                .param("username", username)
                .update();
        // Bought already: a purchase needs a quest's gold, which other tests cover.
        jdbc.sql("""
                INSERT INTO player_item (user_id, item_id, slot, bought_at)
                SELECT u.id, i.id, i.slot, now() FROM app_user u, item i
                WHERE u.username = :username AND i.art = 'lantern-pole'
                """)
                .param("username", username)
                .update();
        goTo(page, "Aura Farm");
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Blade lowered")).click();
        assertThat(page.locator(".avatar .figure")).hasAttribute("src", "/avatar/fighter-1.svg");

        goTo(page, "Agora");
        page.locator("details.slot summary").first().click();
        Locator lantern = page.locator("details.slot li.item").filter(new Locator.FilterOptions().setHasText("A lantern on a long pole."));
        assertThat(lantern.locator("img.item-art")).hasAttribute("src", "/img/items/lantern-pole.webp");
        lantern.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Equip")).click();
        assertThat(lantern).hasAttribute("data-equipped", "true");

        goTo(page, "Aura Farm");
        assertThat(page.locator(".avatar .figure")).hasAttribute("src", "/avatar/fighter-1.svg?wear=lantern-pole");
        assertThat(page.locator("#gear img.item-art")).hasAttribute("src", "/img/items/lantern-pole.webp");
    }
}
