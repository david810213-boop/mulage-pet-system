/**
 * 會員姓名、毛孩名字、備注是顧客自己填的，組成 HTML 字串前一律先轉成純文字，
 * 否則有人把名字填成 HTML，員工打開頁面時就會執行裡面的程式。
 */
function escapeHtml(value) {
  if (value === null || value === undefined) return "";
  return String(value).replace(/[&<>"']/g, function (ch) {
    return { "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;" }[ch];
  });
}

/** 把 API 回傳資料裡的每一個字串都轉好，樣板字串直接使用即可，不會漏掉後來新增的欄位。 */
function escapeStrings(data) {
  if (typeof data === "string") return escapeHtml(data);
  if (Array.isArray(data)) return data.map(escapeStrings);
  if (data && typeof data === "object") {
    return Object.fromEntries(
      Object.entries(data).map(function (entry) {
        return [entry[0], escapeStrings(entry[1])];
      }),
    );
  }
  return data;
}
