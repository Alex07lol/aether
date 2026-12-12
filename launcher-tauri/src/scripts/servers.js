/* Servers screen: renders the server grid, wires search, add, refresh and play. */

import { mountShell, ICONS, APP } from "./shell.js";

mountShell({ active: "servers" });

const $ = (s) => document.querySelector(s);

$("#sync-icon").innerHTML = ICONS.sync;
$("#add-icon").innerHTML = ICONS.plus;
$("#refresh-icon").innerHTML = ICONS.refresh;

/* Icons are geometric letter tiles, never cropped brand art (production mode). */
const SERVERS = [
  {
    name: "Cold Network",
    host: "play.coldnetwork.net",
    online: 12,
    banner:
      "linear-gradient(180deg,#71828d 0%,#415764 16%,#22343f 38%,#142433 58%,#16212a 82%,#10161c 100%)",
    glow: "radial-gradient(340px 200px at 26% 8%, rgba(168,188,200,0.28), transparent 74%)",
    icon: { label: "CN", bg: "linear-gradient(180deg,#20262b,#12171b)", color: "#f4f6f7", shape: "wolf" },
    row: 0,
  },
  {
    name: "PvPRivals",
    host: "pvprivals.net",
    online: 32,
    banner: "radial-gradient(260px 190px at 48% 22%, #0d4a45 0%, #06302e 44%, #021817 76%, #010c0c 100%)",
    glow: "radial-gradient(180px 120px at 52% 18%, rgba(64,220,190,0.28), transparent 70%)",
    icon: { label: "PR", bg: "linear-gradient(180deg,#0f3f45,#08262a)", color: "#6be3c9", shape: "crest" },
    row: 0,
  },
  {
    name: "Minemen Club",
    host: "as.minemen.club",
    online: 3966,
    banner: "linear-gradient(180deg,#0d0e11 0%,#0a0b0e 60%,#08090b 100%)",
    icon: { label: "M", bg: "linear-gradient(180deg,#ff54b0,#d61f86)", color: "#ffffff", shape: "square" },
    row: 0,
  },
  {
    name: "Minemen Club",
    host: "eu.minemen.club",
    online: 3966,
    banner: "linear-gradient(180deg,#0d0e11 0%,#0a0b0e 60%,#08090b 100%)",
    icon: { label: "M", bg: "linear-gradient(180deg,#ff54b0,#d61f86)", color: "#ffffff", shape: "square" },
    row: 1,
  },
  {
    name: "JartexNetwork",
    host: "jartex.fun",
    online: 1043,
    banner: "linear-gradient(180deg,#0d0e11 0%,#0a0b0e 60%,#08090b 100%)",
    icon: { label: "JN", bg: "linear-gradient(180deg,#1a1712,#0e0d0a)", color: "#e8c86a", shape: "shield" },
    row: 1,
  },
  {
    name: "Velocity 1.7.2-26.3",
    host: "pikanetwork.net",
    online: 2808,
    banner: "linear-gradient(180deg,#0d0e11 0%,#0a0b0e 60%,#08090b 100%)",
    icon: { label: "V", bg: "linear-gradient(180deg,#3a1f5c,#c9a227)", color: "#fdf3d0", shape: "square" },
    row: 1,
  },
  {
    name: "Aether Reach",
    host: "play.aether.gg",
    online: 0,
    offline: true,
    banner: "linear-gradient(180deg,#0d0e11 0%,#0a0b0e 60%,#08090b 100%)",
    icon: { label: "AR", bg: "linear-gradient(180deg,#1b1f24,#101317)", color: "#9aa0a6", shape: "square" },
    row: 2,
  },
  {
    name: "Skyblock Realm",
    host: "sb.realm.net",
    online: 0,
    banner: "linear-gradient(180deg,#0d0e11 0%,#0a0b0e 60%,#08090b 100%)",
    icon: { label: "SB", bg: "linear-gradient(180deg,#193a2a,#0c1d16)", color: "#7fd8a4", shape: "square" },
    row: 2,
  },
  {
    name: "Viper MC",
    host: "vipermc.net",
    online: 72,
    banner: "linear-gradient(180deg,#0d0e11 0%,#0a0b0e 60%,#08090b 100%)",
    icon: { label: "VP", bg: "linear-gradient(180deg,#2a1f14,#120d09)", color: "#e0b271", shape: "square" },
    row: 2,
  },
];

