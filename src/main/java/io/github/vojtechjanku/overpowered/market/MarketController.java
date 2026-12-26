package io.github.vojtechjanku.overpowered.market;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import io.github.vojtechjanku.overpowered.market.MarketService.ItemView;
import io.github.vojtechjanku.overpowered.market.MarketService.MarketView;
import io.github.vojtechjanku.overpowered.market.MarketService.Purchase;
import io.github.vojtechjanku.overpowered.user.AppUserPrincipal;

@RestController
public class MarketController {

    private final MarketService service;

    public MarketController(MarketService service) {
        this.service = service;
    }

    /** The items are empty while the Market is closed. */
    @GetMapping("/api/market")
    public MarketView market(@AuthenticationPrincipal AppUserPrincipal me) {
        return service.market(me.id());
    }

    /** Closed, or not enough gold: 409. Owned already: 200, nothing charged. */
    @PostMapping("/api/market/items/{id}/buy")
    public Purchase buy(@PathVariable int id, @AuthenticationPrincipal AppUserPrincipal me) {
        return service.buy(me.id(), id);
    }

    /** Takes off whatever else was in the item's slot. Not owned: 409. */
    @PostMapping("/api/market/items/{id}/equip")
    public ItemView equip(@PathVariable int id, @AuthenticationPrincipal AppUserPrincipal me) {
        return service.equip(me.id(), id);
    }

    /** The card about loot was closed. An item not owned is ignored. */
    @PostMapping("/api/market/items/{id}/seen")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void seen(@PathVariable int id, @AuthenticationPrincipal AppUserPrincipal me) {
        service.seen(me.id(), id);
    }

    @PostMapping("/api/market/items/{id}/unequip")
    public ItemView unequip(@PathVariable int id, @AuthenticationPrincipal AppUserPrincipal me) {
        return service.unequip(me.id(), id);
    }
}
