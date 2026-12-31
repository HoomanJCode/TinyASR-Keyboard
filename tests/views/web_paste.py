"""Optional receiving-app check. Uses only synthetic fixtures in a temporary headless browser.
Run with Python Playwright and local Chromium. This does not exercise Android WebView or the IME.
"""
import os
import shutil

from playwright.sync_api import sync_playwright

HTML = """
<input id="copy">
<form>
<input id="grouped" inputmode="numeric" pattern="[0-9-]*">
<input id="single" inputmode="numeric" autocomplete="one-time-code">
<div id="accept"></div>
<div id="restrict"></div>
</form>
<script>
let submissions = 0, pastes = 0
document.querySelector("form").onsubmit = e => { e.preventDefault(); submissions++ }
document.addEventListener("paste", () => pastes++, true)
function setup(n) {
    for (let id of ["accept", "restrict"]) {
        let row = document.getElementById(id)
        row.innerHTML = '<input maxlength="1" inputmode="numeric">'.repeat(n)
        if (id === "accept") row.firstChild.onpaste = e => {
            const text = e.clipboardData.getData("text/plain")
            if (!/^[0-9]+$/.test(text) || text.length !== n) return
            e.preventDefault()
            Array.from(row.children).forEach((input, i) => input.value = text[i])
        }
    }
}
</script>"""


def verify():
    with sync_playwright() as p:
        browser = p.chromium.launch(executable_path=os.environ.get("CHROMIUM_BINARY") or shutil.which("chromium"), headless=True)
        page = browser.new_page()
        page.set_content(HTML)
        count = 0

        def paste(selector, value):
            nonlocal count
            source = page.locator("#copy")
            source.fill(value)
            source.select_text()
            source.press("Control+c")
            page.locator(selector).first.press("Control+v")
            count += 1
            assert page.evaluate("pastes") == count
            assert page.evaluate("submissions") == 0

        grouped = "1111-2222-3333-4444"
        paste("#grouped", grouped)
        assert page.locator("#grouped").input_value() == grouped
        for code in ["1234", "987654"]:
            page.evaluate("n => setup(n)", len(code))
            page.locator("#single").fill("")
            paste("#single", code)
            assert page.locator("#single").input_value() == code
            for mode in ["accept", "restrict"]:
                target = "#" + mode + " input"
                paste(target, code)
                values = page.locator(target).evaluate_all("a => a.map(input => input.value)")
                assert values == (list(code) if mode == "accept" else [code[0]] + [""] * (len(code)-1))
        print("Chromium", browser.version, count, "native paste events, zero submits")
        browser.close()


if __name__ == "__main__":
    verify()
