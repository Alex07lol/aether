const invoke = window.__TAURI__?.core?.invoke?.bind(window.__TAURI__.core);
const $ = (selector) => document.querySelector(selector);
const state = {
  settings: null, versions: [], runtimes: [], currentPage: "home", gameRunning: false,
  checkingGame: false, installingClient: false, offlineName: "Player", onlineName: null,
  onlineId: null, remembered: false, signingIn: false, microsoftAccounts: {}, offlineAccounts: [],
};
let saveTimer;
let toastTimer;

function toast(message) {
  const box = $("#toast");
  box.textContent = message;
  box.classList.add("visible");
  clearTimeout(toastTimer);
  toastTimer = setTimeout(() => box.classList.remove("visible"), 3200);
}

function closeDropdowns() {
  document.querySelectorAll(".dropdown.open").forEach((dropdown) => {
    dropdown.classList.remove("open", "drop-up");
    dropdown.querySelector(".dropdown-trigger").setAttribute("aria-expanded", "false");
    dropdown.querySelector(".dropdown-menu").hidden = true;
  });
}

function syncDropdown(id) {
  const select = document.getElementById(id);
  const dropdown = select.closest(".dropdown");
  const menu = dropdown.querySelector(".dropdown-menu");
  const label = dropdown.querySelector(".dropdown-label");
  menu.replaceChildren();
  label.textContent = select.selectedOptions[0]?.textContent || (id === "java-select" ? "No Java runtime found" : "Choose a version");
  const trigger = dropdown.querySelector(".dropdown-trigger");
  const name = id === "version-select" ? "Game version" : id === "java-select" ? "Java runtime" : "Resolution presets";
  trigger.setAttribute("aria-label", name + ": " + label.textContent);
  for (const option of select.options) {
    const item = document.createElement("button");
    item.type = "button";
    item.className = "dropdown-option";
    item.setAttribute("role", "option");
    item.setAttribute("aria-selected", String(option.selected));
    item.textContent = option.textContent;
    item.disabled = option.disabled;
    item.addEventListener("click", () => {
      select.value = option.value;
      syncDropdown(id);
      closeDropdowns();
      dropdown.querySelector(".dropdown-trigger").focus();
      select.dispatchEvent(new Event("change", { bubbles: true }));
    });
    menu.append(item);
  }
}

function openDropdown(dropdown, direction = 0) {
  closeDropdowns();
  const menu = dropdown.querySelector(".dropdown-menu");
  if (!menu.children.length) return;
  menu.hidden = false;
  dropdown.classList.add("open");
  dropdown.querySelector(".dropdown-trigger").setAttribute("aria-expanded", "true");
  const roomBelow = window.innerHeight - dropdown.getBoundingClientRect().bottom;
  if (roomBelow < Math.min(menu.scrollHeight + 8, 220)) dropdown.classList.add("drop-up");
  if (direction) {
    const choices = [...menu.querySelectorAll(".dropdown-option:not(:disabled)")];
    const selected = choices.findIndex((item) => item.getAttribute("aria-selected") === "true");
    const next = choices[Math.max(0, Math.min(choices.length - 1, selected + direction))] || choices[0];
    next?.focus();
  }
}

document.querySelectorAll(".dropdown").forEach((dropdown) => {
  const trigger = dropdown.querySelector(".dropdown-trigger");
  const menu = dropdown.querySelector(".dropdown-menu");
  trigger.addEventListener("click", () => dropdown.classList.contains("open") ? closeDropdowns() : openDropdown(dropdown));
  trigger.addEventListener("keydown", (event) => {
    if (["ArrowDown", "ArrowUp", "Enter", " "].includes(event.key)) {
      event.preventDefault();
      openDropdown(dropdown, event.key === "ArrowUp" ? -1 : 1);
    }
  });
  menu.addEventListener("keydown", (event) => {
    if (event.key === "Escape") { event.preventDefault(); closeDropdowns(); trigger.focus(); return; }
    if (event.target.matches("input, textarea, select")) return;
    const choices = [...menu.querySelectorAll(".dropdown-option:not(:disabled)")];
    const index = choices.indexOf(document.activeElement);
    if (event.key === "ArrowDown" || event.key === "ArrowUp") {
      event.preventDefault();
      choices[Math.max(0, Math.min(choices.length - 1, index + (event.key === "ArrowDown" ? 1 : -1)))]?.focus();
    }
    if (event.key === "Home" || event.key === "End") {
      event.preventDefault();
      choices[event.key === "Home" ? 0 : choices.length - 1]?.focus();
    }
  });
});
document.addEventListener("pointerdown", (event) => {
  if (!event.target.closest(".dropdown")) closeDropdowns();
});
document.addEventListener("keydown", (event) => { if (event.key === "Escape") closeDropdowns(); });

