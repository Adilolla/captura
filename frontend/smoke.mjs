import { test } from 'node:test';
import assert from 'node:assert/strict';
import { chromium } from 'playwright-core';
import { spawn } from 'node:child_process';
import { once } from 'node:events';

test('landing page opens the intake form', {timeout: 60000}, async () => {
  const server = spawn('python3', ['-u', '-m', 'http.server', '0', '--bind', '127.0.0.1',
    '--directory', 'dist/captura/browser']);
  let browser;
  try {
    const [line] = await once(server.stdout, 'data');
    const port = line.toString().match(/port (\d+)/)[1];
    browser = await chromium.launch({channel: 'chrome'});
    const page = await browser.newPage();
    const errors = [];
    page.on('pageerror', error => errors.push(error.message));
    await page.goto(`http://127.0.0.1:${port}`, {waitUntil: 'domcontentloaded'});
    await page.getByText('Start scanning', {exact: true}).first().click();
    await page.locator('textarea').first().waitFor();
    assert.deepEqual(errors, []);
  } finally {
    server.kill();
    await browser?.close();
  }
});
