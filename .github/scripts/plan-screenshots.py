import json, os, subprocess, traceback
from playwright.sync_api import sync_playwright

BASE = "http://127.0.0.1:8082"
OUT = "shots"
os.makedirs(OUT, exist_ok=True)
failed = []


def step(name):
    def wrap(fn):
        try:
            fn()
            print("ok", name)
        except Exception:
            failed.append(name)
            print("::warning::" + name)
            traceback.print_exc()
            try:
                page.screenshot(path=f"{OUT}/FAILED-{name}.png")
            except Exception:
                pass
    return wrap


def shot(name, first, last=None, pad=12):
    """從 first 拍到 last（含），寬度取內容區。"""
    page.evaluate("document.activeElement && document.activeElement.blur()")
    page.evaluate("document.querySelectorAll('.pe-scroll,.content').forEach(n => n.scrollLeft = 0)")
    first.scroll_into_view_if_needed()
    a = first.bounding_box()
    b = (last or first).bounding_box()
    sy = page.evaluate("window.scrollY")
    x = min(a["x"], b["x"]) - pad
    right = max(a["x"] + a["width"], b["x"] + b["width"]) + pad
    clip = {"x": max(0, x), "y": max(0, a["y"] + sy - pad), "width": right - max(0, x),
            "height": b["y"] + b["height"] - a["y"] + 2 * pad}
    page.screenshot(path=f"{OUT}/{name}.png", full_page=True, clip=clip)


