/* About screen: chrome + resource icons. */

import { mountShell, ICONS, APP } from "./shell.js";

mountShell({ active: "about" });

const $ = (id) => document.getElementById(id);

const iconMap = {
  "res-docs-icon": ICONS.book,
  "res-faq-icon": ICONS.link,
  "res-folder-icon": ICONS.share,
  "res-latest-icon": ICONS.terminal,
  "res-discord-icon": ICONS.discord,
  "res-twitter-icon": ICONS.twitter,
  "res-mastodon-icon": ICONS.mastodon,
  "res-telegram-icon": ICONS.telegram,
};

for (const [id, html] of Object.entries(iconMap)) {
  const node = $(id);
  if (node) node.innerHTML = html;
}

/* Dead links stay inert in the prototype. */
document.querySelectorAll('a[href="#"]').forEach((a) =>
  a.addEventListener("click", (event) => event.preventDefault()),
);

$('[data-pf-id="about-logs-folder"]')?.addEventListener("click", () => {
  /* Tauri shell will open the real folder; prototype is inert. */
});

document.title = `Launcher ${APP.version} — About`;
