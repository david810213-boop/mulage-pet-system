/*
 * 下拉選單加關鍵字搜尋：<select data-search="提示文字"> 上方會自動加一個搜尋框，
 * 輸入後只留下名稱或 data-keywords（例如條碼）含有關鍵字的選項；多個關鍵字用空白隔開，要全部符合。
 * iPhone Safari 不會隱藏 <option>，所以用移除、放回選項的方式篩選。
 */
(function () {
  function words(text) {
    return (text || "").toLowerCase().trim().split(/\s+/).filter(Boolean);
  }

  function enhance(select) {
    if (select.dataset.searchReady) return;
    select.dataset.searchReady = "1";
    var all = Array.prototype.slice.call(select.options);
    var haystack = all.map(function (o) {
      return (o.text + " " + (o.dataset.keywords || "")).toLowerCase();
    });

    var input = document.createElement("input");
    input.type = "search";
    input.className = "select-search";
    input.placeholder = select.dataset.search || "輸入關鍵字搜尋";
    input.setAttribute("aria-label", input.placeholder);
    input.autocomplete = "off";
    input.style.width = "100%";
    input.style.marginBottom = "6px";
    input.style.boxSizing = "border-box";

    var empty = document.createElement("div");
    empty.className = "select-search-empty";
    empty.textContent = "找不到符合的項目";
    empty.hidden = true;
    empty.style.fontSize = "12px";
    empty.style.color = "#c62828";
    empty.style.marginTop = "4px";

    select.parentNode.insertBefore(input, select);
    select.parentNode.insertBefore(empty, select.nextSibling);

    function apply() {
      var q = words(input.value);
      var keep = select.value;
      var matched = all.filter(function (o, i) {
        return q.every(function (w) { return haystack[i].indexOf(w) >= 0; });
      });
      select.innerHTML = "";
      matched.forEach(function (o) { select.appendChild(o); });
      if (matched.some(function (o) { return o.value === keep; })) {
        select.value = keep;
      } else if (matched.length) {
        select.selectedIndex = 0;
      }
      empty.hidden = matched.length > 0;
      select.dispatchEvent(new Event("change", { bubbles: true }));
    }

    input.addEventListener("input", apply);
    // 搜尋框在表單裡，按 Enter 不要直接送出（避免還沒確認就加入商品）
    input.addEventListener("keydown", function (e) {
      if (e.key === "Enter") e.preventDefault();
    });
  }

  function init() {
    document.querySelectorAll("select[data-search]").forEach(enhance);
  }
  if (document.readyState === "loading") {
    document.addEventListener("DOMContentLoaded", init);
  } else {
    init();
  }
  window.SelectSearch = { enhance: enhance };
})();