function switchPage(name) {
  closeDropdowns();
  state.currentPage = name;
  document.querySelectorAll(".page").forEach((page) => page.classList.toggle("active", page.id === "page-" + name));
  document.querySelectorAll(".nav-button").forEach((button) => button.classList.toggle("active", button.dataset.page === name));
}

function setGameRunning(running, message = running ? "Minecraft is running." : "Ready to launch") {
  state.gameRunning = running;
  const button = $("#launch");
  button.textContent = running ? "Stop game" : "Launch";
  button.classList.toggle("stop-button", running);
  $("#home-status").textContent = message;
}

function currentSettings() {
  return {
    versionId: $("#version-select").value || "1.8.9-fabric",
    renderer: document.querySelector(".segmented button.active")?.dataset.renderer || "opengl",
    javaPath: $("#java-select").value,
    heapMb: Number($("#ram-range").value || 2048),
    width: Number($("#res-width").value || 854),
    height: Number($("#res-height").value || 480),
    username: state.offlineName || "Player",
    safeMode: $("#safe-mode").checked,
    extraJvmArgs: $("#jvm-args").value.trim(),
  };
}

function paintRam(value) {
  const range = $("#ram-range");
  range.value = value;
  const percent = ((Number(value) - Number(range.min)) / (Number(range.max) - Number(range.min))) * 100;
  range.style.setProperty("--fill", String(percent) + "%");
  $("#ram-output").textContent = String(value);
}

function renderVersions(versions, selected) {
  const select = $("#version-select");
  select.replaceChildren();
  state.versions = versions;
  for (const version of versions) {
    const option = document.createElement("option");
    option.value = version.id;
    option.textContent = version.label + (version.installed ? "" : " · not installed");
    option.disabled = !version.installed;
    select.append(option);
  }
  if (versions.some((version) => version.id === selected && version.installed)) select.value = selected;
  syncDropdown("version-select");
}

function renderRuntimes(runtimes, selected) {
  const select = $("#java-select");
  select.replaceChildren();
  state.runtimes = runtimes;
  for (const runtime of runtimes) {
    const option = document.createElement("option");
    option.value = runtime.path;
    option.textContent = runtime.label;
    select.append(option);
  }
  if (selected && runtimes.some((runtime) => runtime.path === selected)) select.value = selected;
  syncDropdown("java-select");
}

function applySettings(settings) {
  state.settings = settings;
  if (settings.versionId) $("#version-select").value = settings.versionId;
  document.querySelectorAll(".segmented button").forEach((button) => button.classList.toggle("active", button.dataset.renderer === settings.renderer));
  $("#java-select").value = settings.javaPath || "";
  paintRam(settings.heapMb || 2048);
  $("#res-width").value = settings.width || 854;
  $("#res-height").value = settings.height || 480;
  state.offlineName = settings.username || "Player";
  showAccount(state.onlineName);
  $("#safe-mode").checked = !!settings.safeMode;
  $("#jvm-args").value = settings.extraJvmArgs || "";
  syncDropdown("version-select");
  syncDropdown("java-select");
}

async function persistSettings(showMessage = false) {
  if (!invoke) return;
  const settings = currentSettings();
  try {
    await invoke("save_settings", { settings });
    state.settings = settings;
    if (showMessage) $("#settings-status").textContent = "Settings saved.";
  } catch (error) {
    toast("Could not save settings: " + error);
  }
}

function queueSave() {
  clearTimeout(saveTimer);
  saveTimer = setTimeout(() => persistSettings(), 240);
}

