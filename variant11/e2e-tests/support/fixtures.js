const base = require('@playwright/test');
const { StorePage } = require('../pages/StorePage');

// Фікстура `store` дає кожному тесту власний Page Object.
const test = base.test.extend({
  store: async ({ page }, use) => {
    await use(new StorePage(page));
  },
});

module.exports = { test, expect: base.expect };
