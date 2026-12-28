(function () {
  "use strict";

  var $ = function (s, r) { return (r || document).querySelector(s); };
  var $$ = function (s, r) { return Array.prototype.slice.call((r || document).querySelectorAll(s)); };
  var reduce = window.matchMedia && matchMedia("(prefers-reduced-motion: reduce)").matches;
  var fine = window.matchMedia && matchMedia("(pointer: fine)").matches;
  var pad = function (n) { return String(n).padStart(2, "0"); };
  var esc = function (s) {
    return String(s).replace(/[&<>"']/g, function (c) {
      return { "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;" }[c];
    });
  };
  var clock = function (m) { return pad(Math.floor(m / 60) % 24) + ":" + pad(m % 60); };
  var fmtDate = function (d) {
    return d.toLocaleString(undefined, { weekday: "short", day: "numeric", month: "short", hour: "2-digit", minute: "2-digit" });
  };
  var human = function (min) {
    if (min < 60) return min + " min";
    if (min < 1440) return (min / 60) + " h";
    var d = Math.floor(min / 1440), h = Math.round((min % 1440) / 60);
    return d + (d === 1 ? " day" : " days") + (h ? " " + h + " h" : "");
  };

  /* ---------- page chrome ---------- */
  var nav = $("#nav");
  var onScroll = function () { nav.classList.toggle("solid", window.scrollY > 8); };
  onScroll();
  window.addEventListener("scroll", onScroll, { passive: true });

  var menuBtn = $("#menuBtn"), links = $("#links");
  menuBtn.addEventListener("click", function () {
    var open = links.classList.toggle("open");
    menuBtn.setAttribute("aria-expanded", open ? "true" : "false");
  });
  $$("a", links).forEach(function (a) {
    a.addEventListener("click", function () {
      links.classList.remove("open");
      menuBtn.setAttribute("aria-expanded", "false");
    });
  });

  var rv = $$(".rv");
  if ("IntersectionObserver" in window) {
    var io = new IntersectionObserver(function (es) {
      es.forEach(function (e) {
        if (e.isIntersecting) { e.target.classList.add("in"); io.unobserve(e.target); }
      });
    }, { threshold: 0.12, rootMargin: "0px 0px -6% 0px" });
    rv.forEach(function (el) { io.observe(el); });
  } else {
    rv.forEach(function (el) { el.classList.add("in"); });
  }

  /* count-up numbers */
  var nums = $$(".stat b[data-to]");
  function runCount(el) {
    var to = +el.getAttribute("data-to"), suf = el.getAttribute("data-suf") || "";
    if (reduce || to === 0) { el.textContent = to + suf; return; }
    var t0 = performance.now(), dur = 1100;
    (function tick(t) {
      var p = Math.min(1, (t - t0) / dur);
      var v = Math.round(to * (1 - Math.pow(1 - p, 3)));
      el.textContent = v + suf;
      if (p < 1) requestAnimationFrame(tick);
    })(t0);
  }
  if ("IntersectionObserver" in window) {
    var io2 = new IntersectionObserver(function (es) {
      es.forEach(function (e) { if (e.isIntersecting) { runCount(e.target); io2.unobserve(e.target); } });
    }, { threshold: 0.6 });
    nums.forEach(function (n) { io2.observe(n); });
  }

  /* card spotlight */
  $$(".card").forEach(function (c) {
    c.addEventListener("pointermove", function (e) {
      var r = c.getBoundingClientRect();
      c.style.setProperty("--mx", (e.clientX - r.left) + "px");
      c.style.setProperty("--my", (e.clientY - r.top) + "px");
    });
  });

  /* latest version from GitHub (falls back to the text already on the page) */
  try {
    fetch("https://api.github.com/repos/shah1dx-lab/Focaryn/releases/latest", { headers: { Accept: "application/vnd.github+json" } })
      .then(function (r) { return r.ok ? r.json() : null; })
      .then(function (j) {
        if (!j || !j.tag_name) return;
        $("#ver").textContent = j.tag_name;
        var apk = (j.assets || []).filter(function (a) { return /\.apk$/i.test(a.name); })[0];
        if (apk) $("#size").textContent = (apk.size / 1048576).toFixed(1) + " MB";
      })
      .catch(function () {});
  } catch (e) {}

  /* copy buttons */
  $$(".copy").forEach(function (b) {
    b.addEventListener("click", function () {
      var text = b.getAttribute("data-copy");
      var done = function () {
        b.textContent = "Copied";
        b.classList.add("done");
        setTimeout(function () { b.textContent = "Copy"; b.classList.remove("done"); }, 1600);
      };
      if (navigator.clipboard && navigator.clipboard.writeText) {
        navigator.clipboard.writeText(text).then(done, fallback);
      } else { fallback(); }
      function fallback() {
        var t = document.createElement("textarea");
        t.value = text; t.style.position = "fixed"; t.style.opacity = "0";
        document.body.appendChild(t); t.select();
        try { document.execCommand("copy"); done(); } catch (e) {}
        document.body.removeChild(t);
      }
    });
  });

  /* generic tab helper */
  function tabs(root, onPick) {
    var btns = $$('[role="tab"]', root);
    function pick(b) {
      btns.forEach(function (x) { x.setAttribute("aria-selected", x === b ? "true" : "false"); x.tabIndex = x === b ? 0 : -1; });
      onPick(b);
    }
    btns.forEach(function (b, i) {
      b.addEventListener("click", function () { pick(b); });
      b.addEventListener("keydown", function (e) {
        var j = e.key === "ArrowRight" ? i + 1 : e.key === "ArrowLeft" ? i - 1 : null;
        if (j === null) return;
        e.preventDefault();
        var n = btns[(j + btns.length) % btns.length];
        n.focus(); pick(n);
      });
    });
  }

  $$("[data-c]", $("#cmdTabs")).length && tabs($("#cmdTabs"), function (b) {
    var c = b.getAttribute("data-c");
    $$("[data-cmd]").forEach(function (p) { p.hidden = p.getAttribute("data-cmd") !== c; });
  });

  /* ---------- fig. 02: try to switch it off ---------- */
  var ATT = {
    uninstall: ["no", "Uninstall", "Disabled for Focaryn. The button is greyed out."],
    stop: ["no", "Force stop", "Disabled. It keeps running."],
    clear: ["no", "Clear data", "Disabled. Its state is kept."],
    clock: ["no", "Change the clock", "Ignored. Time locks run on the drand network clock, not the phone clock."],
    reboot: ["no", "Reboot", "Still locked. Focaryn restarts itself and checks again. A time lock stays locked until the time is verified."],
    reset: ["ok", "Factory reset", "This works. It is the emergency exit, and Focaryn never blocks it."]
  };
  var out = $("#tryOut"), tryBtns = $$("#tryList button"), busy = false;
  function addLine(k) {
    var a = ATT[k];
    var d = document.createElement("div");
    d.className = "ln";
    d.innerHTML = '<span class="st ' + a[0] + '">' + (a[0] === "no" ? "REFUSED" : "ALLOWED") + "</span><span><em>" + esc(a[1]) + "</em><small>" + esc(a[2]) + "</small></span>";
    var ph = $(".dimmed", out);
    if (ph) ph.remove();
    out.appendChild(d);
    while (out.children.length > 6) out.removeChild(out.firstChild);
  }
  $("#tryList").addEventListener("click", function (e) {
    var b = e.target.closest("button");
    if (!b || busy) return;
    var a = b.getAttribute("data-a");
    if (a !== "all") { addLine(a); return; }
    busy = true;
    out.innerHTML = "";
    tryBtns.forEach(function (x) { x.disabled = true; });
    var keys = Object.keys(ATT), i = 0;
    (function next() {
      if (i >= keys.length) { busy = false; tryBtns.forEach(function (x) { x.disabled = false; }); return; }
      addLine(keys[i++]);
      setTimeout(next, reduce ? 0 : 550);
    })();
  });

  /* ---------- phone demo ---------- */
  var phone = $("#phone"), body = $("#phBody"), tab = "apps";
  var T0 = Date.now();
  var uid = 0;
  var COLORS = ["#e5484d", "#f76b15", "#30a46c", "#0091ff", "#8e4ec6", "#d6409f", "#12a594", "#ab6400"];
  var colorFor = function (s) { var h = 0; for (var i = 0; i < s.length; i++) h = (h * 31 + s.charCodeAt(i)) >>> 0; return COLORS[h % COLORS.length]; };
  var items = [
    { id: ++uid, kind: "app", name: "ShortClips", sub: "com.shortclips.app", lock: { t: "perm" } },
    { id: ++uid, kind: "app", name: "Streamly", sub: "com.streamly.tv", lock: { t: "date", end: T0 + ((5 * 60 + 59) * 60 + 47) * 1000 } },
    { id: ++uid, kind: "app", name: "BetNow", sub: "com.betnow.casino", lock: { t: "sched", from: 22 * 60, to: 8 * 60 } },
    { id: ++uid, kind: "site", name: "scrollbook.com", sub: "and all its subdomains", lock: { t: "drand", end: T0 + (2 * 86400 + 3 * 3600) * 1000 } },
    { id: ++uid, kind: "site", name: "news-feed.net", sub: "and all its subdomains", lock: { t: "perm" } }
  ];
  var logRows = [
    { at: T0 - 9 * 60000, k: "ok", m: "Time checked with drand. All locks verified." },
    { at: T0 - 7 * 60000, k: "info", m: "Added news-feed.net, Permanent" },
    { at: T0 - 4 * 60000, k: "bad", m: "Blocked an attempt to uninstall ShortClips" },
    { at: T0 - 2 * 60000, k: "info", m: "Self-check done. Everything is in place." }
  ];
  var TAG = { perm: ["perm", "PERMANENT"], date: ["date", "TIME LOCK"], drand: ["drand", "TIME + PASS"], sched: ["sched", "SCHEDULE"] };

  function inWindow(l) {
    var d = new Date(), m = d.getHours() * 60 + d.getMinutes();
    return l.from < l.to ? (m >= l.from && m < l.to) : (m >= l.from || m < l.to);
  }
  function left(ms) {
    if (ms <= 0) return "ended";
    var s = Math.floor(ms / 1000), d = Math.floor(s / 86400), h = Math.floor((s % 86400) / 3600), m = Math.floor((s % 3600) / 60);
    return (d ? d + "d " : "") + pad(h) + ":" + pad(m) + ":" + pad(s % 60);
  }
  function liveText(it) {
    var l = it.lock;
    if (l.t === "perm") return "No way out but a factory reset";
    if (l.t === "sched") return inWindow(l) ? "Locked now, free at " + clock(l.to) : "Free now, locks at " + clock(l.from);
    return (l.t === "drand" ? "Sealed, ends in " : "Ends in ") + left(l.end - Date.now());
  }
  function hhmm(ms) { var d = new Date(ms); return pad(d.getHours()) + ":" + pad(d.getMinutes()); }

  function render() {
    $$(".ph-tab").forEach(function (b) { b.setAttribute("aria-selected", b.getAttribute("data-t") === tab ? "true" : "false"); });
    if (tab === "log") {
      body.innerHTML = '<p class="ph-sum">Everything that happened</p>' + logRows.slice().sort(function (a, b) { return b.at - a.at; }).map(function (r) {
        var c = r.k === "ok" ? "var(--ok)" : r.k === "bad" ? "var(--perm)" : "var(--acc)";
        return '<div class="log-row" style="--k:' + c + '"><time>' + hhmm(r.at) + "</time><i></i><span>" + esc(r.m) + "</span></div>";
      }).join("");
      return;
    }
    var kind = tab === "apps" ? "app" : "site";
    var list = items.filter(function (i) { return i.kind === kind; });
    var html = '<p class="ph-sum">' + list.length + (kind === "app" ? " apps" : " sites") + " locked</p>";
    list.forEach(function (it) {
      var tg = TAG[it.lock.t];
      html += '<div class="item" data-id="' + it.id + '"><div class="it-top"><div class="av" style="background:' + colorFor(it.name) + '">' + esc(it.name.charAt(0).toUpperCase()) +
        '</div><div class="it-n"><b>' + esc(it.name) + "</b><span>" + esc(it.sub) + '</span></div><span class="tag ' + tg[0] + '">' + tg[1] +
        '</span></div><div class="it-st"><span class="live" data-live="' + it.id + '">' + esc(liveText(it)) + '</span><button class="try" data-try="' + it.id + '">Try to remove</button></div></div>';
    });
    body.innerHTML = html;
  }
  function tickLive() {
    $$("[data-live]", body).forEach(function (el) {
      var it = items.filter(function (i) { return i.id === +el.getAttribute("data-live"); })[0];
      if (it) el.textContent = liveText(it);
    });
  }
  setInterval(tickLive, 1000);

  function addLog(k, m) { logRows.push({ at: Date.now(), k: k, m: m }); }
  var toastEl = $("#toast"), toastT;
  function toast(msg) {
    toastEl.textContent = msg;
    toastEl.classList.add("show");
    clearTimeout(toastT);
    toastT = setTimeout(function () { toastEl.classList.remove("show"); }, 3200);
  }

  $$(".ph-tab").forEach(function (b) {
    b.addEventListener("click", function () { tab = b.getAttribute("data-t"); render(); });
  });
  body.addEventListener("click", function (e) {
    var b = e.target.closest("[data-try]");
    if (!b) return;
    var it = items.filter(function (i) { return i.id === +b.getAttribute("data-try"); })[0];
    if (!it) return;
    var el = b.closest(".item"), l = it.lock, msg;
    if (l.t === "perm") msg = "Refused. This lock has no end. Only a factory reset removes it.";
    else if (l.t === "date") msg = "Refused. Locked until " + fmtDate(new Date(l.end)) + ".";
    else if (l.t === "drand") msg = "Refused. Sealed until " + fmtDate(new Date(l.end)) + ", then you need the code.";
    else msg = inWindow(l) ? "Refused. Paused until " + clock(l.to) + "." : "It is free right now and pauses again at " + clock(l.from) + ". A schedule changes only on its change day.";
    if (!(l.t === "sched" && !inWindow(l))) {
      el.classList.remove("shake"); void el.offsetWidth; el.classList.add("shake");
      addLog("bad", "Blocked an attempt to remove " + it.name);
    }
    toast(msg);
  });

  /* theme switch */
  var themeBtns = $$("[data-th]");
  themeBtns.forEach(function (b) {
    b.addEventListener("click", function () {
      phone.setAttribute("data-theme", b.getAttribute("data-th"));
      themeBtns.forEach(function (x) { x.setAttribute("aria-pressed", x === b ? "true" : "false"); });
    });
  });

  /* add sheet */
  var CAT = {
    app: [
      ["Shopzy", "com.shopzy.app"], ["ChatterBox", "com.chatterbox.msg"], ["Reelz", "com.reelz.video"],
      ["PixelWars", "com.pixelwars.game"], ["NewsPulse", "com.newspulse.reader"], ["Torrent Lite", "org.torlite.dl"],
      ["Tor Browser", "org.torproject.browser"], ["CasinoKing", "com.casinoking.slots"]
    ],
    site: [
      ["shopzy.com", "shopping"], ["chat-room.net", "chat"], ["tube-clips.com", "video"],
      ["newspulse.com", "news"], ["bet-now.com", "betting"], ["bingeflix.tv", "streaming"], ["tor-news.org", "news"]
    ]
  };
  var sheet = $("#sheet"), scrim = $("#scrim"), shIn = $("#shInput"), shList = $("#shList"), shGo = $("#shGo"), hint = $("#phHint");
  var shKind = "app", lockSel = "perm", matches = [];

  function openSheet() {
    shKind = tab === "sites" ? "site" : "app";
    if (tab === "log") { tab = "apps"; render(); }
    $("#shTitle").textContent = shKind === "app" ? "Add an app" : "Add a site";
    shIn.placeholder = shKind === "app" ? 'Type a name. Try "tor" or "shop"' : 'Type a site. Try "bet" or "news"';
    shIn.value = "";
    drawMatches();
    sheet.classList.add("open"); scrim.classList.add("open");
    sheet.setAttribute("aria-hidden", "false");
    if (hint) { hint.remove(); hint = null; }
    if (fine) shIn.focus({ preventScroll: true });
  }
  function closeSheet() {
    sheet.classList.remove("open"); scrim.classList.remove("open");
    sheet.setAttribute("aria-hidden", "true");
  }
  function drawMatches() {
    var q = shIn.value.trim().toLowerCase();
    var taken = items.map(function (i) { return i.name.toLowerCase(); });
    matches = q.length < 2 ? [] : CAT[shKind].filter(function (r) {
      return taken.indexOf(r[0].toLowerCase()) < 0 && (r[0].toLowerCase().indexOf(q) >= 0 || r[1].toLowerCase().indexOf(q) >= 0);
    }).slice(0, 5);
    if (!q.length) {
      shList.innerHTML = '<div class="empty">Matches show up here before anything is added.</div>';
    } else if (q.length < 2) {
      shList.innerHTML = '<div class="empty">Keep typing.</div>';
    } else if (!matches.length) {
      shList.innerHTML = '<div class="empty">No match in this demo. Try another word.</div>';
    } else {
      shList.innerHTML = matches.map(function (r, i) {
        var n = r[0], p = n.toLowerCase().indexOf(q);
        var nameHtml = p >= 0 ? esc(n.slice(0, p)) + "<mark>" + esc(n.slice(p, p + q.length)) + "</mark>" + esc(n.slice(p + q.length)) : esc(n);
        return '<label class="match"><input type="checkbox" checked data-i="' + i + '"><span class="av" style="background:' + colorFor(n) + '">' + esc(n.charAt(0).toUpperCase()) +
          '</span><span><span>' + nameHtml + "</span><small>" + esc(r[1]) + "</small></span></label>";
      }).join("");
    }
    syncGo();
  }
  function syncGo() { shGo.disabled = !$$("input:checked", shList).length; }
  shIn.addEventListener("input", drawMatches);
  shList.addEventListener("change", syncGo);
  $("#fab").addEventListener("click", openSheet);
  $("#shClose").addEventListener("click", closeSheet);
  scrim.addEventListener("click", closeSheet);
  document.addEventListener("keydown", function (e) { if (e.key === "Escape" && sheet.classList.contains("open")) closeSheet(); });
  $("#shLocks").addEventListener("click", function (e) {
    var b = e.target.closest(".chip");
    if (!b) return;
    lockSel = b.getAttribute("data-l");
    $$("#shLocks .chip").forEach(function (x) { x.setAttribute("aria-pressed", x === b ? "true" : "false"); });
  });
  shGo.addEventListener("click", function () {
    var picked = $$("input:checked", shList).map(function (c) { return matches[+c.getAttribute("data-i")]; });
    if (!picked.length) return;
    var lock, what;
    if (lockSel === "perm") { lock = { t: "perm" }; what = "Permanent"; }
    else if (lockSel === "h1") { lock = { t: "date", end: Date.now() + 3600000 }; what = "Time lock 1 h"; }
    else if (lockSel === "h24") { lock = { t: "date", end: Date.now() + 86400000 }; what = "Time lock 24 h"; }
    else { lock = { t: "sched", from: 22 * 60, to: 8 * 60 }; what = "Schedule 22:00 to 08:00"; }
    picked.forEach(function (r) {
      var l = {}; for (var k in lock) l[k] = lock[k];
      items.unshift({ id: ++uid, kind: shKind, name: r[0], sub: shKind === "app" ? r[1] : "and all its subdomains", lock: l });
      addLog("info", "Added " + r[0] + ", " + what);
    });
    closeSheet();
    tab = shKind === "app" ? "apps" : "sites";
    render();
    toast(picked.length === 1 ? picked[0][0] + " is locked. " + (lockSel === "perm" ? "No way out from this phone." : what + ".") : picked.length + " items locked. " + what + ".");
  });
  render();

  /* ---------- lock panels ---------- */
  var panels = $$("[data-panel]");
  tabs($("#lockTabs"), function (b) {
    var p = b.getAttribute("data-p");
    panels.forEach(function (x) { x.hidden = x.getAttribute("data-panel") !== p; });
    if (p === "sched") drawDial();
    if (p === "date") drawTL(true);
  });

  /* permanent */
  var pmMsgs = ["Refused. A Permanent lock has no end.", "Refused. There is no password for it.", "Refused. The only exit is a factory reset, and that is on purpose."], pmI = 0;
  $("#pm-try").addEventListener("click", function () {
    var m = $("#pm-msg"); m.className = "msg bad"; m.textContent = pmMsgs[pmI++ % pmMsgs.length];
  });

  /* time lock */
  var tl = { m: 60, ext: 0 };
  function drawTL(animate) {
    var total = tl.m + tl.ext;
    $("#tl-end").innerHTML = "Ends " + esc(fmtDate(new Date(Date.now() + total * 60000))) + "<small>Length " + esc(human(total)) + ". drand time, not phone time.</small>";
    if (animate && !reduce) {
      var bar = $("#tl-bar");
      bar.style.transition = "none"; bar.style.transform = "scaleX(0)"; void bar.offsetWidth;
      bar.style.transition = ""; bar.style.transform = "scaleX(1)";
    }
  }
  $("#tl-chips").addEventListener("click", function (e) {
    var b = e.target.closest(".pill");
    if (!b) return;
    tl.m = +b.getAttribute("data-m"); tl.ext = 0;
    $$("#tl-chips .pill").forEach(function (x) { x.setAttribute("aria-pressed", x === b ? "true" : "false"); });
    var m = $("#tl-msg"); m.className = "msg good"; m.textContent = "Locked for " + human(tl.m) + ".";
    drawTL(true);
  });
  $("#tl-short").addEventListener("click", function () {
    var m = $("#tl-msg"); m.className = "msg bad"; m.textContent = "Refused. An end date can only move later, never earlier.";
  });
  $("#tl-ext").addEventListener("click", function () {
    tl.ext += 1440; drawTL(false);
    var m = $("#tl-msg"); m.className = "msg good"; m.textContent = "Done. The end moved one day later. That is allowed.";
  });
  drawTL(false);

  /* time lock + password */
  var GEN = 1692803367;
  var roundAt = function (ms) { return Math.floor((ms / 1000 - GEN) / 3) + 1; };
  var pw;
  function pwReset() {
    clearInterval(pw && pw.timer);
    pw = { end: Date.now() + 3 * 86400000, over: false, code: "", wrong: 0, stopped: false, timer: null };
    $("#pw-code").textContent = "\u2022\u2022\u2022\u2022\u2022\u2022\u2022";
    $("#pw-enter").hidden = true; $("#pw-in").value = ""; $("#pw-in").disabled = false; $("#pw-go").disabled = false;
    $("#pw-skip").textContent = "Jump to the end of the lock";
    pwState();
    pwMsg("", "The code is sealed. Nobody can read it yet.");
  }
  function pwMsg(c, t) { var m = $("#pw-msg"); m.className = "msg" + (c ? " " + c : ""); m.textContent = t; }
  function pwState() {
    $("#pw-state").innerHTML = pw.over
      ? "The lock has ended<small>drand round #" + roundAt(Date.now()) + " has arrived. The code can be opened.</small>"
      : "Sealed until " + esc(fmtDate(new Date(pw.end))) + "<small>drand round #" + roundAt(pw.end) + ". Nobody can open it before that.</small>";
  }
  $("#pw-skip").addEventListener("click", function () {
    if (pw.over) { pwReset(); return; }
    pw.over = true; this.textContent = "Start over";
    pwState(); pwMsg("good", "The end has come. Tap Reveal and release.");
  });
  $("#pw-reveal").addEventListener("click", function () {
    if (!pw.over) { pwMsg("bad", "Too early. Wait until " + fmtDate(new Date(pw.end)) + "."); return; }
    if (pw.stopped) return;
    var A = "ABCDEFGHJKMNPQRSTUVWXYZ23456789", c = "";
    for (var i = 0; i < 6; i++) c += A.charAt(Math.floor(Math.random() * A.length));
    pw.code = c;
    $("#pw-code").textContent = c.slice(0, 3) + "-" + c.slice(3);
    $("#pw-enter").hidden = false;
    $("#pw-in").value = ""; if (fine) $("#pw-in").focus({ preventScroll: true });
    var secs = 60;
    clearInterval(pw.timer);
    pwMsg("", "The code shows for " + secs + " s. Type it below.");
    pw.timer = setInterval(function () {
      secs--;
      if (secs <= 0) {
        clearInterval(pw.timer);
        $("#pw-code").textContent = "\u2022\u2022\u2022\u2022\u2022\u2022\u2022";
        pwMsg("", "The code is hidden again. Tap Reveal for a new one.");
      } else pwMsg("", "The code shows for " + secs + " s. Type it below.");
    }, 1000);
  });
  function pwRelease() {
    if (pw.stopped || !pw.code) return;
    var v = $("#pw-in").value.replace(/[^A-Za-z0-9]/g, "").toUpperCase();
    if (v === pw.code) {
      clearInterval(pw.timer);
      $("#pw-state").innerHTML = "Released<small>The item is no longer locked.</small>";
      $("#pw-code").textContent = "OK";
      pwMsg("good", "Released. That is the whole path: wait, reveal, type.");
      $("#pw-enter").hidden = true;
      return;
    }
    pw.wrong++;
    if (pw.wrong >= 3) {
      pw.stopped = true; clearInterval(pw.timer);
      $("#pw-in").disabled = true; $("#pw-go").disabled = true;
      pwMsg("bad", "Three wrong codes. The screen is paused for 10 minutes.");
    } else pwMsg("bad", "Wrong code (" + pw.wrong + " of 3).");
  }
  $("#pw-go").addEventListener("click", pwRelease);
  $("#pw-in").addEventListener("keydown", function (e) { if (e.key === "Enter") pwRelease(); });
  pwReset();

  /* schedule dial */
  var DAYN = ["Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun"];
  var dial = { s: 22 * 60, e: 8 * 60, days: [1, 1, 1, 1, 1, 1, 1] };
  var svg = $("#dialSvg"), arc = $("#arc"), hS = $("#hS"), hE = $("#hE");
  (function () {
    var g = $("#ticks"), s = "";
    for (var h = 0; h < 24; h++) {
      var a = h / 24 * 2 * Math.PI - Math.PI / 2, r1 = 104, r2 = h % 6 === 0 ? 111 : 108;
      s += '<line x1="' + (120 + r1 * Math.cos(a)).toFixed(1) + '" y1="' + (120 + r1 * Math.sin(a)).toFixed(1) + '" x2="' + (120 + r2 * Math.cos(a)).toFixed(1) + '" y2="' + (120 + r2 * Math.sin(a)).toFixed(1) + '"/>';
    }
    g.innerHTML = s;
    $("#days").innerHTML = DAYN.map(function (d, i) { return '<button class="pill" aria-pressed="true" data-d="' + i + '">' + d + "</button>"; }).join("");
  })();
  function pt(m) { var a = m / 1440 * 2 * Math.PI - Math.PI / 2; return [120 + 90 * Math.cos(a), 120 + 90 * Math.sin(a)]; }
  function daysText() {
    var on = dial.days.map(function (v, i) { return v ? i : -1; }).filter(function (i) { return i >= 0; });
    if (on.length === 7) return "every day";
    if (on.join() === "0,1,2,3,4") return "Mon to Fri";
    if (on.join() === "5,6") return "Sat and Sun";
    return on.map(function (i) { return DAYN[i]; }).join(", ");
  }
  function drawDial() {
    var a = pt(dial.s), b = pt(dial.e), span = (dial.e - dial.s + 1440) % 1440;
    arc.setAttribute("d", "M" + a[0].toFixed(2) + " " + a[1].toFixed(2) + " A90 90 0 " + (span > 720 ? 1 : 0) + " 1 " + b[0].toFixed(2) + " " + b[1].toFixed(2));
    hS.setAttribute("cx", a[0]); hS.setAttribute("cy", a[1]);
    hE.setAttribute("cx", b[0]); hE.setAttribute("cy", b[1]);
    hS.setAttribute("aria-valuenow", dial.s); hE.setAttribute("aria-valuenow", dial.e);
    hS.setAttribute("aria-valuetext", clock(dial.s)); hE.setAttribute("aria-valuetext", clock(dial.e));
    var hrs = span / 60;
    $("#dialH").textContent = (Number.isInteger(hrs) ? hrs : hrs.toFixed(1)) + "h";
    var free = 24 - hrs;
    $("#dialTxt").innerHTML = "Locked " + clock(dial.s) + " to " + clock(dial.e) + "<small>" + (Number.isInteger(free) ? free : free.toFixed(1)) + " h free each day. Runs " + esc(daysText()) + ".</small>";
  }
  function dragHandle(h, key, other) {
    function move(e) {
      var r = svg.getBoundingClientRect();
      var x = (e.clientX - r.left) / r.width * 240 - 120, y = (e.clientY - r.top) / r.height * 240 - 120;
      var ang = Math.atan2(y, x) + Math.PI / 2; if (ang < 0) ang += 2 * Math.PI;
      var m = (Math.round(ang / (2 * Math.PI) * 96) * 15) % 1440;
      if (m === dial[other]) return;
      dial[key] = m; drawDial();
    }
    h.addEventListener("pointerdown", function (e) {
      e.preventDefault(); h.setPointerCapture(e.pointerId); h.addEventListener("pointermove", move);
      $("#dialMsg").textContent = "Apps are paused inside this window and keep their data.";
    });
    var up = function (e) { h.removeEventListener("pointermove", move); try { h.releasePointerCapture(e.pointerId); } catch (x) {} };
    h.addEventListener("pointerup", up); h.addEventListener("pointercancel", up);
    h.addEventListener("keydown", function (e) {
      var step = e.shiftKey ? 60 : 15, d = e.key === "ArrowRight" || e.key === "ArrowUp" ? step : e.key === "ArrowLeft" || e.key === "ArrowDown" ? -step : 0;
      if (!d) return;
      e.preventDefault();
      var m = (dial[key] + d + 1440) % 1440;
      if (m === dial[other]) return;
      dial[key] = m; drawDial();
    });
  }
  dragHandle(hS, "s", "e"); dragHandle(hE, "e", "s");
  $("#days").addEventListener("click", function (e) {
    var b = e.target.closest(".pill");
    if (!b) return;
    var i = +b.getAttribute("data-d"), on = dial.days.reduce(function (a, v) { return a + v; }, 0);
    if (dial.days[i] && on === 1) return;
    dial.days[i] = dial.days[i] ? 0 : 1;
    b.setAttribute("aria-pressed", dial.days[i] ? "true" : "false");
    drawDial();
  });
  drawDial();

  /* ---------- fig. 03: request paths ---------- */
  var HOSTS = [["scrollbook.com", true], ["bet-now.com", true], ["wikipedia.org", false]];
  var flow = $("#flow");
  HOSTS.forEach(function (h, i) {
    var row = document.createElement("div");
    row.className = "fr";
    row.innerHTML = '<button class="host" aria-pressed="' + h[1] + '"><span>' + esc(h[0]) + "</span><em></em></button>" +
      '<div class="track"><span class="gate"></span><span class="dot" style="animation-delay:' + (i * 0.7) + 's"></span></div><div class="dest"></div>';
    flow.appendChild(row);
    var btn = $(".host", row), track = $(".track", row), dest = $(".dest", row), tag = $("em", row);
    function paint() {
      var blocked = btn.getAttribute("aria-pressed") === "true";
      track.classList.toggle("blocked", blocked); dest.classList.toggle("blocked", blocked);
      tag.textContent = blocked ? "BLOCKED" : "OPEN";
      dest.innerHTML = blocked ? "<b>127.0.0.1</b>stays in your phone" : "<b>the internet</b>direct, untouched";
    }
    btn.addEventListener("click", function () {
      btn.setAttribute("aria-pressed", btn.getAttribute("aria-pressed") === "true" ? "false" : "true");
      paint();
    });
    paint();
  });
})();
