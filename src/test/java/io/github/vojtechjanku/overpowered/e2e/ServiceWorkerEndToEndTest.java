package io.github.vojtechjanku.overpowered.e2e;

import static org.assertj.core.api.Assertions.assertThat;

import com.microsoft.playwright.Page;

import org.junit.jupiter.api.Test;

/** The service worker (static/sw.js) keeps copies of good static files, and only of those. */
class ServiceWorkerEndToEndTest extends EndToEndTest {

    @Test
    void anErrorResponseIsNotCached() {
        Page page = newPlayerPage();
        page.navigate(url("/login.html"));
        page.waitForFunction("() => navigator.serviceWorker.controller !== null");

        Object status = page.evaluate("() => fetch('/js/missing.js').then((res) => res.status)");
        assertThat(status).isEqualTo(404);

        // The worker caches in the background. Once it has cached a good file that was fetched
        // after the bad one, it would have cached the bad one too.
        page.evaluate("() => fetch('/js/ui.js?after-the-missing-one').then((res) => res.status)");
        page.waitForFunction("async () => Boolean(await caches.match('/js/ui.js?after-the-missing-one'))");
        assertThat(page.evaluate("async () => Boolean(await caches.match('/js/missing.js'))"))
                .isEqualTo(false);
    }
}
