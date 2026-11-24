// ЛР7 — k6: сценарій SUT B (варіант 11), 3 пов'язані HTTP-запити:
//   1) POST /products           → з відповіді береться id товару (dynamic data)
//   2) POST /orders             → використовує productId з кроку 1, з відповіді береться id замовлення
//   3) GET  /orders/{id}        → використовує id замовлення з кроку 2
// Профіль навантаження вибирається змінною PROFILE: baseline | load | stress | spike.
//
// Запуск (з папки perf):
//   k6 run -e PROFILE=baseline k6/store-scenario.js
//   K6_WEB_DASHBOARD=true K6_WEB_DASHBOARD_EXPORT=results/k6-load-report.html k6 run -e PROFILE=load k6/store-scenario.js
import http from 'k6/http';
import { check, sleep } from 'k6';

const BASE_URL = __ENV.BASE_URL || 'http://127.0.0.1:8080';
const PROFILE = __ENV.PROFILE || 'baseline';
const THINK = Number(__ENV.THINK || 1); // «час на роздуми» між запитами, секунди

const UNIT_PRICE = 100000;                      // 1000 грн = поріг знижки (включно)
const EXPECTED_TOTAL = UNIT_PRICE - UNIT_PRICE * 10 / 100; // 90000: знижка 10% за специфікацією

// ---------- Workload profiles ----------
const profiles = {
  // Мінімальне навантаження: 1 віртуальний користувач.
  baseline: {
    executor: 'constant-vus', vus: 1, duration: '1m',
  },
  // Очікуване робоче навантаження: 20 користувачів.
  load: {
    executor: 'ramping-vus', startVUs: 0, gracefulRampDown: '10s',
    stages: [
      { duration: '30s', target: 20 },
      { duration: '2m', target: 20 },
      { duration: '15s', target: 0 },
    ],
  },
  // Stress: східці вище норми, щоб знайти межу стійкості.
  stress: {
    executor: 'ramping-vus', startVUs: 0, gracefulRampDown: '10s',
    stages: [
      { duration: '1m', target: 20 },
      { duration: '1m', target: 50 },
      { duration: '1m', target: 100 },
      { duration: '1m', target: 150 },
      { duration: '30s', target: 0 },
    ],
  },
  // Spike: різкий короткочасний стрибок.
  spike: {
    executor: 'ramping-vus', startVUs: 0, gracefulRampDown: '10s',
    stages: [
      { duration: '30s', target: 5 },
      { duration: '10s', target: 150 },
      { duration: '1m', target: 150 },
      { duration: '10s', target: 5 },
      { duration: '30s', target: 5 },
      { duration: '10s', target: 0 },
    ],
  },
};

if (!profiles[PROFILE]) {
  throw new Error(`Невідомий PROFILE=${PROFILE}. Доступні: ${Object.keys(profiles).join(', ')}`);
}

// ---------- Thresholds (критерії прийнятності) ----------
// baseline/load — суворі (SLA); stress/spike — м'якші: мета знайти межу, а не втриматися в SLA.
const strict = PROFILE === 'baseline' || PROFILE === 'load';
export const options = {
  scenarios: { [PROFILE]: profiles[PROFILE] },
  thresholds: strict ? {
    http_req_duration: ['p(95)<500', 'avg<300'],
    http_req_failed: ['rate<0.01'],
    checks: ['rate>0.99'],
    'http_req_duration{name:create_product}': ['p(95)<500'],
    'http_req_duration{name:create_order}': ['p(95)<500'],
    'http_req_duration{name:read_order}': ['p(95)<500'],
  } : {
    http_req_duration: ['p(95)<1500'],
    http_req_failed: ['rate<0.05'],
    checks: ['rate>0.95'],
  },
  summaryTrendStats: ['avg', 'min', 'med', 'p(90)', 'p(95)', 'p(99)', 'max'],
};

const params = name => ({ headers: { 'Content-Type': 'application/json' }, tags: { name } });

