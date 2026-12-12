/* Shared inline icon set. Outline geometry mirrors the reference's stroke icons
   (1.6px strokes, 24px grid, round caps) and is drawn from primitives — no raster
   assets are copied from the screenshots (production mode). */

const wrap = (body, size = 24, extra = '') =>
  `<svg width="${size}" height="${size}" viewBox="0 0 24 24" fill="none" stroke="currentColor" ` +
  `stroke-width="1.7" stroke-linecap="round" stroke-linejoin="round" ${extra}>${body}</svg>`;

export const ICONS = {
  friends: wrap(
    '<circle cx="9" cy="8" r="3.2"/><path d="M2.8 19.2c.7-3 3.2-4.8 6.2-4.8s5.5 1.8 6.2 4.8"/>' +
      '<path d="M16.2 5.6a3 3 0 0 1 0 5.6"/><path d="M17.6 14.7c2 .5 3.4 2.1 3.9 4.5"/>',
  ),
  minimize: wrap('<path d="M5 12h14"/>'),
  close: wrap('<path d="M6 6l12 12"/><path d="M18 6L6 18"/>'),
  chevronDown: wrap('<path d="M6 9.5l6 6 6-6"/>'),
  chevronRight: wrap('<path d="M9.5 6l6 6-6 6"/>'),
  cube: wrap(
    '<path d="M12 2.8l8 4.4v9.6l-8 4.4-8-4.4V7.2l8-4.4z"/>' +
      '<path d="M4.3 7.3L12 11.7l7.7-4.4"/><path d="M12 21.2V11.7"/>',
  ),
  gear: wrap(
    '<circle cx="12" cy="12" r="3.1"/>' +
      '<path d="M19.4 14.3a1.6 1.6 0 0 0 .3 1.8l.1.1a1.9 1.9 0 1 1-2.7 2.7l-.1-.1a1.6 1.6 0 0 0-1.8-.3 1.6 1.6 0 0 0-1 1.5v.2a1.9 1.9 0 1 1-3.8 0v-.1a1.6 1.6 0 0 0-1-1.5 1.6 1.6 0 0 0-1.8.3l-.1.1a1.9 1.9 0 1 1-2.7-2.7l.1-.1a1.6 1.6 0 0 0 .3-1.8 1.6 1.6 0 0 0-1.5-1H4a1.9 1.9 0 1 1 0-3.8h.1a1.6 1.6 0 0 0 1.5-1 1.6 1.6 0 0 0-.3-1.8l-.1-.1a1.9 1.9 0 1 1 2.7-2.7l.1.1a1.6 1.6 0 0 0 1.8.3h.1a1.6 1.6 0 0 0 1-1.5V4a1.9 1.9 0 1 1 3.8 0v.1a1.6 1.6 0 0 0 1 1.5 1.6 1.6 0 0 0 1.8-.3l.1-.1a1.9 1.9 0 1 1 2.7 2.7l-.1.1a1.6 1.6 0 0 0-.3 1.8v.1a1.6 1.6 0 0 0 1.5 1h.2a1.9 1.9 0 1 1 0 3.8h-.1a1.6 1.6 0 0 0-1.5 1z"/>',
  ),
  usersSmall: wrap(
    '<circle cx="9.5" cy="8.5" r="2.6"/><path d="M4.5 18c.6-2.4 2.6-3.9 5-3.9s4.4 1.5 5 3.9"/>' +
      '<path d="M16 6.6a2.4 2.4 0 0 1 0 4.4"/><path d="M17.2 14.3c1.5.4 2.6 1.7 3 3.7"/>',
    20,
  ),
  play: wrap('<path d="M8.5 5.6l9.2 5.6a1 1 0 0 1 0 1.7l-9.2 5.6a1 1 0 0 1-1.5-.9V6.5a1 1 0 0 1 1.5-.9z"/>', 20),
  check: wrap('<path d="M5 12.5l4.6 4.5L19 7.5"/>', 20),
  plus: wrap('<path d="M12 5v14"/><path d="M5 12h14"/>', 20),
  refresh: wrap('<path d="M20 12a8 8 0 1 1-2.5-5.8"/><path d="M20 4.5V10h-5.4"/>', 20),
  sync: wrap(
    '<rect x="3.5" y="4.5" width="7" height="7" rx="1.4"/><rect x="13.5" y="12.5" width="7" height="7" rx="1.4"/>' +
      '<path d="M10.5 8h3.5a2 2 0 0 1 2 2v2"/><path d="M12 14.5H8.5a2 2 0 0 1-2-2v-2"/>',
    20,
  ),
  search: wrap('<circle cx="11" cy="11" r="6.2"/><path d="M15.6 15.6L20 20"/>', 20),
  ram: wrap(
    '<rect x="2.8" y="7.5" width="18.4" height="9" rx="1.6"/><path d="M6.5 7.5v9"/><path d="M17.5 7.5v9"/>' +
      '<path d="M6.5 3.6v3.9"/><path d="M12 3.6v3.9"/><path d="M17.5 3.6v3.9"/>' +
      '<path d="M6.5 16.5v3.9"/><path d="M12 16.5v3.9"/><path d="M17.5 16.5v3.9"/>',
    22,
  ),
  monitor: wrap(
    '<rect x="2.8" y="4.2" width="18.4" height="12.2" rx="1.8"/><path d="M8.5 20.2h7"/><path d="M12 16.4v3.8"/>',
    22,
  ),
  branch: wrap(
    '<circle cx="7" cy="5.5" r="2.4"/><circle cx="7" cy="18.5" r="2.4"/><circle cx="17" cy="9" r="2.4"/>' +
      '<path d="M7 7.9v8.2"/><path d="M17 11.4c0 3.4-2.4 4.4-5.4 5.6"/>',
    22,
  ),
  args: wrap('<path d="M6.5 8.5L3 12l3.5 3.5"/><path d="M17.5 8.5L21 12l-3.5 3.5"/>', 22),
  error: wrap('<circle cx="12" cy="12" r="8.6"/><path d="M12 7.8v5"/><path d="M12 16.4h.01"/>', 22),
  crash: wrap(
    '<path d="M12 3.4l9 15.6H3l9-15.6z"/><path d="M12 9.4v4"/><path d="M12 16.2h.01"/>',
    22,
  ),
  brush: wrap(
    '<path d="M15.5 3.8l4.7 4.7-8.6 8.6-4.7-4.7 8.6-8.6z"/><path d="M6.9 12.4l-2 6.7 6.7-2"/>',
    22,
  ),
  chip: wrap(
    '<rect x="6.2" y="6.2" width="11.6" height="11.6" rx="2"/><path d="M9.6 9.6h4.8v4.8H9.6z"/>' +
      '<path d="M9 2.8v3"/><path d="M15 2.8v3"/><path d="M9 18.2v3"/><path d="M15 18.2v3"/>' +
      '<path d="M2.8 9h3"/><path d="M2.8 15h3"/><path d="M18.2 9h3"/><path d="M18.2 15h3"/>',
    22,
  ),
  cpu: wrap(
    '<rect x="6.4" y="6.4" width="11.2" height="11.2" rx="2.2"/><path d="M10 10h4v4h-4z"/>',
    22,
  ),
  memory: wrap(
    '<rect x="2.8" y="7.2" width="18.4" height="6.6" rx="1.4"/><path d="M6 13.8v3"/>' +
      '<path d="M12 13.8v3"/><path d="M18 13.8v3"/>',
    22,
  ),
  gpu: wrap(
    '<rect x="2.8" y="6.6" width="18.4" height="10.8" rx="1.8"/><circle cx="9" cy="12" r="2.4"/>' +
      '<path d="M14 9.6h4"/><path d="M14 12h4"/><path d="M14 14.4h4"/>',
    22,
  ),
  book: wrap(
    '<path d="M4 5.2A2 2 0 0 1 6 3.2h12.5v17.6H6a2 2 0 0 1-2-2V5.2z"/>' +
      '<path d="M4 17.2h14.5"/><path d="M8.5 3.4v13.8"/>',
    22,
  ),
  terminal: wrap(
    '<rect x="2.8" y="4.4" width="18.4" height="15.2" rx="2"/><path d="M7 9.5l3 2.6-3 2.6"/>' +
      '<path d="M12.6 14.7h4.2"/>',
    22,
  ),
  share: wrap(
    '<path d="M12 15.5V3.8"/><path d="M8.2 7.6L12 3.8l3.8 3.8"/>' +
      '<path d="M4.6 13.6v4.9a2 2 0 0 0 2 2h10.8a2 2 0 0 0 2-2v-4.9"/>',
    22,
  ),
  discord: wrap(
    '<path d="M8.4 6.2a12 12 0 0 0-3.1 1.1c-1.9 3.4-2.4 7.1-2.1 11a12.4 12.4 0 0 0 3.8 1.9l.9-1.5"/>' +
      '<path d="M15.6 6.2a12 12 0 0 1 3.1 1.1c1.9 3.4 2.4 7.1 2.1 11a12.4 12.4 0 0 1-3.8 1.9l-.9-1.5"/>' +
      '<path d="M8.6 7l.5 2.2"/><path d="M15.4 7l-.5 2.2"/><circle cx="9.4" cy="14" r="1.2"/><circle cx="14.6" cy="14" r="1.2"/>',
    20,
  ),
  link: wrap('<path d="M10.5 13.5a3.5 3.5 0 0 0 5 0l2.6-2.6a3.5 3.5 0 0 0-5-5L11.7 7"/><path d="M13.5 10.5a3.5 3.5 0 0 0-5 0L5.9 13a3.5 3.5 0 0 0 5 5l1.4-1.4"/>', 20),
  twitter: wrap(
    '<path d="M20 5.2a6.6 6.6 0 0 1-1.9.6 3.3 3.3 0 0 0 1.4-1.9 6.5 6.5 0 0 1-2.1.8 3.3 3.3 0 0 0-5.6 3 9.3 9.3 0 0 1-6.8-3.4 3.3 3.3 0 0 0 1 4.4 3.2 3.2 0 0 1-1.5-.4 3.3 3.3 0 0 0 2.6 3.2 3.3 3.3 0 0 1-1.5.1 3.3 3.3 0 0 0 3.1 2.3A6.6 6.6 0 0 1 4 15.4a9.3 9.3 0 0 0 14.3-8.3A6.5 6.5 0 0 0 20 5.2z"/>',
    20,
  ),
  mastodon: wrap(
    '<path d="M6.6 8.5c0-2.1 2.4-3.6 5.4-3.6s5.4 1.5 5.4 3.6v5.1"/><path d="M6.6 10.4v3.2c0 2.4 2.4 3.6 5.4 3.6 1.6 0 3-.4 4-1.1"/>' +
      '<path d="M17.4 9.2v4.6c0 1.5.9 2 1.9 2"/><path d="M8.4 9.6h.01"/><path d="M12 9.6h.01"/><path d="M15.6 9.6h.01"/>',
    20,
  ),
  telegram: wrap(
    '<path d="M21 4.6L2.9 11.3l5.3 1.8L21 4.6z"/><path d="M8.2 13.1l.4 4.6 2.6-2.8"/><path d="M8.6 17.7L18.4 8"/>',
    20,
  ),
  errorBadge: wrap(
    '<rect x="2.6" y="2.6" width="18.8" height="18.8" rx="5"/>' +
      '<path d="M9.2 9.2l5.6 5.6"/><path d="M14.8 9.2l-5.6 5.6"/>',
    24,
  ),
  copy: wrap(
    '<rect x="9" y="9" width="11" height="11" rx="2.2"/><path d="M15 5.6A2.6 2.6 0 0 0 12.4 3H6.2A2.6 2.6 0 0 0 3.6 5.6v6.2A2.6 2.6 0 0 0 6.2 14.4"/>',
    22,
  ),
  gamepad: wrap(
    '<path d="M7.4 6.6h9.2a4.6 4.6 0 0 1 4.5 3.8l.8 5a2.7 2.7 0 0 1-4.8 2.1l-1.7-2.1H8.6l-1.7 2.1a2.7 2.7 0 0 1-4.8-2.1l.8-5a4.6 4.6 0 0 1 4.5-3.8z"/>' +
      '<path d="M8.2 10.4v3.2"/><path d="M6.6 12h3.2"/><path d="M15.4 11h.01"/><path d="M17.6 13h.01"/>',
    22,
  ),
  rocket: wrap(
    '<path d="M12 3.2c3.2 1.6 5.2 4.8 5.2 8.6l-2.2 4.6H9L6.8 11.8c0-3.8 2-7 5.2-8.6z"/>' +
      '<circle cx="12" cy="10.4" r="1.9"/><path d="M9 16.4l-1.8 4.4 3.4-1.6h2.8l3.4 1.6-1.8-4.4"/>',
    22,
  ),
};

