/* Home screen behaviour: shell chrome, icon injection and interaction wiring. */

import { mountShell, ICONS, APP } from "./shell.js";
import { spinner, blockAvatar } from "./icons.js";

mountShell({ active: "home" });

const $ = (selector) => document.querySelector(selector);

const set = (selector, html) => {
  const node = $(selector);
  if (node) node.innerHTML = html;
};

set("#connect-spinner", spinner(20));
set("#connect-chevron", ICONS.chevronDown);
set("#launch-icon", ICONS.cube);
set("#launch-gear", ICONS.gear);
set("#friends-icon", ICONS.usersSmall);
set("#friends-empty-icon", ICONS.usersSmall);
set("#news-avatar", blockAvatar("ShonP40", 24));
set("#toast-icon", ICONS.errorBadge);
set("#toast-close-icon", ICONS.close);

/* Connection control: idle render stays identical to the reference, the click
   advances the state so the control is genuinely interactive. */
const connect = $(".connect");
let state = "connecting";
connect?.addEventListener("click", () => {
  state = state === "connecting" ? "ready" : "connecting";
  const connecting = state === "connecting";
  $("#connect-label").textContent = connecting ? "CONNECTING" : "PLAY";
  $(".connect__spinner").hidden = !connecting;
  connect.setAttribute("aria-label", connecting ? "Connecting to asset server" : "Play Aether");
});

/* Toast dismissal, with a keyboard-accessible close button. */
$('[data-pf-id="toast-dismiss"]')?.addEventListener("click", () => {
  const toast = $(".toast");
  if (!toast) return;
  toast.style.transition = "opacity 160ms ease, transform 160ms ease";
  toast.style.opacity = "0";
  toast.style.transform = "translateY(6px)";
  window.setTimeout(() => toast.remove(), 160);
});

/* Gear in the launch bar opens the settings screen. */
$('[data-pf-id="home-launch-settings"]')?.addEventListener("click", () => {
  window.location.href = "./settings.html";
});

document.title = `Launcher ${APP.version} — Home`;
