// Called by verify_company_scroll.py --screenshots. Requires Playwright with Chromium.
const { chromium } = require('playwright');
const assert = require('node:assert/strict');
const fs = require('node:fs');

async function capture(spec) {
  const browser = await chromium.launch({ executablePath: process.env.CHROME_EXECUTABLE, headless: true });
  try {
    const page = await browser.newPage({ viewport: { width: 1180, height: 1080 }, deviceScaleFactor: 1.25 });
    await page.goto(spec.base + '/swagger-ui/index.html');
    const operation = page.locator('.opblock-get').filter({
      has: page.locator('.opblock-summary-path[data-path="' + spec.path + '"]')
    });
    await operation.locator('.opblock-summary-control').click();
    await operation.getByRole('button', { name: 'Try it out', exact: true }).click();
    for (const [name, value] of Object.entries(spec.params)) {
      const control = operation.locator('tr[data-param-name="' + name + '"]').locator('input, select').first();
      if (await control.evaluate(element => element.tagName) === 'SELECT') {
        await control.selectOption(String(value));
      } else {
        await control.fill(String(value));
      }
    }
    const received = page.waitForResponse(response =>
      response.request().method() === 'GET' && new URL(response.url()).pathname === spec.path);
    await operation.getByRole('button', { name: 'Execute', exact: true }).click();
    const response = await received;
    assert.equal(response.status(), spec.status);
    assert.deepEqual(await response.json(), spec.expected);
    const live = operation.locator('.live-responses-table');
    await live.locator('.response-col_status').filter({ hasText: String(spec.status) }).first().waitFor();
    const displayed = live.locator('.response-col_description pre').first();
    await displayed.waitFor();
    // Keep the actual request URL, HTTP status and complete JSON in a single crop.
    // Only the height/wrapping of the response panel is adjusted.
    await page.addStyleTag({ content: '.swagger-ui .responses-inner pre, .swagger-ui .responses-inner .highlight-code { max-height: none !important; white-space: pre-wrap !important; overflow-wrap: anywhere; }' });
    const start = operation.locator('.request-url').first();
    const clip = await start.evaluate((element, endpoint) => {
      const op = element.closest('.opblock');
      const pre = op.querySelector('.live-responses-table .response-col_description pre');
      const url = element.getBoundingClientRect();
      const json = pre.getBoundingClientRect();
      if (!element.textContent.includes(endpoint)) throw Error('Request URL is not visible');
      return { x: url.left + window.scrollX - 6, y: url.top + window.scrollY - 5,
               width: url.width + 12, height: json.bottom - url.top + 7 };
    }, spec.path);
    await page.screenshot({ path: spec.file, clip, fullPage: true, animations: 'disabled' });
  } finally {
    await browser.close();
  }
}

capture(JSON.parse(fs.readFileSync(0, 'utf8'))).catch(error => { console.error(error); process.exitCode = 1; });