with sync_playwright() as p:
    browser = p.chromium.launch(headless=False, args=["--lang=zh-TW"], env={**os.environ, "LANGUAGE": "zh_TW", "LANG": "zh_TW.UTF-8"})
    ctx = browser.new_context(viewport={"width": 1240, "height": 860}, device_scale_factor=1.5, locale="zh-TW",
                              timezone_id="Asia/Taipei")
    page = ctx.new_page()
    page.goto(BASE + "/auth/login")
    page.fill("#username", "admin@pet.com")
    page.fill("#password", "plan-screenshots-admin")
    page.click("button[type=submit]")
    page.wait_for_load_state("networkidle")
    print("登入後", page.url)

    def go(path):
        page.goto(BASE + path)
        page.wait_for_load_state("networkidle")

    @step("menu")
    def _():
        go("/admin/discount-rules")
        page.screenshot(path=f"{OUT}/00-menu.png")

    def new_rule(name, kind, percent, start, end):
        f = page.locator("#newRule")
        f.locator("[name=type]").select_option(kind)
        f.locator("[name=name]").fill(name)
        f.locator("[name=percent]").fill(percent)
        f.locator("[name=startDate]").fill(start)
        f.locator("[name=endDate]").fill(end)
        return f

    @step("discount")
    def _():
        go("/admin/discount-rules")
        cards = page.locator("form.dr-rule[data-id]")
        shot("01-discount-list", page.locator(".content h2").first, cards.nth(1))
        f = new_rule("春節檔期", "CAMPAIGN", "95", "2027-02-18", "2027-02-28")
        shot("02-discount-new", f)
        f.locator("button[type=submit]").click()
        page.wait_for_timeout(2500)
        shot("03-discount-saved", page.locator('form.dr-rule[data-name="春節檔期"]'))

    @step("combo")
    def _():
        go("/admin/discount-rules")
        f = new_rule("洗澡加購刷牙", "CAMPAIGN", "80", "2027-01-21", "2027-01-31")
        f.locator("[name=scope]").select_option("BATH")
        f.locator("summary").click()
        names = f.locator(".dr-combo-list label").all_inner_texts()
        print("可搭配的服務", names)
        pick = next((n for n in names if "刷牙" in n), None) or next(n for n in names if "牙" in n)
        box = f.locator(".dr-combo-list label", has_text=pick).first
        box.locator("input").check()
        box.scroll_into_view_if_needed()
        shot("04-discount-combo", f)

    @step("amount")
    def _():
        go("/admin/discount-rules")
        f = page.locator("#newRule")
        f.locator("[name=type]").select_option("FIRST_VISIT")
        f.locator("[name=name]").fill("首次來店折抵")
        f.locator("[name=mode]").select_option("amount")
        f.locator("[name=amountOff]").fill("100")
        shot("05-discount-amount", f)

    @step("tiers")
    def _():
        go("/admin/member-tiers")
        cards = page.locator("form.mt-tier[data-id]")
        shot("10-tier-list", page.locator(".content h2").first, cards.nth(1))
        f = page.locator("#newTier")
        f.locator("[name=name]").fill("金卡 2027")
        f.locator("[name=minAmount]").fill("15000")
        f.locator("[name=discountPercent]").fill("92")
        shot("12-tier-new", f)

    @step("tier-confirm")
    def _():
        go("/admin/member-tiers")
        f = page.locator('form.mt-tier[data-name="金卡"]')
        f.scroll_into_view_if_needed()
        f.locator("[name=discountPercent]").fill("92")
        seen = []

        def on_dialog(d):
            seen.append(d.message)
            subprocess.run(["sleep", "1.5"])
            subprocess.run(["import", "-window", "root", f"{OUT}/11-tier-confirm.png"])
            d.dismiss()

        page.once("dialog", on_dialog)
        f.locator("button[type=submit]").click()
        page.wait_for_timeout(3000)
        print("確認訊息", seen)

    @step("booking")
    def _():
        go("/admin/booking-policy")
        cards = page.locator(".bp-card")
        shot("20-booking-online", cards.nth(0))
        shot("21-booking-deposit", cards.nth(1))
        shot("22-booking-cancel", cards.nth(2))
        for i in range(3, cards.count()):
            shot(f"23-booking-{i}", cards.nth(i))

    @step("messages")
    def _():
        go("/admin/message-templates")
        shot("30-message-list", page.locator(".content h2").first, page.locator("details.mt").last)
        one = page.locator("details.mt").first
        if one.get_attribute("open") is None:
            one.locator("summary").click()
        page.wait_for_timeout(800)
        shot("31-message-edit", one)

    @step("store")
    def _():
        go("/admin/store-profile")
        t = page.locator(".sp-title")
        card = lambda text: page.locator(".card", has=page.locator(".sp-title", has_text=text)).last
        shot("40-store-basic", card("店名與聯絡方式"), card("營業時間"))
        shot("41-store-points", card("員工積分與獎金"), card("主色"))
        shot("42-store-logo", card("Logo 與圖示"))

    @step("contract")
    def _():
        go("/admin/contract")
        card = lambda text: page.locator(".card", has=page.locator(".ct-title", has_text=text)).last
        shot("50-contract-terms", card("時限與費用"))
        shot("51-contract-clinics", card("合作動物醫院"))
        shot("52-contract-versions", card("歷來版本"))

    @step("price-sheet")
    def _():
        go("/admin/price-sheets/edit")
        page.locator('[data-preset="dog"]').click()
        page.fill("#name", "捲毛犬（示範）")
        page.fill("#breeds", "貴賓、紅貴賓、比熊")
        page.fill("#category", "捲毛犬種")
        page.fill("#curlySplit", "3")
        rows = page.locator("[data-limit]").count()
        for r in range(rows):
            for c in range(2):
                low = 500 + r * 100 + c * 500
                cell = page.locator(f'[data-row="{r}"][data-col="{c}"]')
                cell.fill("" if r == rows - 1 else (str(low) if c == 0 else f"{low}-{low + 200}"))
        page.evaluate("window.scrollTo(0,0)")
        shot("60-price-edit", page.locator("#editor"))
        shot("62-price-grid", page.locator(".pe-legend", has_text="價格").last, page.locator("#grid tr").nth(3))
        page.click("#save")
        page.wait_for_timeout(2500)
        go("/admin/price-sheets")
        page.screenshot(path=f"{OUT}/61-price-list.png")

    @step("slots")
    def _():
        go("/appointments/slots-manage")
        page.screenshot(path=f"{OUT}/70-slots-full.png", full_page=True)
        save = page.locator(".template-save").first
        form = page.locator(".card", has=save).last
        form.scroll_into_view_if_needed()
        page.screenshot(path=f"{OUT}/71-slots.png")

    @step("pet-staff")
    def _():
        go("/admin/customers/demo1@example.com")
        page.screenshot(path=f"{OUT}/80-customer.png", full_page=True)
        page.get_by_text("寵物資料").first.click()
        page.wait_for_timeout(600)
        page.get_by_text("照片不可公開").first.scroll_into_view_if_needed()
        page.screenshot(path=f"{OUT}/81-photo-label.png")

    ctx.close()

    # 顧客的 LINE 頁面：用假的 LINE 登入，資料接口回傳示範內容
    phone = browser.new_context(viewport={"width": 390, "height": 844}, device_scale_factor=2, is_mobile=True,
                                has_touch=True, locale="zh-TW", timezone_id="Asia/Taipei")
    page = phone.new_page()

    @step("liff-pet")
    def _():
        page.route("**/liff/edge/2/sdk.js", lambda r: r.fulfill(content_type="text/javascript", body="""
            window.liff = { init: async () => {}, isLoggedIn: () => true, getIDToken: () => 'demo',
              login: () => {}, isInClient: () => true, closeWindow: () => {}, ready: Promise.resolve() };"""))

        def api(route):
            url = route.request.url
            body = {}
            if "/api/line/login" in url:
                body = {"token": "demo"}
            elif "/breed-groups" in url or "/cat-breeds" in url or "/me/pets" in url:
                body = []
            elif "/booking-window" in url:
                body = {"petSizeHint": ""}
            route.fulfill(content_type="application/json", body=json.dumps(body))

        page.route("**/api/**", api)
        page.goto(BASE + "/liff/add-pet.html")
        page.wait_for_timeout(2500)
        page.locator("#birthday").fill("2023-05-20")
        page.get_by_text("有", exact=True).last.scroll_into_view_if_needed()
        page.evaluate("selectRadio('foodAllergy','true',document.querySelector('[onclick*=\"foodAllergy\\', \\'true\"]'))")
        page.fill("#foodAllergyNote", "雞肉")
        page.evaluate("selectRadio('treatsAllowed','true',document.querySelector('[onclick*=\"treatsAllowed\\', \\'true\"]'))")
        page.evaluate("selectRadio('photoShare','true',document.querySelector('[onclick*=\"photoShare\\', \\'true\"]'))")
        first = page.locator(".field", has=page.locator("#birthday"))
        last = page.locator(".field", has=page.locator('[onclick*="photoShare"]')).last
        page.add_style_tag(content=".tabbar,nav,[class*=assistant],[id*=assistant],[class*=muma],[id*=muma]{display:none!important}")
        page.wait_for_timeout(500)
        shot("82-liff-add-pet", first, last)

    browser.close()

print("沒拍到：", failed)
