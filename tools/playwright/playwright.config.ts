// Playwright (test-only) config for Desktop UI smoke tests.
// Not a runtime dependency; install dev-only per docs/TOOLS-1.9.8.md.
// The Desktop app is Electron, so specs launch it via _electron and
// assert on rendered text (no production code changes needed).
import { defineConfig } from '@playwright/test';

export default defineConfig({
  testDir: './specs',
  timeout: 60_000,
  retries: 0,
  workers: 1,
  reporter: [['list']],
  use: {
    trace: 'retain-on-failure',
    screenshot: 'only-on-failure',
  },
});
