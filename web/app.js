"use strict";

const API = (window.FESTAURA_API || "http://127.0.0.1:8080/api").replace(/\/$/, "");
const $ = (id) => document.getElementById(id);

// The token only lives for this browser tab (sessionStorage), so closing the tab signs out.
let token = null;
let me = null;
try { token = sessionStorage.getItem("fa_token"); me = JSON.parse(sessionStorage.getItem("fa_user") || "null"); } catch (e) { /* storage blocked */ }

let allEvents = [];
let myRegistered = new Set();

// ---------- helpers ----------

/** Builds an element; text goes in as textContent, never as HTML, so API data cannot inject markup. */
function el(tag, props = {}, ...children) {
  const node = document.createElement(tag);
  for (const [k, v] of Object.entries(props)) {
    if (k === "class") node.className = v;
    else if (k.startsWith("on")) node.addEventListener(k.slice(2), v);
    else node.setAttribute(k, v);
  }
  for (const c of children) node.append(c instanceof Node ? c : document.createTextNode(c ?? ""));
  return node;
}

function say(text, kind) {
  const b = $("banner");
  b.hidden = !text;
  b.textContent = text || "";
  b.className = kind || "";
}

async function api(path, { method = "GET", body } = {}) {
  const headers = {};
  if (token) headers["Authorization"] = "Bearer " + token;
  if (body !== undefined) headers["Content-Type"] = "application/json";
  let res;
  try {
    res = await fetch(API + path, { method, headers, body: body === undefined ? undefined : JSON.stringify(body) });
  } catch (e) {
    throw new Error("Cannot reach the FestAura server at " + API + ". Is it running?");
  }
  let data = null;
  try { data = await res.json(); } catch (e) { /* empty body */ }
  if (res.status === 401 && token) { signOut(true); }
  if (!res.ok) throw new Error((data && data.error) || "Request failed (" + res.status + ")");
  return data;
}

const when = (e) => (e.date ? e.date + (e.start ? " " + e.start.slice(0, 5) : "") : "Not scheduled");

// ---------- navigation ----------

function show(view) {
  for (const s of document.querySelectorAll("main > section")) s.hidden = s.id !== "view-" + view;
  for (const b of document.querySelectorAll("#nav button")) b.classList.toggle("active", b.dataset.view === view);
  say("");
  if (view === "events") loadEvents();
  if (view === "leaderboard") loadLeaderboard();
  if (view === "me") loadMe();
  if (view === "analytics") loadAnalytics();
}

function renderAccount() {
  $("who").textContent = me ? me.name + " (" + String(me.role).replace("_", " ").toLowerCase() + ")" : "";
  $("login-btn").hidden = !!me;
  $("logout-btn").hidden = !me;
  $("nav-me").hidden = !(me && me.role === "PARTICIPANT");
  $("nav-analytics").hidden = !(me && (me.role === "SUPER_ADMIN" || me.role === "EVENT_MANAGER"));
}

function signOut(expired) {
  if (token) api("/logout", { method: "POST" }).catch(() => {});
  token = null; me = null;
  try { sessionStorage.removeItem("fa_token"); sessionStorage.removeItem("fa_user"); } catch (e) { /* ignore */ }
  renderAccount();
  show("events");
  if (expired) say("Your session ended. Please sign in again.", "error");
}

// ---------- events ----------

async function loadEvents() {
  try {
    allEvents = await api("/events");
    if (me && me.role === "PARTICIPANT") {
      const regs = await api("/me/registrations");
      myRegistered = new Set(regs.filter((r) => r.active).map((r) => r.eventId));
    } else {
      myRegistered = new Set();
    }
    const cats = [...new Set(allEvents.map((e) => e.category).filter(Boolean))].sort();
    const sel = $("category");
    const current = sel.value;
    sel.replaceChildren(el("option", { value: "" }, "All categories"), ...cats.map((c) => el("option", { value: c }, c)));
    sel.value = cats.includes(current) ? current : "";
    renderEvents();
  } catch (e) { say(e.message, "error"); }
}

