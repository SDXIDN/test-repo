// ЛР10 — UI/E2E сценарії магазину (варіант 11). Реальні backend і БД, жодних mock/stub.
// Персональне правило: 10% від 1000 грн (100 000 коп., включно) або за підтвердженим купоном.
const { test, expect } = require('../support/fixtures');
const { uid, createProduct, createOrder, getOrder } = require('../support/api');

test.describe('Інтернет-магазин: UI/E2E', () => {
  test('S1: створення замовлення через UI, коректне відображення і дані після reload', async ({ page, request, store }) => {
    const product = await createProduct(request, { unitPrice: 50000, stock: 20 }); // підготовка через API
    const reference = uid('E2E-O');

    await store.open();
    await store.placeOrder({ reference, productId: product.id, quantity: 1 });

    await store.expectNotice('Замовлення створено.');
    await store.expectOrder({ reference, status: 'CONFIRMED', totalKopecks: 50000 });

    // UI показує те, що реально збережено в backend/БД
    const orderId = await store.currentOrderId();
    expect(await getOrder(request, orderId)).toMatchObject({ reference, status: 'CONFIRMED', total: 50000 });

    // Reload: UI знову завантажує замовлення з backend за ?order=<id>
    await page.reload();
    await store.expectNotice('Замовлення завантажено.');
    await store.expectOrder({ reference, status: 'CONFIRMED', totalKopecks: 50000 });
  });

  test('S2: бізнес-дія «повернення» через UI та статус після reload', async ({ page, request, store }) => {
    const product = await createProduct(request);
    const order = await createOrder(request, { productId: product.id }); // підготовка через API

    await store.openOrder(order.id);
    await store.expectOrder({ reference: order.reference, status: 'CONFIRMED', totalKopecks: order.total });

    await store.returnOrder();
    await store.expectNotice('Замовлення повернено.');
    await store.expectOrder({ status: 'RETURNED', totalKopecks: order.total }); // сума зберігається

    await page.reload();
    await store.expectOrder({ reference: order.reference, status: 'RETURNED', totalKopecks: order.total });
    expect((await getOrder(request, order.id)).status).toBe('RETURNED');
  });

  test('S3: повторне повернення — бізнес-відмова backend (409) показується в UI', async ({ request, store }) => {
    const product = await createProduct(request);
    const order = await createOrder(request, { productId: product.id });

    await store.openOrder(order.id);
    await store.returnOrder();
    await store.expectNotice('Замовлення повернено.');

    await store.returnOrder(); // заборонена повторна дія
    await store.expectError('Замовлення вже повернено');

    // Відмова не змінила замовлення
    expect(await getOrder(request, order.id)).toMatchObject({ status: 'RETURNED', total: order.total });
  });

  // S4: персональне правило СПРАЦЬОВУЄ.
  const fires = [
    { name: 'сума рівно 1000 грн (поріг включно)', unitPrice: 50000, quantity: 2, coupon: false, expected: 90000 },
    { name: 'підтверджений купон при малій сумі', unitPrice: 10000, quantity: 1, coupon: true, expected: 9000 },
    { name: 'знижка округлюється вниз до копійки', unitPrice: 100001, quantity: 1, coupon: false, expected: 90001 },
  ];
  for (const c of fires) {
    test(`S4: правило спрацьовує — ${c.name}`, async ({ request, store }) => {
      const product = await createProduct(request, { unitPrice: c.unitPrice, stock: 20 });
      await store.open();
      await store.placeOrder({ reference: uid('E2E-R'), productId: product.id, quantity: c.quantity, coupon: c.coupon });
      await store.expectOrder({ status: 'CONFIRMED', totalKopecks: c.expected });
    });
  }

  // S5: персональне правило НЕ спрацьовує.
  test('S5: правило не спрацьовує — сума 999,98 грн (нижче порогу), без купона', async ({ request, store }) => {
    const product = await createProduct(request, { unitPrice: 49999, stock: 20 });
    await store.open();
    await store.placeOrder({ reference: uid('E2E-R'), productId: product.id, quantity: 2, coupon: false });
    await store.expectOrder({ status: 'CONFIRMED', totalKopecks: 99998 });
  });
});
