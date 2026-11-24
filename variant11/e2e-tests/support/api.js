// Підготовка даних через API (дозволено завданням). Перевірювана дія завжди виконується через UI.
const { expect } = require('@playwright/test');

/** Унікальний код/артикул (до 40 символів): тести не ділять дані між собою. */
function uid(prefix) {
  return `${prefix}-${Date.now().toString(36)}-${Math.random().toString(36).slice(2, 8)}`;
}

async function createProduct(request, { unitPrice = 50000, stock = 20, onSale = false } = {}) {
  const response = await request.post('/products', { data: { sku: uid('E2E-P'), unitPrice, stock, onSale } });
  expect(response.status(), 'POST /products').toBe(201);
  return response.json();
}

async function createOrder(request, { productId, quantity = 1, premium = false, couponValid = false }) {
  const response = await request.post('/orders', {
    data: { reference: uid('E2E-O'), productId, quantity, premium, couponValid },
  });
  expect(response.status(), 'POST /orders').toBe(201);
  return response.json();
}

async function getOrder(request, id) {
  const response = await request.get(`/orders/${id}`);
  expect(response.status(), `GET /orders/${id}`).toBe(200);
  return response.json();
}

module.exports = { uid, createProduct, createOrder, getOrder };