/* Brand mark: a crimson ring broken top and bottom with the blocky "CB" monogram. */
export function brandMark(size = 74) {
  return `
<svg width="${size}" height="${size}" viewBox="0 0 74 74" role="img" aria-label="CheatBreaker">
  <defs>
    <linearGradient id="brandRing" x1="12" y1="10" x2="62" y2="64" gradientUnits="userSpaceOnUse">
      <stop offset="0" stop-color="#ef5566"/>
      <stop offset="0.5" stop-color="#dc3f50"/>
      <stop offset="1" stop-color="#b02c3a"/>
    </linearGradient>
    <linearGradient id="brandMark" x1="14" y1="26" x2="60" y2="50" gradientUnits="userSpaceOnUse">
      <stop offset="0" stop-color="#e54456"/>
      <stop offset="1" stop-color="#c9313f"/>
    </linearGradient>
  </defs>
  <g fill="none" stroke="url(#brandRing)" stroke-width="2.7" stroke-linecap="round">
    <path d="M42.2 7.5A30 30 0 0 1 42.2 66.5"/>
    <path d="M31.8 66.5A30 30 0 0 1 31.8 7.5"/>
  </g>
  <path d="M15.6 26.4h21.2v6.9H22.9v8.5h13.9v6.9H15.6z" fill="url(#brandMark)"/>
  <path d="M40.4 26.4h9.9l7.1 6.1-5.5 5.6 5.6 5.9-7.1 6.6h-10zm6.2 6.9v4.4h3.1l2.6-2.2-2.6-2.2zm0 11.1v4.5h3.7l2.5-2.2-2.5-2.3z"
        fill="url(#brandMark)"/>
</svg>`;
}

