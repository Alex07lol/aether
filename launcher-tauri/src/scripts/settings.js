/* Settings screen: chrome, slider fill, scope pills, reset. */

import { mountShell, ICONS, APP } from "./shell.js";

mountShell({ active: "settings" });

const $ = (s) => document.querySelector(s);
const icon = (id) => document.getElementById(id);

if (icon("settings-advanced-icon")) icon("settings-advanced-icon").innerHTML = ICONS.chevronDown;
if (icon("scope-game-icon")) icon("scope-game-icon").innerHTML = ICONS.gamepad;
if (icon("scope-launcher-icon")) icon("scope-launcher-icon").innerHTML = ICONS.rocket;
if (icon("chip-icon")) icon("chip-icon").innerHTML = ICONS.cpu;

/* Range fill */
const range = $("#ram-range");
const out = $("#ram-out");
const paintRange = () => {
  if (!range) return;
  const pct = ((range.value - range.min) / (range.max - range.min)) * 100;
  range.style.setProperty("--fill", `${pct}%`);
  if (out) out.textContent = range.value;
};
range?.addEventListener("input", paintRange);
paintRange();

/* Scope pills behave as an exclusive pair */
const scopes = ['[data-pf-id="settings-scope-game"]', '[data-pf-id="settings-scope-launcher"]'].map((s) => $(s));
scopes.forEach((pill) =>
  pill?.addEventListener("click", () => {
    scopes.forEach((p) => p?.setAttribute("aria-pressed", String(p === pill)));
  }),
);

/* Advanced toggle */
const adv = $('[data-pf-id="settings-advanced"]');
adv?.addEventListener("click", () => {
  const pressed = adv.getAttribute("aria-pressed") === "true";
  adv.setAttribute("aria-pressed", String(!pressed));
  const iconNode = adv.querySelector(".pill__icon");
  if (iconNode) iconNode.style.transform = pressed ? "" : "rotate(180deg)";
});

/* Presets select drives the number inputs */
$("#presets")?.addEventListener("change", (event) => {
  const [w, h] = event.target.value.split("x");
  if (w) $("#res-w").value = w;
  if (h) $("#res-h").value = h;
});

/* Reset */
$('[data-pf-id="settings-reset"]')?.addEventListener("click", () => {
  if (range) {
    range.value = 4096;
    paintRange();
  }
  const branch = $("#branch");
  if (branch) branch.value = "automatic";
  const intel = $("#intel-flag");
  if (intel) intel.value = "default";
  const err = $("#error-action");
  if (err) err.value = "ignore";
  const cooh = $("#cooh-action");
  if (cooh) cooh.value = "ignore";
  const fs = $("#fullscreen");
  if (fs) fs.checked = false;
  const pre = $("#preallocate");
  if (pre) pre.checked = true;
});

document.title = `Launcher ${APP.version} — Settings`;
