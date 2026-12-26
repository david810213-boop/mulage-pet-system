/*
 * 員工手機版：右上角頭像切換使用者，以及閒置後詢問「現在是誰在操作？」。
 * 切換用 API 換掉登入 Cookie。開單、核對、結帳頁（有 .op-strip）只更新畫面上的名字、不重新載入，
 * 已勾選的項目、備注、簽名才不會不見；其他頁面重新載入，權限不同的按鈕才會正確。
 * 設計見 docs/adr/0028-mobile-switch-user.md。
 */
(function () {
  "use strict";

  var ACTIVE_KEY = "mulage.lastActive";
  var API = "/api/admin/staff-sessions";

  var chip = document.querySelector(".op-chip");
  var sheet = document.getElementById("swSheet");
  if (!chip || !sheet) return;

  // 管理員在「更多 → 閒置詢問操作人」設定，0 表示不詢問
  var idleMs = Number(sheet.dataset.idleMinutes) * 60 * 1000;

  function $(id) { return document.getElementById(id); }

  var grid = $("swGrid"), err = $("swErr"), adminMore = $("swAdminMore");
  var keepPage = !!document.querySelector(".op-strip");
  var current = {
    id: Number(chip.dataset.opId),
    name: chip.querySelector("[data-op-name]").textContent,
    admin: chip.dataset.opAdmin === "true"
  };
  var others = [];
  var isOpen = false, idleMode = false, busy = false;
  var target = null, pin = "", opener = null;

  // ── API ──
  // 後端或代理可能回純文字錯誤，能解析成 JSON 才當 JSON 用
  function call(url, options) {
    return fetch(url, options).then(function (res) {
      return res.text().then(function (text) {
        var body = null;
        try { body = JSON.parse(text); } catch (e) { /* 純文字錯誤 */ }
        if (res.ok && body) return body;
        var error = new Error((body && body.message) || "切換失敗，請再試一次");
        error.status = res.status;
        throw error;
      });
    }, function () {
      throw new Error("連不上網路，請再試一次");
    });
  }

  function goLogin() {
    window.location.href = "/auth/login?redirect=" + encodeURIComponent(window.location.pathname);
  }

  // ── 畫面 ──
  function showError(message) {
    err.textContent = message || "";
    err.hidden = !message;
  }

  function paintAvatar(el, person) {
    el.className = "op-av c" + (person.id % 6);
    el.textContent = person.name.slice(-1);
  }

  function setCurrent(person) {
    current = person;
    chip.dataset.opId = person.id;
    chip.setAttribute("aria-label", "目前操作：" + person.name + "，按一下切換");
    document.querySelectorAll("[data-op-name]").forEach(function (el) { el.textContent = person.name; });
    document.querySelectorAll("[data-op-av]").forEach(function (el) { paintAvatar(el, person); });
  }

  function card(person, label, onClick) {
    var b = document.createElement("button");
    b.type = "button";
    var av = document.createElement("span");
    paintAvatar(av, person);
    var name = document.createElement("span");
    name.textContent = person.name;
    var small = document.createElement("small");
    small.textContent = label;
    b.append(av, name, small);
    b.addEventListener("click", onClick);
    return b;
  }

  function renderPick(showAdmins) {
    grid.textContent = "";
    var me = card(current, idleMode ? "是我，繼續" : "目前操作", close);
    me.classList.add("on");
    grid.append(me);
    others.forEach(function (p) {
      if (p.admin && !showAdmins) return;
      grid.append(card(p, p.admin ? "管理員" : "員工", function () { showPin(p); }));
    });
    adminMore.hidden = showAdmins || !others.some(function (p) { return p.admin; });
  }

  function showPick() {
    target = null;
    $("swPick").hidden = false;
    $("swPin").hidden = true;
    sheet.setAttribute("aria-labelledby", "swTitle");
    $("swSub").textContent = idleMode ? "已經一段時間沒有操作，請確認一下"
      : keepPage ? "切換後會留在這張單，不用重新找" : "選自己的名字，再輸入 PIN 碼";
    showError("");
    renderPick(false);
  }

  function showPin(person) {
    target = person;
    paintAvatar($("swPinAv"), person);
    $("swPinTitle").textContent = "切換成" + person.name;
    $("swPinSub").textContent = "請" + person.name + "輸入自己的 4 位數 PIN 碼";
    $("swPick").hidden = true;
    $("swPin").hidden = false;
    sheet.setAttribute("aria-labelledby", "swPinTitle");
    showError("");
    setPin("");
  }

  function setPin(value) {
    pin = value;
    var dots = $("swDots");
    dots.setAttribute("aria-label", "已輸入 " + pin.length + " 碼");
    Array.prototype.forEach.call(dots.children, function (dot, i) { dot.classList.toggle("on", i < pin.length); });
  }

  function open(idle) {
    if (isOpen) return;
    isOpen = true;
    idleMode = idle;
    opener = document.activeElement;
    showPick();
    document.body.classList.add("sw-open");
    sheet.focus({ preventScroll: true });
    call(API + "/current").then(function (data) {
      if (!isOpen) return;
      setCurrent(data.current);
      others = data.candidates;
      // 沒有別人可以切換（只有一個人用這套系統）就不用問
      if (idle && !others.length) { close(); return; }
      if (!target) renderPick(false);
    }).catch(function (e) {
      if (e.status === 401) { goLogin(); return; }
      if (isOpen) showError(e.message);
    });
  }

  function close() {
    isOpen = false;
    idleMode = false;
    document.body.classList.remove("sw-open");
    setPin("");
    touch(true);
    if (opener && opener.focus) opener.focus({ preventScroll: true });
  }

  function submit() {
    busy = true;
    showError("");
    call(API, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ targetUserId: target.id, pin: pin })
    }).then(function (data) {
      busy = false;
      others = data.candidates;
      setCurrent(data.current);
      close();
      if (keepPage) toast("已換成 " + data.current.name);
      else window.location.reload();
    }).catch(function (e) {
      busy = false;
      if (e.status === 401) { goLogin(); return; }
      setPin("");
      showError(e.message);
    });
  }

  function press(key) {
    if (busy || !target) return;
    if (key === "del") { setPin(pin.slice(0, -1)); return; }
    if (pin.length >= 4) return;
    showError("");
    setPin(pin + key);
    if (pin.length === 4) submit();
  }

  function toast(message) {
    var el = document.createElement("div");
    el.className = "toast";
    el.setAttribute("role", "status");
    el.textContent = message;
    document.body.append(el);
  }

  document.querySelectorAll("[data-switch-user]").forEach(function (b) {
    b.addEventListener("click", function () { open(false); });
  });
  $("swKeys").addEventListener("click", function (e) {
    var key = e.target.closest("[data-sw-key]");
    if (key) press(key.dataset.swKey);
  });
  $("swBack").addEventListener("click", function () { if (!busy) showPick(); });
  adminMore.addEventListener("click", function () { renderPick(true); });
  $("swDim").addEventListener("click", function () { if (!idleMode && !busy) close(); });
  document.addEventListener("keydown", function (e) {
    if (!isOpen) return;
    if (e.key === "Escape" && !idleMode && !busy) close();
    else if (/^\d$/.test(e.key)) press(e.key);
    else if (e.key === "Backspace") press("del");
  });

  // ── 閒置詢問 ──
  // 時間存在 localStorage，換頁、鎖螢幕後再打開都算得到。記下是哪一次登入，剛登入或剛切換完不會馬上問
  var memory = null;

  function session() {
    var m = document.cookie.match(/(?:^|;\s*)XSRF-TOKEN=([^;]{0,8})/);
    return m ? m[1] : "";
  }

  function lastActive() {
    try {
      return JSON.parse(localStorage.getItem(ACTIVE_KEY)) || memory;
    } catch (e) {
      return memory;
    }
  }

  function touch(force) {
    var now = Date.now();
    if (!force && memory && now - memory.at < 5000 && memory.session === session()) return;
    memory = { at: now, session: session() };
    try { localStorage.setItem(ACTIVE_KEY, JSON.stringify(memory)); } catch (e) { /* 無痕模式存不了，用 memory */ }
  }

  function askIfIdle() {
    if (isOpen || !idleMs) return false;
    var last = lastActive();
    if (!last || last.session !== session() || Date.now() - last.at < idleMs) return false;
    open(true);
    return true;
  }

  // 閒置後的第一下只用來跳出詢問，不能同時按到「確認收款」之類的按鈕
  var swallowUntil = 0;
  document.addEventListener("pointerdown", function () {
    if (isOpen) return;
    if (askIfIdle()) swallowUntil = Date.now() + 800;
    else touch(false);
  }, true);
  document.addEventListener("click", function (e) {
    if (Date.now() < swallowUntil) { e.preventDefault(); e.stopPropagation(); swallowUntil = 0; }
  }, true);
  document.addEventListener("keydown", function () { if (!isOpen && !askIfIdle()) touch(false); }, true);

  // ── 上一頁、切回分頁時，畫面可能還停在切換前的名字 ──
  function syncCurrent() {
    if (isOpen) return;
    call(API + "/current").then(function (data) {
      if (isOpen || data.current.id === current.id) return;
      if (keepPage) setCurrent(data.current);
      else window.location.reload();
    }).catch(function () { /* 沒有網路時維持原樣，送出時後端會再檢查登入 */ });
  }

  window.addEventListener("pageshow", function (e) {
    var nav = performance.getEntriesByType("navigation")[0];
    if (e.persisted || (nav && nav.type === "back_forward")) syncCurrent();
  });
  document.addEventListener("visibilitychange", function () {
    if (document.visibilityState === "visible" && !askIfIdle()) syncCurrent();
  });

  if (!askIfIdle()) touch(true);
  setInterval(function () { if (document.visibilityState === "visible") askIfIdle(); }, 15000);
})();