function renderServers(servers) {
  const list = $("#server-list");
  list.replaceChildren();
  $("#server-summary").textContent = servers.length + " saved in-game server" + (servers.length === 1 ? "" : "s") + " · shared servers.dat";
  if (!servers.length) {
    const empty = document.createElement("p");
    empty.className = "server-empty";
    empty.textContent = "No saved servers yet. Add one here, or use Sync with in-game to reload servers.dat.";
    list.append(empty);
    return;
  }
  for (const server of servers) {
    const row = document.createElement("article");
    row.className = "server-row";
    const copy = document.createElement("div");
    const name = document.createElement("h2");
    name.textContent = server.name;
    const host = document.createElement("p");
    host.textContent = server.host;
    copy.append(name, host);
    const play = document.createElement("button");
    play.type = "button";
    play.textContent = "Play";
    play.addEventListener("click", () => launch(server.host));
    row.append(copy, play);
    list.append(row);
  }
}

async function reloadServers() {
  if (!invoke) return;
  try {
    const servers = await invoke("sync_servers");
    renderServers(servers);
    toast("Loaded " + servers.length + " server" + (servers.length === 1 ? "" : "s") + " from the game list.");
  } catch (error) {
    toast("Could not read the in-game server list: " + error);
  }
}

async function launch(serverHost = null) {
  if (state.installingClient) return toast("Wait for the Aether client download to finish.");
  if (state.signingIn) return toast("Finish Microsoft sign-in in your browser first.");
  if (!invoke) return toast("The launcher backend is not available. Start Aether through the Tauri launcher.");
  if (state.gameRunning) return toast("Close the running game before starting another session.");
  const button = $("#launch");
  button.disabled = true;
  $("#home-status").textContent = "Starting Minecraft...";
  try {
    const settings = currentSettings();
    await invoke("save_settings", { settings });
    state.settings = settings;
    await invoke("launch_game", { settings, versionId: $("#version-select").value, serverHost });
    setGameRunning(true, "Minecraft is starting. Stop game to cancel.");
    toast("Minecraft launch started.");
  } catch (error) {
    setGameRunning(false, "Could not start Minecraft.");
    toast(String(error));
  } finally {
    button.disabled = false;
  }
}

async function stopGame() {
  if (!invoke) return;
  const button = $("#launch");
  button.disabled = true;
  $("#home-status").textContent = "Closing Minecraft...";
  try {
    const stopped = await invoke("stop_game");
    setGameRunning(false);
    toast(stopped ? "Minecraft was closed." : "Minecraft has already closed.");
  } catch (error) {
    setGameRunning(true, "Could not close Minecraft.");
    toast(String(error));
  } finally {
    button.disabled = false;
  }
}

const accounts = $("#accounts");
const lastAccount = "aether.lastMicrosoftId";
let refreshTimer;

const HEAD_FALLBACK = "data:image/svg+xml," + encodeURIComponent(
  '<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 8 8" shape-rendering="crispEdges">' +
  '<rect width="8" height="8" fill="#c99875"/>' +
  '<rect width="8" height="1" fill="#3f2a1b"/><rect y="1" width="1" height="2" fill="#3f2a1b"/><rect x="7" y="1" width="1" height="2" fill="#3f2a1b"/>' +
  '<rect x="1" y="4" width="2" height="1" fill="#f4f6f8"/><rect x="5" y="4" width="2" height="1" fill="#f4f6f8"/>' +
  '<rect x="2" y="4" width="1" height="1" fill="#4b3a86"/><rect x="5" y="4" width="1" height="1" fill="#4b3a86"/>' +
  '<rect x="3" y="5" width="2" height="1" fill="#a6745a"/>' +
  '<rect x="2" y="6" width="4" height="1" fill="#6b4534"/><rect x="3" y="6" width="1" height="1" fill="#e8b99a"/><rect x="4" y="6" width="1" height="1" fill="#e8b99a"/>' +
  '<rect x="3" y="7" width="2" height="1" fill="#6b4534"/></svg>'
);

function uuidDashed(id) {
  const hex = String(id || "").toLowerCase().replace(/[^a-f0-9]/g, "");
  if (hex.length !== 32) return "";
  return hex.slice(0, 8) + "-" + hex.slice(8, 12) + "-" + hex.slice(12, 16) + "-" + hex.slice(16, 20) + "-" + hex.slice(20);
}

