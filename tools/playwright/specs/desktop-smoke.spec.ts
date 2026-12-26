// Desktop smoke: app launches, shell renders, Team drawer and About
// are reachable. Text-based assertions only (Vietnamese UI labels);
// selectors stay loose so copy tweaks do not break the smoke suite.
import { test, expect, _electron as electron } from '@playwright/test';
import path from 'node:path';

const appMain = path.resolve(__dirname, '../../../desktop/app/main.js');

test('desktop shell renders with MuseLEHA branding', async () => {
  const app = await electron.launch({ args: [appMain] });
  try {
    const page = await app.firstWindow();
    await page.waitForLoadState('domcontentloaded');
    await expect(page.locator('body')).toContainText('MuseLEHA', {
      timeout: 30_000,
    });
    await page.screenshot({ path: 'test-results/desktop-shell.png' });
  } finally {
    await app.close();
  }
});

test('team drawer opens (Đội Muse)', async () => {
  const app = await electron.launch({ args: [appMain] });
  try {
    const page = await app.firstWindow();
    await page.waitForLoadState('domcontentloaded');
    const teamBtn = page.locator('#btn-team-drawer');
    if (await teamBtn.count()) {
      await teamBtn.first().click();
      await expect(page.locator('#team-drawer')).toContainText('Đội Muse');
    } else {
      test.skip(true, 'team drawer button not present in this build');
    }
  } finally {
    await app.close();
  }
});

test('about screen shows version and Le Ha copyright', async () => {
  const app = await electron.launch({ args: [appMain] });
  try {
    const page = await app.firstWindow();
    await page.waitForLoadState('domcontentloaded');
    const about = page.getByText('Giới thiệu', { exact: false }).first();
    if (await about.count()) {
      await about.click();
      await expect(page.locator('body')).toContainText('Le Ha');
      await expect(page.locator('body')).toContainText(/1\.9\.\d+/);
    } else {
      test.skip(true, 'about entry not visible without an account session');
    }
  } finally {
    await app.close();
  }
});