function renderEvents() {
  const q = $("search").value.trim().toLowerCase();
  const cat = $("category").value;
  const list = allEvents.filter((e) =>
    (!cat || e.category === cat) &&
    (!q || [e.name, e.description, e.venue].some((t) => (t || "").toLowerCase().includes(q))));
  $("event-list").replaceChildren(...(list.length ? list.map(eventCard) : [el("p", { class: "muted" }, "No events match.")]));
}

function eventCard(e) {
  const card = el("div", { class: "card" },
    el("h3", {}, e.name),
    el("div", {}, el("span", { class: "tag" }, e.statusLabel), " ", el("span", { class: "tag" }, e.category || "Uncategorised")),
    el("p", { class: "meta" }, when(e) + (e.venue ? " at " + e.venue : "")),
    el("p", { class: "meta" }, e.teamType + (e.teamType === "SOLO" ? "" : " (" + e.minTeamSize + "-" + e.maxTeamSize + ")")
      + " | fee " + (Number(e.entryFee) > 0 ? "Rs " + e.entryFee : "free") + " | " + e.registered + "/" + e.maxParticipants + " registered"));
  if (me && me.role === "PARTICIPANT" && e.status === "REG_OPEN") {
    const mine = myRegistered.has(e.eventId);
    card.append(el("button", { class: mine ? "secondary" : "", onclick: () => toggleRegistration(e, mine) },
      mine ? "Cancel registration" : "Register"));
  }
  return card;
}

async function toggleRegistration(e, registered) {
  try {
    await api("/events/" + e.eventId + "/register", { method: registered ? "DELETE" : "POST" });
    say(registered ? "Registration cancelled." : "You are registered for " + e.name + ".", "ok");
    await loadEvents();
  } catch (err) { say(err.message, "error"); }
}

// ---------- leaderboard, certificates ----------

async function loadLeaderboard() {
  try {
    const rows = await api("/leaderboard");
    const body = document.querySelector("#leaderboard tbody");
    body.replaceChildren(...(rows.length ? rows.map((r) => el("tr", {},
      el("td", {}, r.rank), el("td", {}, r.college), el("td", {}, r.points),
      el("td", {}, r.firsts + " / " + r.seconds + " / " + r.thirds), el("td", {}, r.attended)))
      : [el("tr", {}, el("td", { colspan: 5 }, "No scores yet."))]));
  } catch (e) { say(e.message, "error"); }
}

$("verify-form").addEventListener("submit", async (ev) => {
  ev.preventDefault();
  const out = $("verify-result");
  out.className = "";
  try {
    const c = await api("/certificates/" + encodeURIComponent($("cert-code").value.trim()));
    const place = ({ 1: "First", 2: "Second", 3: "Third" })[c.position] || "Position " + c.position;
    out.textContent = "Valid certificate: " + c.holder + " - " + place + " place in " + c.event
      + (c.issuedAt ? " (issued " + String(c.issuedAt).slice(0, 10) + ")" : "");
    out.className = "ok";
  } catch (e) { out.textContent = e.message; out.className = "error"; }
});

// ---------- participant area ----------

async function loadMe() {
  try {
    const [recs, regs] = await Promise.all([api("/me/recommendations"), api("/me/registrations")]);
    $("recommendations").replaceChildren(...(recs.length ? recs.map((r) => el("div", { class: "card" },
      el("h3", {}, r.eventName), el("p", { class: "meta" }, r.category),
      el("p", { class: "stat" }, Math.round(r.score * 100) + "%"), el("p", { class: "meta" }, "match")))
      : [el("p", { class: "muted" }, "No open events to recommend right now.")]));
    document.querySelector("#registrations tbody").replaceChildren(...(regs.length ? regs.map((r) => el("tr", {},
      el("td", {}, r.event), el("td", {}, r.category || ""), el("td", {}, r.date || "Not scheduled"),
      el("td", {}, r.venue || ""), el("td", {}, r.active ? "Registered" : "Cancelled")))
      : [el("tr", {}, el("td", { colspan: 5 }, "You have not registered for anything yet."))]));
  } catch (e) { say(e.message, "error"); }
}

// ---------- analytics (admin, event manager) ----------

