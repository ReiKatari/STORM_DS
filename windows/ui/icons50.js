/* STORM Unified 50 Unique Multi-Color Collection Icons (Law 61 / Law 74) */
(function () {
  "use strict";

  const p = (d, c, extra) =>
    `<svg viewBox="0 0 24 24" fill="var(--ico-${c})" fill-opacity="0.18" stroke="var(--ico-${c})" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round"${extra || ""}>${d}</svg>`;

  const ICONS = [
    { id: "sword", name: "Sword", svg: p('<path d="M14.5 17.5L3 6V3h3l11.5 11.5"/><path d="M13 19l6-6"/><path d="M16 16l4 4"/><path d="M19 21l2-2"/>', "rose") },
    { id: "shield", name: "Shield", svg: p('<path d="M12 22s8-4 8-10V5l-8-3-8 3v7c0 6 8 10 8 10z"/>', "sky") },
    { id: "crown", name: "Crown", svg: p('<path d="M2 18h20l-2-11-5 4-3-6-3 6-5-4-2 11z"/><path d="M4 21h16"/>', "amber") },
    { id: "star", name: "Star", svg: p('<polygon points="12 2 15.09 8.26 22 9.27 17 14.14 18.18 21.02 12 17.77 5.82 21.02 7 14.14 2 9.27 8.91 8.26 12 2"/>', "amber") },
    { id: "flame", name: "Flame", svg: p('<path d="M8.5 14.5A2.5 2.5 0 0 0 11 12c0-1.38-.5-2-1-3-1.07-2.14-.22-4.05 2-6 .5 2.5 2 4.9 4 6.5 2 1.6 3 3.5 3 5.5a7 7 0 1 1-14 0c0-1.15.43-2.29 1-3a2.5 2.5 0 0 0 2.5 2.5z"/>', "orange") },
    { id: "trophy", name: "Trophy", svg: p('<path d="M6 9H4.5a2.5 2.5 0 0 1 0-5H6"/><path d="M18 9h1.5a2.5 2.5 0 0 0 0-5H18"/><path d="M4 22h16"/><path d="M10 14.66V17c0 .55-.47.98-.97 1.21C7.85 18.75 7 20.24 7 22"/><path d="M14 14.66V17c0 .55.47.98.97 1.21C16.15 18.75 17 20.24 17 22"/><path d="M18 2H6v7a6 6 0 0 0 12 0V2z"/>', "amber") },
    { id: "gamepad", name: "Gamepad", svg: p('<rect x="2" y="6" width="20" height="12" rx="4"/><path d="M6 12h4M8 10v4"/><circle cx="15" cy="13" r="1"/><circle cx="18" cy="11" r="1"/>', "violet") },
    { id: "heart", name: "Heart", svg: p('<path d="M20.84 4.61a5.5 5.5 0 0 0-7.78 0L12 5.67l-1.06-1.06a5.5 5.5 0 0 0-7.78 7.78l1.06 1.06L12 21.23l7.78-7.78 1.06-1.06a5.5 5.5 0 0 0 0-7.78z"/>', "pink") },
    { id: "skull", name: "Skull", svg: p('<circle cx="9" cy="12" r="1"/><circle cx="15" cy="12" r="1"/><path d="M8 20v2h8v-2"/><path d="M12.5 17l-.5-1-.5 1h1z"/><path d="M16 20a2 2 0 0 0 1.56-3.25 8 8 0 1 0-11.12 0A2 2 0 0 0 8 20"/>', "teal") },
    { id: "dragon", name: "Dragon", svg: p('<path d="M4 19l4-5 3 2 4-6 3 1 2-5-4-2-4 3-3-2-5 5z"/><path d="M14 14l2 5h4"/><circle cx="15" cy="7" r="1"/>', "emerald") },
    { id: "rocket", name: "Rocket", svg: p('<path d="M4.5 16.5c-1.5 1.26-2 5-2 5s3.74-.5 5-2c.71-.84.7-2.13-.09-2.91a2.18 2.18 0 0 0-2.91-.09z"/><path d="M12 15l-3-3a22 22 0 0 1 2-3.95A12.88 12.88 0 0 1 22 2c0 2.72-.78 7.5-6 11a22.35 22.35 0 0 1-4 2z"/><path d="M9 12H4s.55-3.03 2-4c1.62-1.08 5 0 5 0"/><path d="M12 15v5s3.03-.55 4-2c1.08-1.62 0-5 0-5"/>', "cyan") },
    { id: "crystal", name: "Crystal", svg: p('<polygon points="12 2 19 9 12 22 5 9 12 2"/><path d="M5 9h14"/><path d="M12 2v20"/>', "indigo") },
    { id: "bolt", name: "Bolt", svg: p('<polygon points="13 2 3 14 12 14 11 22 21 10 12 10 13 2"/>', "amber") },
    { id: "book", name: "Book", svg: p('<path d="M4 19.5A2.5 2.5 0 0 1 6.5 17H20"/><path d="M6.5 2H20v20H6.5A2.5 2.5 0 0 1 4 19.5v-15A2.5 2.5 0 0 1 6.5 2z"/>', "teal") },
    { id: "compass", name: "Compass", svg: p('<circle cx="12" cy="12" r="10"/><polygon points="16.24 7.76 14.12 14.12 7.76 16.24 9.88 9.88 16.24 7.76"/>', "sky") },
    { id: "castle", name: "Castle", svg: p('<path d="M3 21h18"/><path d="M5 21V9l3-2 4 2 4-2 3 2v12"/><path d="M10 21v-4a2 2 0 1 1 4 0v4"/><path d="M5 5V3h2v2h2V3h2v2M13 5V3h2v2h2V3h2v2"/>', "indigo") },
    { id: "wand", name: "Wand", svg: p('<path d="M15 4V2M15 16v-2M8 9h2M20 9h2M17.8 11.8L19 13M17.8 6.2L19 5M3 21l9-9M12.2 6.2L11 5"/>', "violet") },
    { id: "potion", name: "Potion", svg: p('<path d="M9 3h6"/><path d="M10 3v5l-5 9a3 3 0 0 0 2.6 4.5h8.8A3 3 0 0 0 19 17l-5-9V3"/><path d="M7.5 15h9"/>', "pink") },
    { id: "chest", name: "Chest", svg: p('<rect x="3" y="8" width="18" height="12" rx="2"/><path d="M3 12h18"/><path d="M12 10v4"/><path d="M5 8V6a4 4 0 0 1 4-4h6a4 4 0 0 1 4 4v2"/>', "orange") },
    { id: "key", name: "Key", svg: p('<circle cx="7.5" cy="15.5" r="4.5"/><path d="M21 2l-9.6 9.6"/><path d="M15.5 7.5l3 3L22 7l-3-3"/>', "amber") },
    { id: "ghost", name: "Ghost", svg: p('<path d="M9 10h.01M15 10h.01M12 2a8 8 0 0 0-8 8v12l3-3 2.5 2.5L12 19l2.5 2.5L17 19l3 3V10a8 8 0 0 0-8-8z"/>', "cyan") },
    { id: "alien", name: "Alien", svg: p('<path d="M12 2C7 2 4 6 4 10c0 5 4 12 8 12s8-7 8-12c0-4-3-8-8-8z"/><ellipse cx="9" cy="12" rx="1.6" ry="2.2"/><ellipse cx="15" cy="12" rx="1.6" ry="2.2"/>', "lime") },
    { id: "car", name: "Racing", svg: p('<path d="M5 17H3v-5l2-5h14l2 5v5h-2"/><circle cx="7" cy="17" r="2"/><circle cx="17" cy="17" r="2"/><path d="M9 17h6M4 12h16"/>', "rose") },
    { id: "ball", name: "Sports", svg: p('<circle cx="12" cy="12" r="10"/><path d="M2 12h20"/><path d="M12 2a15.3 15.3 0 0 1 4 10 15.3 15.3 0 0 1-4 10 15.3 15.3 0 0 1-4-10 15.3 15.3 0 0 1 4-10z"/>', "emerald") },
    { id: "fist", name: "Fighting", svg: p('<path d="M18 11V7a2 2 0 0 0-4 0M14 10V5a2 2 0 0 0-4 0v5M10 10V6a2 2 0 0 0-4 0v6a6 6 0 0 0 12 0v-1z"/>', "orange") },
    { id: "music", name: "Music", svg: p('<path d="M9 18V5l12-2v13"/><circle cx="6" cy="18" r="3"/><circle cx="18" cy="16" r="3"/>', "pink") },
    { id: "clock", name: "Time", svg: p('<circle cx="12" cy="12" r="10"/><polyline points="12 6 12 12 16 14"/>', "sky") },
    { id: "flag", name: "Flag", svg: p('<path d="M4 15s1-1 4-1 5 2 8 2 4-1 4-1V3s-1 1-4 1-5-2-8-2-4 1-4 1z"/><line x1="4" y1="22" x2="4" y2="15"/>', "rose") },
    { id: "medal", name: "Medal", svg: p('<circle cx="12" cy="15" r="6"/><path d="M8.5 9L6 2h12l-2.5 7"/><path d="M12 12v3l2 1"/>', "amber") },
    { id: "diamond", name: "Diamond", svg: p('<path d="M6 3h12l4 6-10 12L2 9l4-6z"/><path d="M2 9h20"/><path d="M12 21L8 9l4-6 4 6-4 12z"/>', "cyan") },
    { id: "puzzle", name: "Puzzle", svg: p('<path d="M19 10h-2a2 2 0 1 1 0-4h2V4a1 1 0 0 0-1-1h-4v2a2 2 0 1 1-4 0V3H6a1 1 0 0 0-1 1v4h2a2 2 0 1 1 0 4H5v8a1 1 0 0 0 1 1h12a1 1 0 0 0 1-1v-4h-2a2 2 0 1 1 0-4h2v-2z"/>', "violet") },
    { id: "dice", name: "Dice", svg: p('<rect x="3" y="3" width="18" height="18" rx="3"/><circle cx="8" cy="8" r="1"/><circle cx="16" cy="8" r="1"/><circle cx="12" cy="12" r="1"/><circle cx="8" cy="16" r="1"/><circle cx="16" cy="16" r="1"/>', "indigo") },
    { id: "joystick", name: "Joystick", svg: p('<circle cx="12" cy="6" r="3"/><line x1="12" y1="9" x2="12" y2="15"/><rect x="4" y="15" width="16" height="6" rx="2"/>', "rose") },
    { id: "cartridge", name: "Cartridge", svg: p('<path d="M5 4h14v16H5z"/><rect x="8" y="7" width="8" height="6" rx="1"/><path d="M7 20v2M10 20v2M14 20v2M17 20v2"/>', "teal") },
    { id: "disc", name: "Disc", svg: p('<circle cx="12" cy="12" r="10"/><circle cx="12" cy="12" r="3"/><path d="M12 2a10 10 0 0 1 10 10"/>', "sky") },
    { id: "arcade", name: "Arcade", svg: p('<path d="M5 3h14l1 7H4l1-7z"/><rect x="6" y="10" width="12" height="5" rx="1"/><path d="M4 15h16l-1 6H5l-1-6z"/>', "violet") },
    { id: "tv", name: "CRT TV", svg: p('<rect x="2" y="6" width="20" height="14" rx="2"/><path d="M8 2l4 4 4-4"/><circle cx="19" cy="11" r="0.8"/><circle cx="19" cy="15" r="0.8"/>', "cyan") },
    { id: "headphones", name: "Audio", svg: p('<path d="M3 18v-6a9 9 0 0 1 18 0v6"/><path d="M21 19a2 2 0 0 1-2 2h-1a2 2 0 0 1-2-2v-3a2 2 0 0 1 2-2h3zM3 19a2 2 0 0 0 2 2h1a2 2 0 0 0 2-2v-3a2 2 0 0 0-2-2H3z"/>', "emerald") },
    { id: "palette", name: "Palette", svg: p('<circle cx="13.5" cy="6.5" r=".5"/><circle cx="17.5" cy="10.5" r=".5"/><circle cx="8.5" cy="7.5" r=".5"/><circle cx="6.5" cy="12.5" r=".5"/><path d="M12 2C6.5 2 2 6.5 2 12s4.5 10 10 10c.93 0 1.65-.75 1.65-1.69 0-.44-.18-.84-.44-1.12a1.64 1.64 0 0 1-.44-1.12c0-.92.75-1.67 1.67-1.67h2c3.05 0 5.56-2.5 5.56-5.55C22 6.01 17.46 2 12 2z"/>', "pink") },
    { id: "camera", name: "Camera", svg: p('<path d="M23 19a2 2 0 0 1-2 2H3a2 2 0 0 1-2-2V8a2 2 0 0 1 2-2h4l2-3h6l2 3h4a2 2 0 0 1 2 2z"/><circle cx="12" cy="13" r="4"/>', "sky") },
    { id: "film", name: "Video", svg: p('<rect x="2" y="2" width="20" height="20" rx="2.18"/><line x1="7" y1="2" x2="7" y2="22"/><line x1="17" y1="2" x2="17" y2="22"/><line x1="2" y1="12" x2="22" y2="12"/><line x1="2" y1="7" x2="7" y2="7"/><line x1="2" y1="17" x2="7" y2="17"/><line x1="17" y1="17" x2="22" y2="17"/><line x1="17" y1="7" x2="22" y2="7"/>', "violet") },
    { id: "bookmark", name: "Bookmark", svg: p('<path d="M19 21l-7-5-7 5V5a2 2 0 0 1 2-2h10a2 2 0 0 1 2 2z"/>', "amber") },
    { id: "folder", name: "Folder", svg: p('<path d="M22 19a2 2 0 0 1-2 2H4a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2h5l2 3h9a2 2 0 0 1 2 2z"/>', "orange") },
    { id: "layers", name: "Layers", svg: p('<polygon points="12 2 2 7 12 12 22 7 12 2"/><polyline points="2 17 12 22 22 17"/><polyline points="2 12 12 17 22 12"/>', "indigo") },
    { id: "globe", name: "World", svg: p('<circle cx="12" cy="12" r="10"/><line x1="2" y1="12" x2="22" y2="12"/><path d="M12 2a15.3 15.3 0 0 1 4 10 15.3 15.3 0 0 1-4 10 15.3 15.3 0 0 1-4-10 15.3 15.3 0 0 1 4-10z"/>', "emerald") },
    { id: "spark", name: "Sparkle", svg: p('<path d="M12 3l1.8 5.2L19 10l-5.2 1.8L12 17l-1.8-5.2L5 10l5.2-1.8L12 3z"/><path d="M5 3l.8 2.2L8 6l-2.2.8L5 9l-.8-2.2L2 6l2.2-.8L5 3z"/>', "amber") },
    { id: "target", name: "Target", svg: p('<circle cx="12" cy="12" r="10"/><circle cx="12" cy="12" r="6"/><circle cx="12" cy="12" r="2"/>', "rose") },
    { id: "radar", name: "Radar", svg: p('<path d="M19.07 4.93A10 10 0 0 0 6.99 3.34"/><path d="M4 6h.01"/><path d="M2.29 9.62A10 10 0 1 0 21.31 8.35"/><path d="M16.24 7.76A6 6 0 1 0 8.23 16.67"/><path d="M12 18h.01"/><circle cx="12" cy="12" r="2"/><path d="M13.41 10.59L19 5"/>', "lime") },
    { id: "moon", name: "Moon", svg: p('<path d="M21 12.79A9 9 0 1 1 11.21 3 7 7 0 0 0 21 12.79z"/>', "indigo") },
    { id: "sun", name: "Sun", svg: p('<circle cx="12" cy="12" r="5"/><line x1="12" y1="1" x2="12" y2="3"/><line x1="12" y1="21" x2="12" y2="23"/><line x1="4.22" y1="4.22" x2="5.64" y2="5.64"/><line x1="18.36" y1="18.36" x2="19.78" y2="19.78"/><line x1="1" y1="12" x2="3" y2="12"/><line x1="21" y1="12" x2="23" y2="12"/><line x1="4.22" y1="19.78" x2="5.64" y2="18.36"/><line x1="18.36" y1="5.64" x2="19.78" y2="4.22"/>', "amber") }
  ];

  const BY_ID = {};
  ICONS.forEach((ic) => { BY_ID[ic.id] = ic; });

  window.STORM_ICONS_50 = ICONS;
  window.getStormIconSvg = function (id) {
    return (BY_ID[id] || BY_ID.star).svg;
  };
})();
