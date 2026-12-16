/*
 * 定型化契約全文由伺服器的 /liff/contract-body.html 產生（條文範本＋店家的「契約設定」），
 * 預約頁、代客預約頁、公開契約頁、我的預約「查看契約」都用這支載入，避免各頁條文不一致。
 * 用法：StoreContract.load(容器元素, 版本) → Promise，成功時回傳契約版本，
 *       載入失敗或店家還沒設定契約時回傳 null。不給版本就是目前的契約。
 */
(function () {
  window.StoreContract = {
    load: function (el, version) {
      if (!el) return Promise.resolve(null);
      el.innerHTML = '<p style="color:#a29a8c">契約載入中…</p>';
      return fetch("/liff/contract-body.html" + (version ? "?version=" + encodeURIComponent(version) : ""), { cache: "no-cache" })
        .then(function (res) {
          if (!res.ok) throw new Error("HTTP " + res.status);
          return res.text();
        })
        .then(function (html) {
          el.innerHTML = html;
          var box = el.querySelector("[data-contract-version]");
          return box ? box.getAttribute("data-contract-version") : null;
        })
        .catch(function () {
          el.innerHTML =
            '<p style="color:#B3261E">契約載入失敗，請重新整理頁面；也可到 ' + location.origin + "/liff/contract.html 查看全文。</p>";
          return null;
        });
    },
  };
})();