async function loadAnalytics() {
  try {
    const s = await api("/analytics");
    const stat = (n, label) => el("div", { class: "card" }, el("div", { class: "stat" }, n), el("div", { class: "meta" }, label));
    $("stat-cards").replaceChildren(
      stat(s.counts.registrations, "Registrations"), stat(s.counts.entriesGranted, "Entries granted"),
      stat(s.counts.entriesLastHour, "Entries, last hour"), stat(s.counts.entriesDenied, "Entries denied"));
    const max = Math.max(1, ...s.trend.map((d) => d.registrations));
    $("trend").replaceChildren(...s.trend.map((d) => {
      const bar = el("div", { title: d.day + ": " + d.registrations }, el("span", {}, d.registrations));
      bar.style.height = Math.max(4, Math.round((d.registrations / max) * 100)) + "%";
      return bar;
    }));
    document.querySelector("#fill tbody").replaceChildren(...s.topEvents.map((e) => el("tr", {},
      el("td", {}, e.event), el("td", {}, e.registered), el("td", {}, e.capacity))));
  } catch (e) { say(e.message, "error"); }
}

// ---------- sign-in animation: the logo pops in with rings and sparks ----------

const WELCOME_MS = 2300;
const SPARK_COLOURS = ["#f7941d", "#f59f2e", "#e77223", "#5aa0ff", "#1f6fd0", "#ffffff"];
let welcomeTimer = null;

function playWelcome(name) {
  const overlay = $("welcome");
  const logo = window.FESTAURA_LOGO;
  if (logo) { $("welcome-logo").src = logo; $("brand-logo").src = logo; }

  const text = $("welcome-text");
  text.replaceChildren(document.createTextNode("Welcome, "), el("strong", {}, name || "friend"));

  // restart the CSS animations every time by re-creating the animated nodes
  const sparks = $("sparks");
  sparks.replaceChildren();
  const count = 16;
  for (let i = 0; i < count; i++) {
    const angle = (i / count) * Math.PI * 2 + Math.random() * 0.3;
    const dist = 110 + Math.random() * 90;
    const s = el("span");
    s.style.setProperty("--dx", Math.round(Math.cos(angle) * dist) + "px");
    s.style.setProperty("--dy", Math.round(Math.sin(angle) * dist) + "px");
    s.style.setProperty("--d", (Math.random() * 0.25).toFixed(2) + "s");
    s.style.setProperty("--c", SPARK_COLOURS[i % SPARK_COLOURS.length]);
    sparks.append(s);
  }
  const fresh = overlay.cloneNode(true);       // a clone restarts every animation inside it
  overlay.replaceWith(fresh);

  clearTimeout(welcomeTimer);
  fresh.classList.remove("leaving");
  fresh.hidden = false;
  const close = () => {
    clearTimeout(welcomeTimer);
    fresh.classList.add("leaving");
    setTimeout(() => { fresh.hidden = true; fresh.classList.remove("leaving"); }, 450);
  };
  fresh.addEventListener("click", close);       // tap anywhere to skip
  welcomeTimer = setTimeout(close, WELCOME_MS);
}

// ---------- sign in ----------

$("login-btn").addEventListener("click", () => { $("login-error").textContent = ""; $("login-dialog").showModal(); });
$("login-cancel").addEventListener("click", () => $("login-dialog").close());
$("logout-btn").addEventListener("click", () => signOut(false));
$("login-form").addEventListener("submit", async (ev) => {
  ev.preventDefault();
  try {
    const res = await api("/login", { method: "POST", body: { email: $("email").value, password: $("password").value } });
    token = res.token; me = res.user;
    try { sessionStorage.setItem("fa_token", token); sessionStorage.setItem("fa_user", JSON.stringify(me)); } catch (e) { /* ignore */ }
    $("password").value = "";
    $("login-dialog").close();
    renderAccount();
    show("events");
    playWelcome(me.name);
  } catch (e) { $("login-error").textContent = e.message; }
});

for (const b of document.querySelectorAll("#nav button")) b.addEventListener("click", () => show(b.dataset.view));
$("search").addEventListener("input", renderEvents);
$("category").addEventListener("change", renderEvents);

renderAccount();
show("events");