function makeHead(name, onlineId, size) {
  const img = document.createElement("img");
  img.width = size;
  img.height = size;
  img.alt = "";
  img.draggable = false;
  img.src = HEAD_FALLBACK;
  img.title = name || "";
  const uuid = onlineId ? uuidDashed(onlineId) : "";
  const cleanName = String(name || "").trim();
  const validName = /^[A-Za-z0-9_]{3,16}$/.test(cleanName) && cleanName !== "Player" ? cleanName : "";
  const target = uuid || validName;
  if (!target) return img;
  const px = Math.max(64, size * 2);
  const directUrl = "https://mc-heads.net/avatar/" + encodeURIComponent(target) + "/" + px;
  if (invoke) {
    invoke("fetch_skin_head", { identifier: target, size: px })
      .then((dataUri) => {
        if (dataUri) img.src = dataUri;
      })
      .catch(() => {
        img.onerror = () => { img.onerror = null; img.src = HEAD_FALLBACK; };
        img.src = directUrl;
      });
  } else {
    img.onerror = () => { img.onerror = null; img.src = HEAD_FALLBACK; };
    img.src = directUrl;
  }
  return img;
}

function currentPlayerName() {
  return state.onlineName || state.offlineName || "Player";
}

function setMenuStatus(message) {
  const status = $("#account-menu-status");
  if (status) status.textContent = message || "";
}

function showAccount(name) {
  state.onlineName = name || null;
  const player = currentPlayerName();
  const nameEl = $("#header-account-name");
  if (nameEl) nameEl.textContent = state.signingIn && !state.onlineName ? "Signing in…" : player;
  const skin = $("#header-skin");
  if (skin) skin.replaceChildren(makeHead(player, state.onlineName ? state.onlineId : "", 28));
  const trigger = $("#account-dropdown .dropdown-trigger");
  trigger?.setAttribute("aria-label", "Account menu: " + player);
  const input = $("#offline-name-input");
  if (input && document.activeElement !== input) input.value = state.offlineName || "Player";
  renderAccountList();
}

function renderAccountList() {
  const list = $("#account-list");
  if (!list) return;
  list.replaceChildren();
  const rows = [];
  for (const [id, name] of Object.entries(state.microsoftAccounts)) rows.push({ kind: "microsoft", id, name });
  for (const name of state.offlineAccounts) rows.push({ kind: "offline", id: null, name });
  if (!rows.length) {
    const empty = document.createElement("p");
    empty.className = "account-empty";
    empty.textContent = "No accounts added yet.";
    list.append(empty);
    return;
  }
  for (const account of rows) {
    const row = document.createElement("div");
    row.className = "dropdown-option account-row";
    row.setAttribute("role", "option");
    const current = account.kind === "microsoft"
      ? !!state.onlineName && state.onlineId === account.id
      : !state.onlineName && state.offlineName === account.name;
    row.setAttribute("aria-selected", String(current));
    row.tabIndex = 0;
    row.title = (account.kind === "microsoft" ? "Microsoft" : "Offline") + " account";
    const head = document.createElement("span");
    head.className = "account-row-head";
    head.append(makeHead(account.name, account.kind === "microsoft" ? account.id : "", 22));
    const name = document.createElement("span");
    name.className = "account-row-name";
    name.textContent = account.name;
    const remove = document.createElement("button");
    remove.type = "button";
    remove.className = "account-remove";
    remove.setAttribute("aria-label", "Remove " + account.name);
    remove.title = "Remove " + account.name;
    remove.innerHTML = '<svg width="12" height="12" viewBox="0 0 12 12" aria-hidden="true"><path d="M2.5 2.5l7 7M9.5 2.5l-7 7" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round"/></svg>';
    remove.addEventListener("click", (event) => { event.stopPropagation(); removeAccount(account); });
    row.addEventListener("click", (event) => {
      if (event.target.closest(".account-remove")) return;
      selectAccount(account);
    });
    row.addEventListener("keydown", (event) => {
      if (event.target !== row) return;
      if (event.key === "Enter" || event.key === " ") { event.preventDefault(); selectAccount(account); }
      if (event.key === "Delete" || event.key === "Backspace") { event.preventDefault(); removeAccount(account); }
    });
    row.append(head, name, remove);
    list.append(row);
  }
}

async function refreshAccounts() {
  if (!invoke) return;
  try {
    const [microsoft, offline] = await Promise.all([
      invoke("saved_accounts"),
      invoke("offline_profiles", { name: null }),
    ]);
    state.microsoftAccounts = microsoft || {};
    state.offlineAccounts = (offline || []).map(String);
    renderAccountList();
  } catch (error) {
    toast("Could not load accounts: " + error);
  }
}

