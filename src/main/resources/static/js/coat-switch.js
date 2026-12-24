/* 開單頁直接修改毛長：存進毛孩資料後重新整理，讓項目與價格依新的毛長篩選。 */
(function () {
  "use strict";
  document.querySelectorAll("[data-coat-pet]").forEach(function (select) {
    select.addEventListener("change", function () {
      select.disabled = true;
      fetch("/api/admin/pets/" + encodeURIComponent(select.dataset.coatPet) + "/coat-type", {
        method: "PUT",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ coatType: select.value }),
      })
        .then(function (res) {
          return res.text().then(function (text) {
            if (res.ok) return;
            var message = "毛長沒有儲存，請再試一次";
            try { message = JSON.parse(text).message || message; } catch (e) { /* 不是 JSON 就用預設訊息 */ }
            throw new Error(message);
          });
        })
        .then(function () { location.reload(); })
        .catch(function (e) {
          select.value = select.dataset.saved;
          select.disabled = false;
          window.alert(e.message);
        });
    });
  });
})();
