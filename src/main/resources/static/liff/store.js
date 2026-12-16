/*
 * LIFF 頁面共用：把後台「店家設定」的店名、Logo、主色套到頁面上。
 * 設定內容在 window.STORE，由伺服器的 /liff/store-config.js 產生，要在這支檔案之前載入；
 * 這支要放在 <title> 之後的 <head> 裡，標題才不會先閃出沒有店名的版本。
 *
 * 頁面上的寫法：
 *   <title>我的預約</title>                  → 「我的預約 | 店名」
 *   <title data-store="displayName">…</title> → 只顯示店名
 *   <span data-store="shortName"></span>     → 填入 STORE.shortName
 *   <img data-store-logo alt="" />           → 店家的 Logo，沒有設定時整個拿掉
 */
(function () {
  "use strict";

  var store = window.STORE;

  var title = document.querySelector("title");
  if (title) {
    document.title = title.dataset.store ? store[title.dataset.store] : title.textContent + " | " + store.displayName;
  }

  if (store.themeColor) {
    var root = document.documentElement.style;
    root.setProperty("--primary", store.themeColor);
    root.setProperty("--primary-deep", store.themeDarkColor);
    root.setProperty("--forest", store.themeColor);
  }

  document.addEventListener("DOMContentLoaded", function () {
    document.querySelectorAll("body [data-store]").forEach(function (el) {
      el.textContent = store[el.dataset.store] || "";
    });
    document.querySelectorAll("img[data-store-logo]").forEach(function (img) {
      if (store.logoUrl) {
        img.alt = store.shortName;
        img.src = store.logoUrl;
      } else {
        img.remove();
      }
    });
  });
})();