async function selectAccount(account) {
  if (state.signingIn) return;
  closeDropdowns();
  if (account.kind === "offline") await chooseOffline(account.name);
  else await signIn(account.id);
}

async function removeAccount(account) {
  if (state.signingIn) return;
  if (account.kind === "offline") {
    try {
      state.offlineAccounts = await invoke("remove_offline_account", { name: account.name });
      if (!state.onlineName && state.offlineName === account.name) {
        state.offlineName = state.offlineAccounts[0] || "Player";
        await persistSettings();
        showAccount(null);
      } else {
        renderAccountList();
      }
      setMenuStatus("Removed offline account " + account.name + ".");
    } catch (error) {
      setMenuStatus(String(error));
      toast(String(error));
    }
    return;
  }
  await signIn("forget:" + account.id);
}

function updateSession(profile) {
  clearTimeout(refreshTimer);
  const [name, id, expires, remembered] = profile || [];
  state.onlineId = id;
  state.remembered = remembered;
  if (remembered) {
    localStorage.setItem(lastAccount, id);
    const delay = Math.max(30000, (expires - 300) * 1000 - Date.now());
    refreshTimer = setTimeout(() => signIn(id, true), delay);
  } else localStorage.removeItem(lastAccount);
  showAccount(name);
}

function progress(message) {
  const status = $("#login-status");
  if (status) status.textContent = message;
  const options = $("#login-options");
  const loginProgress = $("#login-progress");
  const close = $("#accounts-close");
  if (options) options.hidden = !!state.signingIn;
  if (loginProgress) loginProgress.hidden = !state.signingIn;
  if (close) close.disabled = !!state.signingIn;
}

async function signIn(method, automatic = false) {
  if (!invoke || state.signingIn) return;
  const forget = method.startsWith("forget:");
  const dialogFlow = method === "browser" || method === "device";
  state.signingIn = true;
  if (dialogFlow) progress(method === "device" ? "Requesting a device code…" : "Continue in your browser…");
  else if (!automatic) setMenuStatus(forget ? "Removing account…" : "Switching account…");
  showAccount(state.onlineName);
  try {
    const profile = await invoke("microsoft_login", { method, remember: $("#remember-login")?.checked ?? true });
    updateSession(profile);
    await refreshAccounts();
    if (forget) {
      if (dialogFlow) progress("Saved login removed.");
      else { setMenuStatus("Account removed."); toast("Account removed."); }
    } else if (automatic) {
      setMenuStatus("");
    } else if (dialogFlow) {
      accounts.close();
      toast("Signed in as " + profile[0]);
    } else {
      closeDropdowns();
      setMenuStatus("");
      toast("Signed in as " + profile[0]);
    }
  } catch (error) {
    const message = String(error);
    if (dialogFlow) progress(message);
    else if (!automatic) { setMenuStatus(message); toast(message); }
    if (automatic) {
      toast("Could not refresh Microsoft account. Open the account menu to sign in again.");
      if (state.onlineId && state.remembered) refreshTimer = setTimeout(() => signIn(state.onlineId, true), 120000);
    }
  } finally {
    if (dialogFlow) {
      $("#login-link").value = "";
      $("#login-link").hidden = $("#copy-link").hidden = true;
    }
    state.signingIn = false;
    showAccount(state.onlineName);
    if (dialogFlow && accounts.open) progress($("#login-status").textContent);
  }
}

async function chooseOffline(name) {
  if (state.signingIn) return false;
  const clean = (name || "").trim();
  if (!/^[A-Za-z0-9_]{3,16}$/.test(clean)) {
    const message = "Use 3–16 letters, digits or underscores.";
    if (accounts.open) progress(message);
    else { setMenuStatus(message); toast(message); }
    return false;
  }
  try {
    const list = await invoke("offline_profiles", { name: clean });
    state.offlineAccounts = (list || []).map(String);
    await invoke("microsoft_logout");
    state.offlineName = clean;
    updateSession(null);
    await persistSettings();
    await refreshAccounts();
    showAccount(null);
    closeDropdowns();
    setMenuStatus("");
    toast("Offline · " + clean);
    return true;
  } catch (error) {
    const message = String(error);
    if (accounts.open) progress(message);
    else { setMenuStatus(message); toast(message); }
    return false;
  }
}

