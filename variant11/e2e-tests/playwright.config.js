// ЛР10 — конфігурація Playwright.
// Backend (SUT B) разом з UI (SUT C) має бути запущений: у папці sut-b виконайте `mvn spring-boot:run`.
// Інший порт: BASE_URL=http://127.0.0.1:8081 npx playwright test
const { defineConfig, devices } = require('@playwright/test');

module.exports = defineConfig({
  testDir: './tests',
  timeout: 30_000,
  expect: { timeout: 7_000 },        // умовні очікування (auto-retry), а не sleep
  fullyParallel: true,               // тести незалежні: кожен створює власні дані
  workers: process.env.CI ? 2 : undefined,
  retries: 0,                        // retry не маскує нестабільність
  reporter: [
    ['list'],
    ['html', { open: 'never', outputFolder: 'playwright-report' }],
    ['junit', { outputFile: 'test-results/junit.xml' }],
  ],
  use: {
    baseURL: process.env.BASE_URL || 'http://127.0.0.1:8080',
    locale: 'uk-UA',
    // Діагностика при падінні: знімок екрана, trace і відео зберігаються лише для невдалих тестів.
    screenshot: 'only-on-failure',
    trace: 'retain-on-failure',
    video: 'retain-on-failure',
  },
  // Усі сценарії виконуються у двох браузерах (cross-browser).
  projects: [
    { name: 'chromium', use: { ...devices['Desktop Chrome'] } },
    { name: 'firefox', use: { ...devices['Desktop Firefox'] } },
  ],
});