const glyph = (icon) => {
  const shapes = {
    wolf: `<path d="M13 15l4-4 4 3v6l-4 5h-6l-4-4v-5z" fill="none" stroke="currentColor" stroke-width="1.8"/>
           <path d="M16 18h.01M21 18h.01" stroke="currentColor" stroke-width="2.4" stroke-linecap="round"/>`,
    crest: `<path d="M12 13l7 3v5l-7 4-7-4v-5z" fill="none" stroke="currentColor" stroke-width="1.7"/>
            <path d="M12 17v5" stroke="currentColor" stroke-width="1.5"/>`,
    shield: `<path d="M12 13l8 3v4l-8 5-8-5v-4z" fill="none" stroke="currentColor" stroke-width="1.6"/>`,
    square: "",
  };
  if (icon.shape === "square") return `<span>${icon.label}</span>`;
  return `<svg width="26" height="26" viewBox="0 0 26 26" aria-hidden="true">${shapes[icon.shape] || ""}</svg>
          <span class="server-card__iconlabel">${icon.label}</span>`;
};

let launching = new Set();

function cardMarkup(server) {
  const status = server.offline
    ? `<span class="status is-offline" data-state="offline"><i></i>Offline</span>`
    : `<span class="status" data-state="online"><i></i><b>${server.online}</b> Online</span>`;
  const busy = launching.has(server.host)
    ? `<span class="status" data-state="busy"><i></i>Connecting…</span>`
    : status;
  return `
  <article class="server-card" data-host="${server.host}" data-name="${server.name}" data-pf-id="server-${server.host.replace(/\W+/g, "-")}">
    <div class="server-card__bg" style="--banner:${server.banner}; background-image:${server.glow || "none"}"></div>
    <div class="server-card__top">${busy}</div>
    <div class="server-card__body">
      <span class="server-card__icon" style="background:${server.icon.bg};color:${server.icon.color}">${glyph(server.icon)}</span>
      <div class="server-card__meta">
        <h3>${server.name}</h3>
        <p>${server.host}</p>
      </div>
      <button class="server-card__play" type="button" aria-label="Play on ${server.name}" data-host="${server.host}">
        ${ICONS.play}
      </button>
    </div>
  </article>`;
}

function render(filter = "") {
  const needle = filter.trim().toLowerCase();
  const visible = SERVERS.filter(
    (s) => !needle || s.name.toLowerCase().includes(needle) || s.host.toLowerCase().includes(needle),
  );
  $("#servers-grid").innerHTML = visible.map(cardMarkup).join("");
}

$("#servers-grid").addEventListener("click", (event) => {
  const button = event.target.closest(".server-card__play");
  if (!button) return;
  const host = button.dataset.host;
  launching.add(host);
  render($(".search input")?.value ?? "");
  window.setTimeout(() => {
    launching.delete(host);
    render($(".search input")?.value ?? "");
  }, 1600);
});

$(".search input")?.addEventListener("input", (event) => render(event.target.value));
$(".search input")?.addEventListener("keydown", (event) => {
  if (event.key === "Enter") {
    event.preventDefault();
    const value = event.target.value.trim();
    if (!value) return;
    const server = SERVERS.find((s) => s.host === value || s.name.toLowerCase() === value.toLowerCase());
    if (!server) {
      event.target.value = "";
      render("");
      return;
    }
    launching.add(server.host);
    render(value);
    event.target.value = "";
  }
});

$('[data-pf-id="servers-add"]')?.addEventListener("click", () => {
  const input = $(".search input");
  input.focus();
  input.placeholder = "Type an address, then press Enter";
});

$('[data-pf-id="servers-refresh"]')?.addEventListener("click", (event) => {
  const icon = event.currentTarget.querySelector("span");
  icon.style.transition = "transform 600ms ease";
  icon.style.transform = "rotate(360deg)";
  window.setTimeout(() => {
    icon.style.transition = "none";
    icon.style.transform = "none";
  }, 620);
  render($(".search input")?.value ?? "");
});

$('[data-pf-id="servers-sync"]')?.addEventListener("click", () => {
  render($(".search input")?.value ?? "");
});

render();
document.title = `Launcher ${APP.version} — Servers`;
