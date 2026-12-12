const invoke = window.__TAURI__?.core?.invoke?.bind(window.__TAURI__.core);
const $ = (selector) => document.querySelector(selector);
const state = { settings: null, versions: [], runtimes: [], currentPage: "home", gameRunning: false, checkingGame: false };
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
    const choices = [...menu.querySelectorAll(".dropdown-option:not(:disabled)")];
    const index = choices.indexOf(document.activeElement);
    if (event.key === "Escape") { event.preventDefault(); closeDropdowns(); trigger.focus(); }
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
    username: $("#username").value.trim() || "Player",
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
  $("#username").value = settings.username || "Player";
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

async function boot() {
  if (!invoke) return toast("Tauri runtime missing. Start this screen with Aether Launcher.");
  try {
    const data = await invoke("get_launcher_state");
    renderVersions(data.versions, data.settings.versionId);
    renderRuntimes(data.runtimes, data.settings.javaPath);
    applySettings(data.settings);
    setGameRunning(data.gameRunning);
    renderServers(data.servers);
    $("#about-version").textContent = data.clientVersion;
    $("#about-java").textContent = data.selectedJavaLabel || "No Java 17+ runtime found";
    $("#install-path").textContent = data.gameDir;
    $("#install-status").textContent = data.installProblems.length
      ? "Needs attention: " + data.installProblems.join(" · ")
      : data.modCount + " mods detected · runtime files ready";
    if (!data.runtimes.length) toast("Install Java 17 or newer, then reopen the launcher.");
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
for (const selector of ["#java-select", "#res-width", "#res-height", "#username", "#safe-mode", "#jvm-args", "#version-select"]) {
  $(selector).addEventListener("change", queueSave);
}
$("#ram-range").addEventListener("input", (event) => { paintRam(event.target.value); queueSave(); });
$("#resolution-preset").addEventListener("change", (event) => {
  const [width, height] = event.target.value.split("x");
  if (width) $("#res-width").value = width;
  if (height) $("#res-height").value = height;
  queueSave();
});
$("#launch").addEventListener("click", () => state.gameRunning ? stopGame() : launch());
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
    versionId: "1.8.9-fabric", renderer: "opengl", javaPath: state.runtimes.find((runtime) => runtime.major === 17)?.path || state.runtimes[0]?.path || "",
    heapMb: 2048, width: 854, height: 480, username: "Player", safeMode: false, extraJvmArgs: "",
  });
  await persistSettings(true);
});
$("#verify-install").addEventListener("click", async () => {
  try {
    const result = await invoke("verify_install");
    $("#install-status").textContent = result.problems.length ? result.problems.join(" · ") : result.modCount + " mods detected · runtime files ready";
  } catch (error) { toast("Verification failed: " + error); }
});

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
