/* Shell renderer: top bar, footer, window controls.
   The same markup is used by every screen so the chrome cannot drift. */

import { ICONS, brandMark, footerMark, blockAvatar } from "./icons.js";

export const APP = {
  version: "2026.11.0",
  account: "skibbidigooner",
};

const NAV = [
  { id: "home", label: "HOME", href: "./index.html" },
  { id: "servers", label: "SERVERS", href: "./servers.html" },
  { id: "settings", label: "SETTINGS", href: "./settings.html" },
  { id: "about", label: "ABOUT", href: "./about.html" },
];

function tauriWindow() {
  const api = globalThis.__TAURI__;
  return api?.window?.getCurrentWindow?.() ?? null;
}

export function mountShell({ active = "home" } = {}) {
  const topbar = document.querySelector("#topbar");
  const footer = document.querySelector("#footer");

  if (topbar) {
    const left = NAV.slice(0, 2);
    const right = NAV.slice(2);
    topbar.innerHTML = `
      <button class="chrome-btn" type="button" aria-label="Friends list" data-pf-id="topbar-friends">
        ${ICONS.friends}
      </button>
      <button class="account" type="button" aria-label="Account menu, signed in as ${APP.account}" data-pf-id="topbar-account">
        <span class="account__avatar">${blockAvatar(APP.account, 36)}</span>
        <span class="account__name">${APP.account}</span>
      </button>
      <nav class="nav" aria-label="Primary">
        ${left
          .map(
            (item) =>
              `<a class="nav__link ${item.id === active ? "is-active" : ""}" href="${item.href}"
                  data-pf-id="nav-${item.id}" ${item.id === active ? 'aria-current="page"' : ""}>${item.label}</a>`,
          )
          .join("")}
        <span class="nav__logo" data-pf-id="topbar-logo">${brandMark(74)}</span>
        ${right
          .map(
            (item) =>
              `<a class="nav__link ${item.id === active ? "is-active" : ""}" href="${item.href}"
                  data-pf-id="nav-${item.id}" ${item.id === active ? 'aria-current="page"' : ""}>${item.label}</a>`,
          )
          .join("")}
      </nav>
      <div class="window-actions">
        <button class="chrome-btn" type="button" aria-label="Minimize" data-pf-id="window-minimize">
          ${ICONS.minimize}
        </button>
        <button class="chrome-btn is-close" type="button" aria-label="Close" data-pf-id="window-close">
          ${ICONS.close}
        </button>
      </div>`;

    topbar.querySelector('[data-pf-id="window-minimize"]')?.addEventListener("click", () => {
      tauriWindow()?.minimize?.();
    });
    topbar.querySelector('[data-pf-id="window-close"]')?.addEventListener("click", () => {
      tauriWindow()?.close?.();
    });
  }

  if (footer) {
    footer.innerHTML = `
      <span class="footer__brand" data-pf-id="footer-version">
        ${footerMark(16)}<span>${APP.version}</span>
      </span>
      <span class="footer__legal">Not affiliated with Mojang Studios or CheatBreaker, LLC.</span>`;
  }
}

/* Small helper the screens use for icons inside their own markup. */
export { ICONS };