/* Small footer mark used beside the version string. */
export function footerMark(size = 16) {
  return `
<svg width="${size}" height="${size}" viewBox="0 0 16 16" aria-hidden="true">
  <circle cx="8" cy="8" r="6.4" fill="none" stroke="#6a6d71" stroke-width="1.6"
          stroke-dasharray="30 8" transform="rotate(-40 8 8)"/>
  <path d="M9.6 5.2a3.1 3.1 0 1 0 0 5.6" fill="none" stroke="#6a6d71" stroke-width="1.5" stroke-linecap="round"/>
</svg>`;
}

/* Procedural blocky avatar: deterministic from the account name, no photos. */
export function blockAvatar(name = "player", size = 36) {
  const hash = [...name].reduce((acc, ch) => (acc * 31 + ch.charCodeAt(0)) % 100000, 7);
  const skins = ["#e8b98d", "#d9a173", "#c78a5c", "#f0c9a0"];
  const hairs = ["#3a2a20", "#5a3b26", "#241a15", "#6b4a2f"];
  const shirts = ["#8a5a3b", "#465e7a", "#7a4a58", "#4f6b52"];
  const skin = skins[hash % skins.length];
  const hair = hairs[(hash >> 2) % hairs.length];
  const shirt = shirts[(hash >> 4) % shirts.length];
  const eyeShift = (hash % 3) - 1;
  return `
<svg width="${size}" height="${size}" viewBox="0 0 36 36" role="img" aria-label="${name} avatar">
  <rect width="36" height="36" rx="9" fill="#20242a"/>
  <rect x="9" y="7" width="18" height="16" rx="2" fill="${skin}"/>
  <path d="M9 7h18v5.2H9z" fill="${hair}"/>
  <rect x="11.2" y="14.4" width="3.4" height="3.6" fill="#23272d"/>
  <rect x="20.4" y="14.4" width="3.4" height="3.6" fill="#23272d"/>
  <rect x="14" y="20" width="7" height="1.8" fill="#8c5f4a"/>
  <path d="M7 34c0-4.6 4.9-7.4 11-7.4s11 2.8 11 7.4z" fill="${shirt}"/>
  <rect x="${16 + eyeShift}" y="10.4" width="2" height="2" fill="#f4f5f6" opacity="0.9"/>
</svg>`;
}

/* Dotted loading ring used inside the connect control. */
export function spinner(size = 20) {
  return `
<svg width="${size}" height="${size}" viewBox="0 0 20 20" aria-hidden="true" class="spinner">
  ${[0, 45, 90, 135, 180, 225, 270, 315]
    .map(
      (deg, i) =>
        `<circle cx="10" cy="10" r="1.9" transform="rotate(${deg} 10 10) translate(0 -6.6)" fill="#ffffff" opacity="${(
          0.35 +
          (i / 8) * 0.65
        ).toFixed(2)}"/>`,
    )
    .join("")}
</svg>`;
}
