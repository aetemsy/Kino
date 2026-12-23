"use strict";
(() => {
  const TEXT = {
    de: {
      continue: "Weiterschauen", sources: "Deine Filme", search: "Filme suchen", mobile: "Auf dem Android-Gerät", drive: "SSD oder USB-Stick",
      folder: "Ordner", unplugged: "Nicht angeschlossen", password: "Passwort", login: "Anmelden",
      loginHint: "Das Passwort steht in der Kino-App. Am schnellsten geht es mit dem QR-Code.",
      wrong: "Das Passwort stimmt nicht.", locked: "Zu viele Versuche. Warte noch {n} Sekunden.",
      offline: "Kino ist nicht erreichbar", offlineHint: "Ist Kino eingeschaltet, und sind beide Geräte im selben WLAN?",
      retry: "Erneut versuchen", empty: "Hier sind keine Filme", emptyHint: "Kino zeigt Ordner und Videodateien, andere Dateien bleiben ausgeblendet.",
      noSources: "Noch keine Filme freigegeben", noSourcesHint: "Wähle in der Kino-App aus, was du freigeben willst.",
      noHits: "Nichts gefunden", back: "Zurück", logout: "Abmelden", show: "Passwort anzeigen", hide: "Passwort verbergen",
      needsApp: "Diesen Film kann der Browser nicht abspielen. Eine Video-App wie VLC (kostenlos) spielt ihn, ohne ihn herunterzuladen.",
      openVlc: "In VLC öffnen", openInfuse: "In Infuse öffnen", openAndroid: "In Video-App öffnen", openList: "Wiedergabeliste für VLC laden", listHint: "Öffne die geladene Datei mit VLC. Der Film selbst wird nicht heruntergeladen.", remember: "Immer diese App verwenden", getVlc: "VLC installieren",
      tryHere: "Trotzdem hier abspielen", broken: "Der Browser kann diesen Film nicht abspielen",
      noPicture: "Der Browser zeigt bei diesem Film kein Bild", reconnect: "Verbindung wird wiederhergestellt …",
      gone: "Der Film ist nicht mehr erreichbar. Ist die SSD noch angeschlossen?", next: "Als Nächstes: {n}", otherApp: "Andere App",
      remove: "Aus „Weiterschauen“ entfernen", restart: "Von vorn abspielen", resume: "Bei {n} fortsetzen", opened: "Öffnet sich nichts? Dann fehlt die App: {n}",
    },
    en: {
      continue: "Continue watching", sources: "Your films", search: "Search films", mobile: "On the Android device", drive: "SSD or USB drive",
      folder: "Folder", unplugged: "Not connected", password: "Password", login: "Sign in",
      loginHint: "The password is shown in the Kino app. The QR code is the quickest way in.",
      wrong: "That password isn't right.", locked: "Too many attempts. Wait {n} more seconds.",
      offline: "Can't reach Kino", offlineHint: "Is Kino turned on, and are both devices on the same Wi-Fi?",
      retry: "Try again", empty: "No films here", emptyHint: "Kino shows folders and video files, and hides everything else.",
      noSources: "No films shared yet", noSourcesHint: "Choose what to share in the Kino app.",
      noHits: "Nothing found", back: "Back", logout: "Sign out", show: "Show password", hide: "Hide password",
      needsApp: "The browser can't play this film. A video app such as VLC (free) plays it without downloading it.",
      openVlc: "Open in VLC", openInfuse: "Open in Infuse", openAndroid: "Open in video app", openList: "Get playlist for VLC", listHint: "Open the downloaded file with VLC. The film itself isn't downloaded.", remember: "Always use this app", getVlc: "Install VLC",
      tryHere: "Play here anyway", broken: "The browser can't play this film",
      noPicture: "The browser shows no picture for this film", reconnect: "Reconnecting …",
      gone: "The film is no longer available. Is the SSD still connected?", next: "Up next: {n}", otherApp: "Other app",
      remove: "Remove from Continue watching", restart: "Play from the beginning", resume: "Resume at {n}", opened: "Nothing opens? Then this app is missing: {n}",
    },
  };
  const lang = (navigator.languages || [navigator.language]).some((l) => /^de/i.test(l)) &&
    !/^en/i.test(navigator.language) ? "de" : "en";
  document.documentElement.lang = lang;
  const t = (k, n) => TEXT[lang][k].replace("{n}", n);

  const app = document.getElementById("app");
  const sheet = document.getElementById("sheet");
  const toastEl = document.getElementById("toast");
  const store = { get: (k) => { try { return localStorage.getItem(k); } catch { return null; } }, set: (k, v) => { try { v === null ? localStorage.removeItem(k) : localStorage.setItem(k, v); } catch { /* private mode */ } } };

  // ---- small DOM helpers (textContent only, so file names can never inject markup) ----
  function el(tag, props, ...kids) {
    const e = document.createElement(tag);
    for (const [k, v] of Object.entries(props || {})) {
      if (v === undefined || v === null || v === false) continue;
      if (k.startsWith("on")) e.addEventListener(k.slice(2), v);
      else if (k === "class") e.className = v;
      else e.setAttribute(k, v === true ? "" : v);
    }
    e.append(...kids.flat().filter((x) => x !== null && x !== undefined && x !== false));
    return e;
  }
  function icon(name) {
    const NS = "http://www.w3.org/2000/svg";
    const s = document.createElementNS(NS, "svg");
    s.setAttribute("class", "i");
    s.setAttribute("aria-hidden", "true");
    const u = document.createElementNS(NS, "use");
    u.setAttribute("href", "/icons.svg#" + name);
    s.append(u);
    return s;
  }
  const time = (s) => {
    s = Math.max(0, Math.round(s));
    const h = Math.floor(s / 3600), m = Math.floor(s / 60) % 60, sec = String(s % 60).padStart(2, "0");
    return h ? `${h}:${String(m).padStart(2, "0")}:${sec}` : `${m}:${sec}`;
  };
  const bytes = (b) => {
    const n = new Intl.NumberFormat(lang, { maximumFractionDigits: 1 });
    return b >= 1e9 ? n.format(b / 1e9) + " GB" : n.format(b / 1e6) + " MB";
  };
  const title = (name) => name.replace(/\.[a-z0-9]{2,5}$/i, "").replace(/_/g, " ").replace(/(\S)\.(?=\S)/g, (m, a) => a + " ").trim();
  let toastTimer;
  function toast(text) {
    toastEl.textContent = text;
    toastEl.classList.add("on");
    clearTimeout(toastTimer);
    toastTimer = setTimeout(() => toastEl.classList.remove("on"), 4500);
  }

  class Locked extends Error {}
  class Offline extends Error {}
  class Missing extends Error {}
  async function call(url, form) {
    const opt = { headers: { "X-Kino": "1" }, credentials: "same-origin" };
    if (form) { opt.method = "POST"; opt.body = new URLSearchParams(form); }
    let r;
    try { r = await fetch(url, opt); } catch { throw new Offline(); }
    if (url === "/api/login") return { status: r.status, ...(await r.json()) };
    if (r.status === 401) throw new Locked();
    if (r.status === 404 || r.status === 503) throw new Missing();
    if (!r.ok) throw new Offline();
    return r.json();
  }

  // ---- navigation ----
  let leave = null;
  let depth = 0;
  let visit = 0;
  const go = (hash) => { depth++; location.hash = hash; };
  const back = () => { if (depth > 0) { depth--; history.back(); } else { location.replace("#/"); } };
  addEventListener("hashchange", () => { render(); });

  async function render() {
    const mine = ++visit;
    const goingBack = depth < render.last;
    render.last = depth;
    if (leave) { leave(); leave = null; }
    closeSheet();
    const hash = location.hash || "#/";
    const arg = decodeURIComponent(hash.replace(/^#\/[a-z]*\/?/, ""));
    const slow = setTimeout(() => { if (mine === visit) app.replaceChildren(el("div", { class: "center" }, el("div", { class: "loader" }))); }, 250);
    try {
      let view;
      if (hash.startsWith("#/list/")) view = await listView(arg);
      else if (hash.startsWith("#/play/")) view = await playView(arg);
      else view = await homeView();
      if (mine !== visit) return;
      clearTimeout(slow);
      if (goingBack) view.node.classList.add("back");
      app.replaceChildren(view.node);
      if (view.ready) leave = view.ready() || null;
      scrollTo(0, 0);
    } catch (e) {
      if (mine !== visit) return;
      clearTimeout(slow);
      if (e instanceof Locked) app.replaceChildren(loginView());
      else if (e instanceof Missing) app.replaceChildren(message("hard_drive", t("unplugged"), t("gone"), t("back"), () => { location.replace("#/"); render(); }));
      else if (e instanceof Offline) app.replaceChildren(message("mobile", t("offline"), t("offlineHint"), t("retry"), render));
      else throw e;
    }
  }
  render.last = 0;

  const message = (ic, head, text, action, run) => el("div", { class: "page" }, el("div", { class: "center" },
    el("div", { class: "blob" }, icon(ic)), el("h2", {}, head), text && el("p", {}, text),
    action && el("button", { class: "btn main", onclick: run }, action)));

  // ---- login ----
  function loginView() {
    const input = el("input", { type: "password", autocomplete: "current-password", "aria-label": t("password"), placeholder: t("password"),
      autocapitalize: "off", autocorrect: "off", spellcheck: "false", required: true });
    const err = el("p", { class: "err", role: "alert" });
    const eye = el("button", { type: "button", class: "icon-btn", "aria-label": t("show"), onclick: () => {
      const show = input.type === "password";
      input.type = show ? "text" : "password";
      eye.setAttribute("aria-label", t(show ? "hide" : "show"));
      eye.replaceChildren(icon(show ? "visibility_off" : "visibility"));
    } }, icon("visibility"));
    const btn = el("button", { class: "btn main wide" }, t("login"));
    const field = el("div", { class: "field" }, input, eye);
    const form = el("form", { onsubmit: async (ev) => {
      ev.preventDefault();
      btn.disabled = true;
      try {
        const r = await call("/api/login", { password: input.value });
        if (r.ok) return render();
        err.textContent = r.wait > 0 ? t("locked", r.wait) : t("wrong");
        field.classList.remove("shake"); void field.offsetWidth; field.classList.add("shake");
        input.select();
      } catch { err.textContent = t("offline"); } finally { btn.disabled = false; }
    } }, field, err, btn);
    return el("div", { class: "page" }, el("div", { class: "login" },
      el("img", { src: "/icon.svg", alt: "" }), el("h1", {}, "Kino"), el("p", {}, t("loginHint")), form));
  }

  // ---- library ----
  function film(it, inContinue) {
    const img = el("img", { src: it.thumb, alt: "", loading: "lazy", decoding: "async", onload: () => img.classList.add("on"), onerror: () => img.remove() });
    const left = it.duration && it.fraction > 0.005 && it.fraction < 0.95 ? time(it.duration * (1 - it.fraction)) : null;
    const meta = [it.duration ? time(it.duration) : null, it.size ? bytes(it.size) : null].filter(Boolean).join(" · ");
    let held = false, timer;
    const hold = () => { if (inContinue) { held = false; timer = setTimeout(() => { held = true; filmSheet(it); }, 550); } };
    return el("button", { class: "film", onclick: () => { if (!held) open(it); held = false; }, onpointerdown: hold,
      onpointerup: () => clearTimeout(timer), onpointercancel: () => clearTimeout(timer), onpointerleave: () => clearTimeout(timer),
      oncontextmenu: (e) => { if (inContinue) e.preventDefault(); } },
      el("div", { class: "pic" }, icon("movie"), img,
        !native(it) && el("span", { class: "tag" }, it.name.split(".").pop().toUpperCase()),
        it.fraction >= 0.95 ? el("span", { class: "done" }, icon("check_circle"))
          : it.fraction > 0.005 && el("div", { class: "seen" }, el("i", { style: `width:${(it.fraction * 100).toFixed(1)}%` }))),
      el("b", {}, title(it.name)), el("small", {}, inContinue && left ? "−" + left : meta));
  }
  const folder = (it) => el("button", { class: "row", onclick: () => go("#/list/" + encodeURIComponent(it.path)) },
    el("span", { class: "badge folder" }, icon("folder")), el("span", { class: "t" }, el("b", {}, it.name)), icon("chevron_right"));

  async function homeView() {
    const [info, data] = await Promise.all([call("/api/info"), call("/api/home")]);
    const results = el("div");
    const main = el("div", {},
      data.continue.length > 0 && [el("h2", {}, t("continue")), el("div", { class: "strip" }, data.continue.map((i) => film(i, true)))],
      data.sources.length > 0
        ? [el("h2", {}, t("sources")), el("div", { class: "list" }, data.sources.map((s) =>
          el("button", { class: "row", disabled: !s.available, onclick: () => go("#/list/" + encodeURIComponent(s.path)) },
            el("span", { class: "badge " + s.kind }, icon(s.kind === "phone" ? "mobile" : s.kind === "drive" ? "hard_drive" : "folder")),
            el("span", { class: "t" }, el("b", {}, s.name), el("small", {}, s.available ? t(s.kind === "phone" ? "mobile" : s.kind) : t("unplugged"))),
            s.available && icon("chevron_right"))))]
        : el("div", { class: "center" }, el("div", { class: "blob" }, icon("movie")), el("h2", {}, t("noSources")), el("p", {}, t("noSourcesHint"))));
    let timer, no = 0;
    const input = el("input", { type: "search", placeholder: t("search"), "aria-label": t("search"), enterkeyhint: "search", autocomplete: "off", oninput: () => {
      clearTimeout(timer);
      const q = input.value.trim();
      main.hidden = q !== "";
      if (!q) { no++; results.replaceChildren(); return; }
      timer = setTimeout(async () => {
        const n = ++no;
        try {
          const r = await call("/api/search?q=" + encodeURIComponent(q));
          if (n !== no) return;
          results.replaceChildren(r.items.length ? el("div", { class: "grid", style: "margin-top:20px" }, r.items.map((i) => film(i)))
            : el("div", { class: "center" }, el("div", { class: "blob" }, icon("search")), el("h2", {}, t("noHits"))));
        } catch { toast(t("offline")); }
      }, 250);
    } });
    return { node: el("div", { class: "page" },
      el("div", { class: "bar" }, el("h1", {}, "Kino"), info.password && el("button", { class: "icon-btn", "aria-label": t("logout"), title: t("logout"), onclick: async () => { await call("/api/logout", {}).catch(() => {}); render(); } }, icon("logout"))),
      data.sources.length > 0 && el("label", { class: "search" }, icon("search"), input), results, main) };
  }

  async function listView(path) {
    const { items } = await call("/api/list?path=" + encodeURIComponent(path));
    const dirs = items.filter((i) => i.dir), films = items.filter((i) => !i.dir);
    return { node: el("div", { class: "page" },
      el("div", { class: "bar sub" }, el("button", { class: "icon-btn", "aria-label": t("back"), onclick: back }, icon("arrow_back")), el("h1", {}, path.split("/").pop())),
      dirs.length > 0 && el("div", { class: "list", style: "margin-top:16px" }, dirs.map(folder)),
      films.length > 0 && el("div", { class: "grid", style: "margin-top:24px" }, films.map((i) => film(i))),
      items.length === 0 && el("div", { class: "center" }, el("div", { class: "blob" }, icon("movie")), el("h2", {}, t("empty")), el("p", {}, t("emptyHint")))) };
  }

  // ---- which device is watching ----
  const ua = navigator.userAgent;
  // iPads report themselves as Macs, but Macs have no touch screen.
  const ios = /iPad|iPhone|iPod/.test(ua) || (/Macintosh/.test(ua) && navigator.maxTouchPoints > 1);
  const android = /Android/.test(ua);
  const probe = document.createElement("video");
  const PROBES = { webm: "video/webm", ogv: "video/ogg", mkv: "video/x-matroska", ts: "video/mp2t", "3gp": "video/3gpp" };
  const native = (it) => ["mp4", "m4v", "mov"].includes(it.ext) || (it.ext in PROBES && probe.canPlayType(PROBES[it.ext]) !== "");

  // ---- handing over to a video app ----
  const APPS = ios ? { vlc: "VLC", infuse: "Infuse" } : android ? { android: "VLC" } : /Macintosh/.test(ua) ? { list: "VLC", infuse: "Infuse" } : { list: "VLC" };
  const LABEL = { vlc: "openVlc", infuse: "openInfuse", android: "openAndroid", list: "openList" };
  const GET_VLC = ios ? "https://apps.apple.com/app/id650377962" : android ? "https://play.google.com/store/apps/details?id=org.videolan.vlc" : "https://www.videolan.org/vlc/";
  function appUrl(kind, it) {
    const e = encodeURIComponent, abs = (p) => location.origin + p;
    // Android asks which installed video app to use.
    if (kind === "android") return "intent://" + location.host + it.link + "#Intent;action=android.intent.action.VIEW;scheme=http;type=video/*;S.title=" + e(title(it.name)) + ";end";
    const sub = it.subs && (it.subs.find((s) => s.lang === lang) || it.subs[0]);
    let u = kind === "vlc" ? "vlc-x-callback://x-callback-url/stream?url=" + e(abs(it.link))
      : "infuse://x-callback-url/play?url=" + e(abs(it.link)) + "&filename=" + e(it.name);
    if (kind === "infuse" && it.position > 5 && it.fraction < 0.95) u += "&position=" + Math.floor(it.position);
    if (sub) u += "&sub=" + e(abs(sub.link));
    if (kind === "infuse") u += "&x-success=" + e(abs("/done"));
    return u;
  }
  function launch(kind, it) {
    closeSheet();
    if (kind === "list") {
      const list = `#EXTM3U\n#EXTINF:${Math.round(it.duration) || -1},${title(it.name)}\n${location.origin + it.link}\n`;
      const a = el("a", { href: URL.createObjectURL(new Blob([list], { type: "audio/x-mpegurl" })), download: title(it.name) + ".m3u" });
      a.click();
      setTimeout(() => URL.revokeObjectURL(a.href), 10000);
      return toast(t("listHint"));
    }
    location.href = appUrl(kind, it);
    setTimeout(() => { if (!document.hidden) toast(t("opened", APPS[kind])); }, 2500);
  }
  function closeSheet() { sheet.hidden = true; sheet.replaceChildren(); }
  sheet.addEventListener("click", (e) => { if (e.target === sheet) closeSheet(); });
  addEventListener("keydown", (e) => { if (e.key === "Escape") closeSheet(); });
  function showSheet(...kids) {
    sheet.replaceChildren(el("div", { class: "sheet", role: "dialog", "aria-modal": "true" }, ...kids));
    sheet.hidden = false;
  }
  function appSheet(it, head, playHere) {
    const box = el("input", { type: "checkbox" });
    const pick = (k) => { store.set("app", box.checked ? k : null); launch(k, it); };
    showSheet(el("h2", {}, head || title(it.name)), el("p", {}, t("needsApp")),
      Object.keys(APPS).map((k, i) => el("button", { class: i ? "btn wide" : "btn main wide", onclick: () => pick(k) }, icon("open_in_new"), t(LABEL[k]))),
      el("label", { class: "check" }, box, t("remember")),
      el("div", { class: "list" },
        playHere && el("button", { class: "row", onclick: playHere }, icon("play_arrow"), el("span", { class: "t" }, el("b", {}, t("tryHere")))),
        el("button", { class: "row", onclick: () => { location.href = GET_VLC; } }, icon("chevron_right"), el("span", { class: "t" }, el("b", {}, t("getVlc"))))));
  }
  function filmSheet(it) {
    showSheet(el("h2", {}, title(it.name)), el("div", { class: "list" },
      native(it) && it.position > 5 && el("button", { class: "row", onclick: () => { closeSheet(); open(it); } }, icon("play_arrow"), el("span", { class: "t" }, el("b", {}, t("resume", time(it.position))))),
      native(it) && el("button", { class: "row", onclick: () => { closeSheet(); fromStart = true; open(it); } }, icon("refresh"), el("span", { class: "t" }, el("b", {}, t("restart")))),
      el("button", { class: "row", onclick: async () => { await call("/api/progress", { path: it.path, clear: "1" }).catch(() => {}); render(); } }, icon("close"), el("span", { class: "t" }, el("b", {}, t("remove"))))));
  }
  let fromStart = false;
  async function open(it) {
    if (native(it)) return go("#/play/" + encodeURIComponent(it.path));
    // Items from search or the home page carry no subtitle list yet.
    if (!it.subs) { try { it = await call("/api/item?path=" + encodeURIComponent(it.path)); } catch { return toast(t("gone")); } }
    const app = store.get("app");
    if (app in APPS) launch(app, it);
    else appSheet(it, null, () => { closeSheet(); go("#/play/" + encodeURIComponent(it.path)); });
  }

  // ---- player ----
  async function playView(path) {
    const dir = path.split("/").slice(0, -1).join("/");
    const [it, siblings] = await Promise.all([
      call("/api/item?path=" + encodeURIComponent(path)),
      call("/api/list?path=" + encodeURIComponent(dir)).then((r) => r.items.filter((i) => !i.dir), () => []),
    ]);
    const following = siblings[siblings.findIndex((s) => s.path === path) + 1];
    const start = fromStart || it.fraction >= 0.95 ? 0 : it.position;
    fromStart = false;

    const busy = el("div", { class: "busy", role: "status", hidden: true }, t("reconnect"));
    const video = el("video", { controls: true, playsinline: true, autoplay: true, preload: "auto", "x-webkit-airplay": "allow" },
      it.subs.map((s) => el("track", { kind: "subtitles", src: s.vtt, srclang: s.lang || "und",
        label: s.lang ? new Intl.DisplayNames([lang], { type: "language" }).of(s.lang) : s.name, default: s.lang === lang })));
    const nextBtn = el("div", { class: "next", hidden: true }, following && el("button", { class: "btn", onclick: () => {
      if (native(following)) { location.replace("#/play/" + encodeURIComponent(following.path)); } else open(following);
    } }, icon("skip_next"), el("span", {}, t("next", title(following.name)))));
    const stage = el("div", { class: "stage" }, video, busy, nextBtn);
    const node = el("div", { class: "player" },
      el("div", { class: "bar" }, el("button", { class: "icon-btn", "aria-label": t("back"), onclick: back }, icon("arrow_back")),
        el("h1", {}, title(it.name)),
        el("button", { class: "btn", onclick: () => { video.pause(); it.position = pos; appSheet(it); } }, icon("open_in_new"), t("otherApp"))),
      stage);

    let pos = start, wanted = true, sent = -99, alive = true, tries = 0, lastMove = performance.now(), offered = false, reloading = false, loadAt = 0;

    const save = (force) => {
      const d = video.duration;
      if (!isFinite(d) || d <= 0 || pos <= 0 || (!force && Math.abs(pos - sent) < 8)) return;
      sent = pos;
      const body = new URLSearchParams({ path, position: pos.toFixed(1), duration: d.toFixed(1) });
      fetch("/api/progress", { method: "POST", body, headers: { "X-Kino": "1" }, keepalive: true }).catch(() => {});
    };
    const load = () => {
      reloading = true;
      loadAt = performance.now();
      video.src = it.url + (tries ? "?r=" + tries : "");
      video.load();
    };
    const offer = (head) => {
      if (offered) return;
      offered = true;
      video.pause();
      if (document.fullscreenElement) document.exitFullscreen().catch(() => {});
      if (video.webkitDisplayingFullscreen) video.webkitExitFullscreen();
      it.position = pos;
      appSheet(it, head);
    };
    // Resumes at the same spot after a Wi-Fi drop instead of leaving a frozen picture.
    const recover = async () => {
      if (!alive || reloading) return;
      reloading = true;
      busy.hidden = false;
      for (;;) {
        try { await call("/api/item?path=" + encodeURIComponent(path)); break; } catch (e) {
          if (!alive) return;
          if (e instanceof Locked) return render();
          if (e instanceof Missing) busy.textContent = t("gone");
          await new Promise((r) => setTimeout(r, 1500));
          if (!alive) return;
        }
      }
      busy.textContent = t("reconnect");
      tries++;
      lastMove = performance.now();
      load();
    };

    video.addEventListener("loadedmetadata", () => {
      reloading = false;
      loadAt = 0;
      if (pos > 1 && pos < video.duration - 5) video.currentTime = pos;
      if (wanted) video.play().catch(() => {});
    });
    video.addEventListener("play", () => { wanted = true; lastMove = performance.now(); });
    video.addEventListener("pause", () => { if (!video.ended && !reloading && !video.error) wanted = false; save(true); });
    video.addEventListener("seeking", () => { lastMove = performance.now(); });
    video.addEventListener("timeupdate", () => {
      if (reloading || video.seeking) return;
      if (video.currentTime > pos + 0.05 || video.currentTime < pos) { lastMove = performance.now(); busy.hidden = true; }
      pos = video.currentTime;
      save(false);
      nextBtn.hidden = !following || !(video.duration - pos < 40);
    });
    video.addEventListener("ended", () => { wanted = false; save(true); nextBtn.hidden = !following; });
    video.addEventListener("error", () => {
      const code = video.error && video.error.code;
      reloading = false;
      loadAt = 0;
      // 2 = network, 3 = decode, 4 = unsupported. Safari also reports 4 when the server is unreachable.
      if (code === 2) return recover();
      call("/api/info").then(() => (tries < 1 && code === 3 ? recover() : offer(t("broken"))), recover);
    });

    return { node, ready: () => {
      load();
      const watch = setInterval(() => {
        if (loadAt && performance.now() - loadAt > 20000) { loadAt = 0; reloading = false; recover(); return; }
        if (video.paused || video.ended || video.seeking || document.hidden) { lastMove = performance.now(); return; }
        if (performance.now() - lastMove > 15000) { lastMove = performance.now(); recover(); }
        // Sound but no picture: typical for codecs the browser only half understands.
        if (video.currentTime - start > 2 && video.readyState >= 2 && video.videoWidth === 0) offer(t("noPicture"));
      }, 1000);
      const hide = () => { if (document.hidden) save(true); };
      document.addEventListener("visibilitychange", hide);
      return () => {
        save(true);
        alive = false;
        clearInterval(watch);
        document.removeEventListener("visibilitychange", hide);
        video.removeAttribute("src");
        video.load();
      };
    } };
  }

  // M3 "cookie" shape for illustrations.
  document.documentElement.style.setProperty("--cookie", Array.from({ length: 72 }, (_, i) => {
    const a = (i / 72) * 2 * Math.PI, r = 46 + 4 * Math.cos(9 * a);
    return `${(50 + r * Math.cos(a)).toFixed(2)}% ${(50 + r * Math.sin(a)).toFixed(2)}%`;
  }).join(","));
  if ("scrollRestoration" in history) history.scrollRestoration = "manual";
  render();
})();
