# ЛР10 — UI/E2E (Playwright, SUT B + SUT C, варіант 11)

Проєкт: `e2e-tests/` (поряд із `sut-b` і `sut-c-ui`).

## Запуск

1. Підніміть PostgreSQL, застосуйте міграції й запустіть backend із UI (папка `sut-b`):
   ```sh
   mvn spring-boot:run
   ```
   UI: http://127.0.0.1:8080/index.html. Інший порт: змінна `BASE_URL` для тестів.
2. У папці `e2e-tests`:
   ```sh
   npm install
   npx playwright install chromium firefox
   npx playwright test                       # обидва браузери
   npx playwright test --project=firefox     # один браузер
   npx playwright test -g "S3"               # один сценарій
   npx playwright show-report                # HTML-звіт
   ```
   Потрібен Node.js 18+.

## Сценарії

| № | Сценарій | Вимога завдання |
|---|---|---|
| S1 | Створення замовлення через форму, перевірка статусу, суми й коду; звірка з `GET /orders/{id}`; `reload` і повторна перевірка | позитивний сценарій + reload |
| S2 | Повернення замовлення кнопкою; статус `RETURNED`, сума збережена; `reload` | бізнес-дія + reload |
| S3 | Повторне повернення: UI показує `Замовлення вже повернено` (409 від backend), замовлення не змінилось | бізнес-відмова backend |
| S4 | Правило спрацьовує: рівно 1000 грн (поріг включно) → 90 000 коп.; купон при малій сумі → 9 000; округлення вниз: 100 001 → 90 001 | персональне правило: умова спрацьовує |
| S5 | Правило не спрацьовує: 2 × 499,99 грн = 999,98 грн без купона → 99 998 (без знижки) | персональне правило: умова не спрацьовує |

Усі сценарії виконуються в Chromium і Firefox (`projects` у `playwright.config.js`), тож вимога про два браузери закрита для всіх.
Очікування взято зі специфікації правила («10% від 1000 грн або за підтвердженим купоном», пороги включні, знижка округлюється вниз), а не з коду.

## Як виконано вимоги

- **Реальні backend і БД**: жодних `route()`/mock; дані готуються через `POST /products`, `POST /orders`, а перевірювана дія робиться через UI.
- **Незалежність**: кожен тест створює свій товар і унікальні коди (`uid()`); `fullyParallel: true`, порядок не важливий.
- **Локатори**: `getByLabel` (підписи полів), `getByRole` (кнопки, `status`, `alert`), `getByTestId` (`order-status`, `order-total`, `order-id`). Сума читається з `data-kopecks`, статус із `data-status`, тож немає залежності від формату грошей.
- **Waits**: лише auto-retry assertions (`expect(...).toHaveText/toHaveAttribute`); `sleep`/`waitForTimeout` не використовуються.
- **Page Object**: `pages/StorePage.js` (локатори й дії); фікстура `store` у `support/fixtures.js`.
- **Діагностика при падінні**: `screenshot: only-on-failure`, `trace: retain-on-failure`, `video: retain-on-failure` → папка `test-results/`; HTML-звіт `playwright-report/`; JUnit XML `test-results/junit.xml`. Для демонстрації тимчасово змініть очікувану суму в S4 → тест впаде → `npx playwright show-report` або `npx playwright show-trace test-results/<папка>/trace.zip`.
- **Негативний сценарій**: відмова повертає backend (409), а не клієнтська валідація форми.

## Для захисту: API test vs UI/E2E

API-тест звертається до HTTP-інтерфейсу напряму: швидкий, стабільний, перевіряє контракт і бізнес-логіку. UI/E2E проходить шлях користувача через браузер: перевіряє, що UI правильно викликає backend і показує результат, але повільніший і більш чутливий до змін інтерфейсу, тому покриває лише ключові сценарії.
