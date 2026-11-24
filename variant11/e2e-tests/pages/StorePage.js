// Page Object для сторінки магазину (SUT C). Стабільні локатори: підписи полів, ролі, data-testid.
const { expect } = require('@playwright/test');

class StorePage {
  constructor(page) {
    this.page = page;

    // Форма нового замовлення
    this.orderForm = page.getByTestId('order-form');
    this.referenceInput = this.orderForm.getByLabel('Код замовлення');
    this.productIdInput = this.orderForm.getByLabel('Ідентифікатор товару', { exact: true });
    this.quantityInput = this.orderForm.getByLabel('Кількість');
    this.premiumCheckbox = this.orderForm.getByLabel('Преміальний покупець');
    this.couponCheckbox = this.orderForm.getByLabel('Купон підтверджено');
    this.submitOrderButton = this.orderForm.getByRole('button', { name: 'Оформити замовлення' });

    // Результат замовлення
    this.orderResult = page.getByTestId('order-result');
    this.orderReference = this.orderResult.getByRole('heading');
    this.orderId = page.getByTestId('order-id');
    this.orderStatus = page.getByTestId('order-status');
    this.orderTotal = page.getByTestId('order-total');
    this.returnButton = this.orderResult.getByRole('button', { name: 'Повернути замовлення' });

    // Повідомлення (role=status — інформація, role=alert — помилка)
    this.notice = page.getByRole('status');
    this.error = page.getByRole('alert');
  }

  async open() {
    await this.page.goto('/index.html');
    await expect(this.orderForm).toBeVisible();
  }

  /** Пряме посилання на замовлення: UI сам завантажує його з backend. */
  async openOrder(id) {
    await this.page.goto(`/index.html?order=${id}`);
  }

  async placeOrder({ reference, productId, quantity = 1, premium = false, coupon = false }) {
    await this.referenceInput.fill(reference);
    await this.productIdInput.fill(String(productId));
    await this.quantityInput.fill(String(quantity));
    await this.premiumCheckbox.setChecked(premium);
    await this.couponCheckbox.setChecked(coupon);
    await this.submitOrderButton.click();
  }

  async returnOrder() {
    await this.returnButton.click();
  }

  async currentOrderId() {
    await expect(this.orderId).toHaveText(/^\d+$/);
    return Number(await this.orderId.textContent());
  }

  async expectNotice(text) {
    await expect(this.notice).toHaveText(text);
  }

  async expectError(text) {
    await expect(this.error).toHaveText(text);
  }

  /** Перевірка відображеного замовлення (очікування умови з auto-retry, без sleep). */
  async expectOrder({ reference, status, totalKopecks }) {
    await expect(this.orderResult).toBeVisible();
    if (reference !== undefined) await expect(this.orderReference).toHaveText(reference);
    if (status !== undefined) await expect(this.orderStatus).toHaveAttribute('data-status', status);
    if (totalKopecks !== undefined) await expect(this.orderTotal).toHaveAttribute('data-kopecks', String(totalKopecks));
  }
}

module.exports = { StorePage };
