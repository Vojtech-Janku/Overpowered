// Registers the service worker (sw.js) on every page. It lives at the root, so its scope is
// the whole app. Browsers without service workers simply skip this.
if ("serviceWorker" in navigator) {
  navigator.serviceWorker.register("/sw.js").catch((error) => {
    console.warn("Service worker registration failed:", error);
  });
}