window.__TAURI__?.event.listen("login-link", ({payload}) => {
  if (!state.signingIn || !payload.startsWith("https://login.microsoftonline.com/consumers/oauth2/v2.0/authorize?")) return;
  progress("Copy this link and paste it into your browser.");
  $("#login-link").hidden = $("#copy-link").hidden = false;
  $("#login-link").value = payload;
  $("#login-link").select();
});
window.__TAURI__?.event.listen("device-code", ({payload}) => {
  if (state.signingIn) progress("Open microsoft.com/devicelogin in your browser and enter " + payload);
});
$("#copy-link").onclick = () => {
  $("#login-link").select();
  progress(document.execCommand("copy") ? "Paste into your browser to sign in." : "Press Ctrl+C to copy.");
};
$("#add-microsoft-account").onclick = async () => {
  if (!invoke) return;
  if (state.signingIn) return toast("Finish the current Microsoft sign-in first.");
  closeDropdowns();
  await refreshAccounts();
  $("#offline-name-input").value = state.offlineName || "Player";
  progress("Sign in to add a Microsoft account.");
  accounts.showModal();
};
$("#add-offline-account").onclick = () => chooseOffline($("#offline-name-input").value);
$("#offline-name-input").addEventListener("keydown", (event) => {
  if (event.key === "Enter") {
    event.preventDefault();
    chooseOffline(event.target.value);
  }
});
$("#offline-name-input").addEventListener("input", () => setMenuStatus(""));
$("#account-dropdown .dropdown-trigger").addEventListener("click", () => {
  const dropdown = $("#account-dropdown");
  if (!dropdown.classList.contains("open")) return;
  const input = $("#offline-name-input");
  if (document.activeElement !== input) input.value = state.offlineName || "Player";
  setMenuStatus("");
  refreshAccounts();
});
$("#browser-login").onclick = () => signIn("browser");
$("#device-login").onclick = () => signIn("device");
$("#cancel-login").onclick = () => invoke("cancel_login");
$("#accounts-close").onclick = () => accounts.close();
accounts.oncancel = event => {
  if (state.signingIn) {event.preventDefault();invoke("cancel_login");}
};

window.__TAURI__?.event.listen("client-progress", ({payload}) => {
  if (!payload) return;
  let text = payload.message;
  if (payload.stage === "download" && payload.total) {
    const mb = (value) => (value / 1048576).toFixed(1);
    text = `${payload.message} ${payload.percent}% (${mb(payload.received)} / ${mb(payload.total)} MB)`;
  }
  const install = $("#install-status");
  if (install) install.textContent = text;
  const home = $("#home-status");
  if (home && payload.stage !== "done") home.textContent = text;
});

async function loadState() {
  const data = await invoke("get_launcher_state");
  state.onlineName = data.onlineProfile?.[0];
  renderVersions(data.versions, data.settings.versionId);
  renderRuntimes(data.runtimes, data.settings.javaPath);
  applySettings(data.settings);
  setGameRunning(data.gameRunning);
  await refreshAccounts();
  if (data.onlineProfile) updateSession(data.onlineProfile);
  else {
    const previous = localStorage.getItem(lastAccount);
    if (previous && Object.hasOwn(state.microsoftAccounts, previous)) await signIn(previous, true);
  }
  renderServers(data.servers);
  $("#about-version").textContent = data.clientVersion;
  $("#about-java").textContent = data.selectedJavaLabel || "No Java 25+ runtime found";
  $("#install-path").textContent = data.gameDir;
  $("#install-status").textContent = data.installing
    ? "Downloading Aether client from GitHub…"
    : data.installProblems.length
      ? "Needs attention: " + data.installProblems.join(" · ")
      : data.modCount + " mods detected · runtime files ready";
  if (data.installing) {
    state.installingClient = true;
    $("#launch").disabled = true;
    $("#home-status").textContent = "Downloading Aether client from GitHub…";
  } else if (!state.installingClient) {
    $("#launch").disabled = false;
  }
  if (data.settings.versionId !== "1.8.9-rust" && !data.runtimes.length && !data.installProblems.length) toast("Install Java 25 or newer, then reopen the launcher.");
  return data;
}

