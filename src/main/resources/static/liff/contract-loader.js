/*
 * 定型化契約全文只有一份（/liff/contract-body.html），
 * 預約頁、代客預約頁、公開契約頁、我的預約「查看契約」都用這支載入，避免各頁條文不一致。
 * 用法：MulageContract.load(容器元素) → Promise（成功時回傳契約版本字串）
 *       MulageContract.load(容器元素, "2026-11-17") → 載入當時簽署的封存版本；沒有封存檔時改載入目前版本，
 *       呼叫端用回傳的版本字串判斷實際載入的是哪一版。
 */
(function () {
  var CURRENT = "/liff/contract-body.html?v=20261216";
  var cache = {};

  function fetchBody(url) {
    if (!cache[url]) {
      cache[url] = fetch(url, { cache: "no-cache" }).then(function (res) {
        if (!res.ok) throw new Error("HTTP " + res.status);
        return res.text();
      });
      cache[url].catch(function () {
        delete cache[url];
      });
    }
    return cache[url];
  }

  // 版本會組進網址，只接受日期格式
  function archiveUrl(version) {
    return /^\d{4}-\d{2}-\d{2}$/.test(version || "") ? "/liff/contract-body-" + version + ".html" : null;
  }

  function show(el, html) {
    el.innerHTML = html;
    var box = el.querySelector("[data-contract-version]");
    return box ? box.getAttribute("data-contract-version") : null;
  }

  window.MulageContract = {
    load: function (el, version) {
      if (!el) return Promise.resolve(null);
      el.innerHTML = '<p style="color:#a29a8c">契約載入中…</p>';
      var archive = archiveUrl(version);
      var body = archive
        ? fetchBody(archive).catch(function () {
            return fetchBody(CURRENT);
          })
        : fetchBody(CURRENT);
      return body
        .then(function (html) {
          return show(el, html);
        })
        .catch(function () {
          el.innerHTML =
            '<p style="color:#B3261E">契約載入失敗，請重新整理頁面；也可到 https://mulage-pet.com/liff/contract.html 查看全文。</p>';
          return null;
        });
    },
  };
})();
