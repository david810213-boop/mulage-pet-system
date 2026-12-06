/*
 * 共用列表小工具：在 <table data-tt> 上自動加上搜尋、快捷篩選與收合。
 *
 * 用法：
 *   <table data-tt>                         只加搜尋＋收合
 *   <table data-tt data-tt-quick="0,3">     依第 0、3 欄（從 0 算起）的內容產生快捷按鈕
 *   <table data-tt data-tt-search="false">  不加搜尋框（頁面已有自己的搜尋）
 *   <table data-tt data-tt-limit="0">       不收合（已經分頁的列表）
 *   <td data-tt-value="未結帳">             快捷按鈕用這個值，不讀格子文字（格子裡有按鈕、表單時用）
 *
 * 只有資料列超過 10 筆才會出現工具列；空資料列（只有一格、跨欄）不算資料。
 * 其他程式用 hidden 屬性藏起來的列視為不符合，不會被這裡重新顯示。
 * tbody 內容由 JS 重畫時（例如寵物信息管理）會自動重新整理。
 */
(function () {
  "use strict";

  var LIMIT = 10;
  var MAX_CHIPS = 12;

  function injectStyle() {
    if (document.getElementById("tt-style")) return;
    var style = document.createElement("style");
    style.id = "tt-style";
    style.textContent =
      "tr.tt-hide{display:none!important}" +
      ".tt-bar{display:flex;flex-wrap:wrap;gap:6px 10px;align-items:center;margin:0 0 10px;font-size:12.5px}" +
      ".tt-bar input[type=search]{width:200px;max-width:100%;padding:6px 10px;font-size:13px}" +
      ".tt-group{display:flex;flex-wrap:wrap;gap:4px;align-items:center}" +
      ".tt-group-label{color:var(--brown-light,#999);margin-right:2px}" +
      ".tt-chip{border:0.5px solid var(--cream-300,#ddd);background:var(--white-warm,#fff);color:var(--brown-mid,#555);" +
      "border-radius:8px;padding:4px 10px;font-size:12px;cursor:pointer;font-family:inherit;white-space:nowrap}" +
      ".tt-chip.active{background:var(--brown-dark,#5a4632);border-color:var(--brown-dark,#5a4632);color:var(--cream-100,#fff)}" +
      ".tt-count{color:var(--brown-light,#999)}" +
      ".tt-more{display:block;margin:8px auto 0;border:0.5px solid var(--cream-300,#ddd);background:var(--white-warm,#fff);" +
      "color:var(--brown-mid,#555);border-radius:8px;padding:6px 16px;font-size:12.5px;cursor:pointer;font-family:inherit}" +
      ".tt-empty td{text-align:center;color:#aaa}";
    document.head.appendChild(style);
  }

  function clean(text) {
    return (text || "").replace(/\s+/g, " ").trim();
  }

  function cellValue(cell) {
    if (!cell) return "";
    if (cell.hasAttribute("data-tt-value")) return clean(cell.getAttribute("data-tt-value"));
    return clean(cell.textContent);
  }

  function dataRows(tbody) {
    return Array.prototype.filter.call(tbody.rows, function (tr) {
      if (tr.classList.contains("tt-empty") || tr.hasAttribute("data-tt-skip")) return false;
      // 「尚無資料」這種只有一格、跨欄的提示列不算資料
      return !(tr.cells.length === 1 && tr.cells[0].colSpan > 1);
    });
  }

  function headerLabels(table) {
    var head = table.tHead && table.tHead.rows[0];
    if (!head) return [];
    return Array.prototype.map.call(head.cells, function (th) {
      return clean(th.textContent).replace(/（.*$/, "");
    });
  }

  function enhance(table) {
    if (table.__tt) return table.__tt.refresh();
    var tbody = table.tBodies[0];
    if (!tbody) return;

    var state = { query: "", picks: {}, expanded: false };
    var quickCols = (table.getAttribute("data-tt-quick") || "")
      .split(",").map(function (s) { return parseInt(s, 10); })
      .filter(function (n) { return !isNaN(n); });
    var withSearch = table.getAttribute("data-tt-search") !== "false";
    var limitAttr = parseInt(table.getAttribute("data-tt-limit"), 10);
    var limit = isNaN(limitAttr) ? LIMIT : limitAttr;

    // 工具列放在表格外層的捲動容器前面，避免跟著表格一起橫向捲動
    var anchor = table;
    var parent = table.parentElement;
    if (parent && /auto|scroll/.test(getComputedStyle(parent).overflowX) && parent.children.length === 1) {
      anchor = parent;
    }
    var bar = document.createElement("div");
    bar.className = "tt-bar";
    anchor.parentNode.insertBefore(bar, anchor);
    var more = document.createElement("button");
    more.type = "button";
    more.className = "tt-more";
    anchor.parentNode.insertBefore(more, anchor.nextSibling);
    more.addEventListener("click", function () {
      state.expanded = !state.expanded;
      apply();
    });

    var search, count;

    function buildBar() {
      bar.innerHTML = "";
      if (withSearch) {
        search = document.createElement("input");
        search.type = "search";
        search.placeholder = "搜尋這個列表…";
        search.value = state.query;
        search.setAttribute("aria-label", "搜尋這個列表");
        search.addEventListener("input", function () {
          state.query = search.value;
          state.expanded = false;
          apply();
        });
        bar.appendChild(search);
      }
      var labels = headerLabels(table);
      var rows = dataRows(tbody);
      quickCols.forEach(function (col) {
        var seen = [];
        rows.forEach(function (tr) {
          var v = cellValue(tr.cells[col]);
          if (v && v.length <= 20 && seen.indexOf(v) < 0) seen.push(v);
        });
        if (seen.length < 2 || seen.length > MAX_CHIPS) return;
        var group = document.createElement("div");
        group.className = "tt-group";
        var label = document.createElement("span");
        label.className = "tt-group-label";
        label.textContent = (labels[col] || "篩選") + "：";
        group.appendChild(label);
        ["全部"].concat(seen).forEach(function (v) {
          var chip = document.createElement("button");
          chip.type = "button";
          chip.className = "tt-chip";
          chip.textContent = v;
          var isAll = v === "全部";
          if ((isAll && !state.picks[col]) || state.picks[col] === v) chip.classList.add("active");
          chip.addEventListener("click", function () {
            if (isAll) delete state.picks[col];
            else state.picks[col] = v;
            Array.prototype.forEach.call(group.querySelectorAll(".tt-chip"), function (c) {
              c.classList.toggle("active", c === chip);
            });
            state.expanded = false;
            apply();
          });
          group.appendChild(chip);
        });
        bar.appendChild(group);
      });
      count = document.createElement("span");
      count.className = "tt-count";
      bar.appendChild(count);
    }

    function matches(tr) {
      if (tr.hidden) return false;
      var q = state.query.trim().toLowerCase();
      if (q && clean(tr.textContent).toLowerCase().indexOf(q) < 0) return false;
      for (var col in state.picks) {
        if (cellValue(tr.cells[col]) !== state.picks[col]) return false;
      }
      return true;
    }

    function apply() {
      var rows = dataRows(tbody);
      var oldEmpty = tbody.querySelector("tr.tt-empty");
      if (oldEmpty) oldEmpty.remove();

      var active = rows.length > LIMIT;
      bar.style.display = active ? "" : "none";
      if (!active) {
        rows.forEach(function (tr) { tr.classList.remove("tt-hide"); });
        more.style.display = "none";
        return;
      }
      var matched = rows.filter(matches);
      var shown = 0;
      rows.forEach(function (tr) {
        var ok = matched.indexOf(tr) >= 0 && (state.expanded || limit === 0 || shown < limit);
        if (ok) shown++;
        tr.classList.toggle("tt-hide", !ok);
      });
      var filtering = state.query.trim() !== "" || Object.keys(state.picks).length > 0;
      count.textContent = filtering ? "符合 " + matched.length + " 筆（共 " + rows.length + " 筆）" : "共 " + rows.length + " 筆";

      if (matched.length === 0) {
        var tr = document.createElement("tr");
        tr.className = "tt-empty";
        var td = document.createElement("td");
        td.colSpan = (table.tHead && table.tHead.rows[0] ? table.tHead.rows[0].cells.length : 1);
        td.textContent = "沒有符合的資料";
        tr.appendChild(td);
        tbody.appendChild(tr);
      }
      if (limit > 0 && matched.length > limit) {
        more.style.display = "";
        more.textContent = state.expanded ? "收合，只顯示前 " + limit + " 筆" : "顯示全部 " + matched.length + " 筆 ▾";
      } else {
        more.style.display = "none";
      }
    }

    function refresh() {
      buildBar();
      apply();
    }

    table.__tt = { refresh: refresh };
    refresh();

    // tbody 被 JS 重畫、或其他程式切換 hidden 時重新整理
    var timer = null;
    new MutationObserver(function (mutations) {
      // 自己加減的「沒有符合的資料」列不算，否則會無限重畫
      var external = mutations.some(function (m) {
        if (m.type === "attributes") return true;
        var nodes = Array.prototype.slice.call(m.addedNodes).concat(Array.prototype.slice.call(m.removedNodes));
        return nodes.some(function (n) { return !(n.classList && n.classList.contains("tt-empty")); });
      });
      if (!external) return;
      clearTimeout(timer);
      timer = setTimeout(refresh, 50);
    }).observe(tbody, { childList: true, subtree: true, attributes: true, attributeFilter: ["hidden"] });
  }

  function init() {
    injectStyle();
    Array.prototype.forEach.call(document.querySelectorAll("table[data-tt]"), enhance);
  }

  window.TableTools = { init: init, refresh: function (table) { enhance(table); } };

  if (document.readyState === "loading") {
    document.addEventListener("DOMContentLoaded", init);
  } else {
    init();
  }
})();