function field(response, selector) {
  try { return response.json(selector); } catch (e) { return undefined; }
}

// ---------- Scenario ----------
export default function () {
  // Унікальні коди: таблиці мають UNIQUE(sku) і UNIQUE(reference); Date.now гарантує унікальність між запусками.
  const stamp = `${Date.now().toString(36)}-${__VU}-${__ITER}`;

  // 1. Створення товару
  const product = http.post(`${BASE_URL}/products`,
    JSON.stringify({ sku: `PF-${stamp}`, unitPrice: UNIT_PRICE, stock: 10, onSale: false }),
    params('create_product'));
  const productId = field(product, 'id');
  const productOk = check(product, {
    'POST /products → 201': r => r.status === 201,
    'POST /products повертає id': () => productId > 0,
  });
  sleep(THINK);
  if (!productOk) return; // наступні запити залежать від productId

  // 2. Оформлення замовлення із productId з попередньої відповіді
  const order = http.post(`${BASE_URL}/orders`,
    JSON.stringify({ reference: `PO-${stamp}`, productId, quantity: 1, premium: false, couponValid: false }),
    params('create_order'));
  const orderId = field(order, 'id');
  const orderOk = check(order, {
    'POST /orders → 201': r => r.status === 201,
    'POST /orders: сума з урахуванням знижки 10%': () => field(order, 'total') === EXPECTED_TOTAL,
    'POST /orders: статус CONFIRMED': () => field(order, 'status') === 'CONFIRMED',
  });
  sleep(THINK);
  if (!orderOk || !(orderId > 0)) return;

  // 3. Читання замовлення за id з попередньої відповіді
  const read = http.get(`${BASE_URL}/orders/${orderId}`, params('read_order'));
  check(read, {
    'GET /orders/{id} → 200': r => r.status === 200,
    'GET /orders/{id}: збережена сума': () => field(read, 'total') === EXPECTED_TOTAL,
  });
  sleep(THINK);
}

// ---------- Summary → results/k6-<profile>-summary.json ----------
const val = (metric, key) => {
  if (!metric) return null;
  const values = metric.values || metric; // сумісність зі старим і новим форматом summary
  return values[key] === undefined ? null : values[key];
};

export function handleSummary(data) {
  const m = data.metrics;
  const duration = m.http_req_duration, reqs = m.http_reqs, failed = m.http_req_failed;
  const failedThresholds = [];
  for (const [name, metric] of Object.entries(m)) {
    for (const [expression, t] of Object.entries(metric.thresholds || {})) {
      if (typeof t === 'object' ? t.ok === false : t === false) failedThresholds.push(`${name}: ${expression}`);
    }
  }
  const thresholdsFailed = failedThresholds.length > 0;
  const summary = {
    tool: 'k6',
    profile: PROFILE,
    avg_ms: val(duration, 'avg'),
    p95_ms: val(duration, 'p(95)'),
    max_ms: val(duration, 'max'),
    requests: val(reqs, 'count'),
    throughput_rps: val(reqs, 'rate'),
    error_rate: val(failed, 'rate'),
    checks_rate: val(m.checks, 'rate'),
    iterations: val(m.iterations, 'count'),
    thresholds_failed: thresholdsFailed,
    failed_thresholds: failedThresholds,
  };
  const fmt = (x, d = 2) => (x === null ? 'n/a' : Number(x).toFixed(d));
  const text = `\n[k6 ${PROFILE}] avg=${fmt(summary.avg_ms)}ms p95=${fmt(summary.p95_ms)}ms ` +
    `throughput=${fmt(summary.throughput_rps)} req/s error_rate=${fmt(summary.error_rate * 100)}% ` +
    `thresholds=${thresholdsFailed ? 'FAILED' : 'passed'}\n` +
    failedThresholds.map(t => `  ✗ ${t}\n`).join('');
  return {
    stdout: text,
    [`results/k6-${PROFILE}-summary.json`]: JSON.stringify(summary, null, 2),
  };
}