async function ensureClient(force = false) {
  if (!invoke || state.installingClient) return;
  state.installingClient = true;
  const launchButton = $("#launch");
  launchButton.disabled = true;
  $("#home-status").textContent = "Downloading Aether client from GitHub…";
  $("#install-status").textContent = "Downloading Aether client from GitHub…";
  try {
    const result = await invoke("install_client", { force });
    if (result.problems.length) throw new Error(result.problems.join(" · "));
    toast("Aether client is ready.");
  } catch (error) {
    $("#install-status").textContent = "Client install failed: " + error;
    $("#home-status").textContent = "Client download failed.";
    toast("Client download failed: " + error);
  } finally {
    state.installingClient = false;
    try {
      await loadState();
    } catch (error) {
      toast("Could not refresh launcher state: " + error);
    }
    if (!state.installingClient) launchButton.disabled = false;
  }
}

async function boot() {
  if (!invoke) return toast("Tauri runtime missing. Start this screen with Aether Launcher.");
  try {
    const data = await loadState();
    if (data && data.installProblems.length && !data.installing) await ensureClient();
    else if (data && !data.installing) {
      const updateAvailable = await invoke("check_client_update").catch(() => false);
      if (updateAvailable) {
        toast("Updating Aether client to latest release…");
        await ensureClient(true);
      }
    }
  } catch (error) {
    toast("Could not load launcher state: " + error);
  }
}

document.querySelectorAll(".nav-button").forEach((button) => button.addEventListener("click", () => {
  switchPage(button.dataset.page);
  if (button.dataset.page === "servers") reloadServers();
}));
syncDropdown("resolution-preset");
document.querySelectorAll(".segmented button").forEach((button) => button.addEventListener("click", () => {
  document.querySelectorAll(".segmented button").forEach((item) => item.classList.toggle("active", item === button));
  queueSave();
}));
for (const selector of ["#java-select", "#res-width", "#res-height", "#safe-mode", "#jvm-args", "#version-select"]) {
  $(selector).addEventListener("change", queueSave);
}
$("#ram-range").addEventListener("input", (event) => { paintRam(event.target.value); queueSave(); });
$("#resolution-preset").addEventListener("change", (event) => {
  const [width, height] = event.target.value.split("x");
  if (width) $("#res-width").value = width;
  if (height) $("#res-height").value = height;
  queueSave();
});
$("#launch").addEventListener("click", () => {
  if (state.installingClient) return toast("Wait for the Aether client download to finish.");
  state.gameRunning ? stopGame() : launch();
});
$("#sync-servers").addEventListener("click", reloadServers);
$("#add-server").addEventListener("click", async () => {
  const name = $("#server-name").value.trim();
  const host = $("#server-host").value.trim();
  if (!name || !host) return toast("Enter both a server name and address.");
  try {
    const servers = await invoke("add_server", { name, host });
    $("#server-name").value = "";
    $("#server-host").value = "";
    renderServers(servers);
    toast("Server added to the shared in-game list.");
  } catch (error) {
    toast("Could not add server: " + error);
  }
});
$("#reset-settings").addEventListener("click", async () => {
  applySettings({
    versionId: "1.8.9-fabric", renderer: "opengl", javaPath: state.runtimes.find((runtime) => runtime.bundled)?.path || state.runtimes.slice().sort((a, b) => b.major - a.major)[0]?.path || "",
    heapMb: 2048, width: 854, height: 480, username: "Player", safeMode: false, extraJvmArgs: "",
  });
  await persistSettings(true);
});
$("#verify-install").addEventListener("click", async () => {
  try {
    const result = await invoke("verify_install");
    if (result.problems.length) {
      await ensureClient(true);
      return;
    }
    $("#install-status").textContent = result.modCount + " mods detected · runtime files ready";
    toast("Installation looks good.");
  } catch (error) { toast("Verification failed: " + error); }
});
$("#install-client")?.addEventListener("click", () => ensureClient(true));

const currentWindow = window.__TAURI__?.window?.getCurrentWindow?.();
$("#minimize").addEventListener("click", () => currentWindow?.minimize?.());
$("#close").addEventListener("click", () => currentWindow?.close?.());
boot();
setInterval(async () => {
  if (!invoke || !state.gameRunning || state.checkingGame || $("#launch").disabled) return;
  state.checkingGame = true;
  try {
    if (!await invoke("game_status")) setGameRunning(false);
  } catch (error) {
    toast("Could not read game status: " + error);
  } finally {
    state.checkingGame = false;
  }
}, 2000);
