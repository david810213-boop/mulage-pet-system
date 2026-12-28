/*
 * 必填沒填的提醒，取代瀏覽器內建的小提示。
 * iPhone 從主畫面開啟、送出鈕固定在畫面底部時，內建提示常常不會出現，按了像沒反應。
 *
 * 1. 一般必填欄位（required、min、pattern…）自動處理：上方跳出訊息、捲到那一格、紅框並寫出原因。
 *    欄位名稱依序取 data-label、aria-label、<label>、placeholder。
 * 2. 簽名、時段這類不是輸入框的必填：FormReminder.extra(form, fn)，fn 回傳還沒完成的 [{ el, text }]。
 *    按有 formnovalidate 的按鈕（先保存）不檢查。
 * 3. 其他情況自己呼叫 FormReminder.show([{ el, text }])，el 可以省略。
 */
(function () {
  if (window.FormReminder) return;

  var RED = "#c62828";
  var marks = [];
  var extras = [];
  var pending = [];
  var toast = null;
  var toastTimer = null;

  function isChoice(el) {
    return el.type === "radio" || el.type === "checkbox";
  }

  function visible(el) {
    return !!el && el.getClientRects().length > 0;
  }

  function clean(text) {
    var t = (text || "").replace(/\s+/g, " ").replace(/[\s*：:]+$/, "").trim();
    return t.length > 30 ? t.slice(0, 30) + "…" : t;
  }

  function labelText(el) {
    var label = el.labels && el.labels[0];
    if (!label) {
      var field = el.closest(".field");
      label = field && field.querySelector("label");
    }
    if (!label) return "";
    var copy = label.cloneNode(true);
    copy.querySelectorAll("input, select, textarea, small, option").forEach(function (n) { n.remove(); });
    return clean(copy.textContent);
  }

  function nameOf(el) {
    return clean(el.dataset.label) || clean(el.getAttribute("aria-label")) || labelText(el)
      || clean(el.getAttribute("placeholder")) || "這一欄";
  }

  function reason(el) {
    var v = el.validity;
    var name = "「" + nameOf(el) + "」";
    var isDate = /^(date|time|month|datetime-local)$/.test(el.type);
    if (v.customError) return el.validationMessage;
    if (v.valueMissing) {
      if (el.type === "checkbox") return "請勾選" + name;
      return (el.tagName === "SELECT" || el.type === "radio" || el.type === "file" || isDate ? "請選擇" : "請填寫") + name;
    }
    if (v.tooShort) return name + "至少要 " + el.minLength + " 個字";
    if (v.tooLong) return name + "最多 " + el.maxLength + " 個字";
    if (v.rangeUnderflow) return name + (isDate ? "不能早於 " : "不能小於 ") + el.min;
    if (v.rangeOverflow) return name + (isDate ? "不能晚於 " : "不能大於 ") + el.max;
    return name + "格式不正確" + (el.title ? "：" + el.title : "");
  }

  function unmark(mark) {
    mark.box.style.outline = mark.outline;
    mark.box.style.outlineOffset = mark.offset;
    mark.note.remove();
    marks.splice(marks.indexOf(mark), 1);
  }

  /** 欄位本身看不到（隱藏或自製樣式）時，改標示外層看得到的區塊。 */
  function boxOf(el) {
    var box = isChoice(el) ? el.closest("fieldset") || el.closest("label") || el : el;
    while (box && !visible(box)) box = box.parentElement;
    return box;
  }

  function mark(item) {
    var box = item.el && boxOf(item.el);
    if (!box || box === document.body) return null;
    marks.slice().forEach(function (m) { if (m.box === box) unmark(m); });
    var note = document.createElement("div");
    note.textContent = item.text;
    note.style.cssText = "flex:1 0 100%;margin:6px 0;font-size:13px;font-weight:700;line-height:1.5;color:" + RED;
    var m = { box: box, el: item.el, note: note, outline: box.style.outline, offset: box.style.outlineOffset };
    box.style.outline = "2px solid " + RED;
    box.style.outlineOffset = "2px";
    var parent = window.getComputedStyle(box.parentElement);
    var row = /flex/.test(parent.display) && parent.flexWrap === "nowrap" && !/column/.test(parent.flexDirection);
    if (item.el.type === "radio") box.before(note);
    else (row ? box.parentElement : box).after(note);
    marks.push(m);
    return box;
  }

  function say(text, el) {
    if (toast) toast.remove();
    toast = document.createElement("div");
    toast.setAttribute("role", "alert");
    toast.textContent = text;
    toast.style.cssText = "position:fixed;left:16px;right:16px;top:calc(env(safe-area-inset-top, 0px) + 12px);"
      + "max-width:456px;margin:0 auto;padding:14px 16px;border-radius:14px;background:" + RED + ";color:#fff;"
      + "font-size:15px;font-weight:700;line-height:1.6;box-shadow:0 8px 24px rgba(0,0,0,.25);z-index:2147483000;"
      + "white-space:pre-line;cursor:pointer";
    toast.addEventListener("click", function () { toast.remove(); });
    // 開著的 dialog 會蓋住整個頁面，訊息要放進去才看得到
    ((el && el.closest("dialog[open]")) || document.body).appendChild(toast);
    clearTimeout(toastTimer);
    var shown = toast;
    toastTimer = setTimeout(function () { shown.remove(); }, 8000);
  }

  function show(items) {
    if (!items.length) return;
    var first = null;
    items.forEach(function (item) {
      for (var d = item.el && item.el.closest("details:not([open])"); d; d = d.parentElement.closest("details:not([open])")) {
        d.open = true;
      }
      var box = mark(item);
      if (!first && box) first = { box: box, el: item.el };
    });
    say(items.length === 1 ? items[0].text
      : "還有 " + items.length + " 項沒完成：\n" + items.map(function (i) { return "・" + i.text; }).join("\n"),
      items[0].el);
    if (!first) return;
    first.box.scrollIntoView({ block: "center", behavior: "smooth" });
    if (first.box === first.el && first.el.focus) first.el.focus({ preventScroll: true });
  }

  function missingExtras(form) {
    return extras.filter(function (x) { return x.form === form; })
      .reduce(function (all, x) { return all.concat(x.check() || []); }, []);
  }

  function flush() {
    var seen = [];
    var forms = [];
    var items = [];
    pending.forEach(function (el) {
      // 同一組單選每一個都會觸發，只提醒一次
      var dup = seen.some(function (s) {
        return s === el || (el.type === "radio" && s.type === "radio" && s.name === el.name && s.form === el.form);
      });
      if (dup || el.validity.valid) return;
      seen.push(el);
      if (el.form && forms.indexOf(el.form) < 0) forms.push(el.form);
      items.push({ el: el, text: reason(el) });
    });
    pending = [];
    forms.forEach(function (f) { items = items.concat(missingExtras(f)); });
    show(items);
  }

  document.addEventListener("invalid", function (e) {
    e.preventDefault();
    if (!pending.length) setTimeout(flush, 0);
    pending.push(e.target);
  }, true);

  function clearFor(target) {
    marks.slice().forEach(function (m) {
      var sameGroup = m.el.type === "radio" && target.type === "radio" && target.name === m.el.name;
      if (m.el === target || sameGroup || m.el.contains(target)) unmark(m);
    });
  }
  ["input", "change", "pointerdown"].forEach(function (type) {
    document.addEventListener(type, function (e) {
      // 點一下輸入框還不算填好，只有簽名板、時段這類區塊用點的
      if (type === "pointerdown" && /^(INPUT|SELECT|TEXTAREA|LABEL|OPTION)$/.test(e.target.tagName)) return;
      if (e.target instanceof Element) clearFor(e.target);
    }, true);
  });

  window.FormReminder = {
    show: show,
    extra: function (form, check) {
      extras.push({ form: form, check: check });
      form.addEventListener("submit", function (e) {
        if (e.submitter && e.submitter.formNoValidate) return;
        var missing = missingExtras(form);
        if (!missing.length) return;
        e.preventDefault();
        e.stopImmediatePropagation();
        show(missing);
      }, true);
    }
  };
})();
