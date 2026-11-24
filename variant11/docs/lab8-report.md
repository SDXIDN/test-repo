# ЛР8 — Regression та flaky tests (SUT B, варіант 11)

Файли: `sut-b/src/test/java/ua/course/store/OrderRegressionIT.java`, `sut-b/pom.xml`, `sut-b/scripts/stability.*`.

## 1. Smoke та regression

| Набір | Як виділено | Команда (з папки `sut-b`) |
|---|---|---|
| **smoke** | тег `@Tag("smoke")` на 4 критичних тестах: `createOrder`, `returnOrder`, `orderAmount`, `stockRejection` | `mvn -Psmoke test` |
| **regression** (включає smoke) | тег `@Tag("regression")` на рівні класу, тож охоплює всі 9 тестів, і smoke теж | `mvn -Pregression test` |

Smoke — підмножина regression: кожен smoke-тест має обидва теги. Профілі `smoke` і `regression` у `pom.xml` відрізняються лише значенням `<groups>`.
Потрібен Docker (PostgreSQL піднімає Testcontainers).

Окремий тест: `mvn -Pregression test -Dtest='OrderRegressionIT#returnOrder'`.

## 2. Як виявлено нестабільність

1. Набір має `@TestMethodOrder(MethodOrderer.Random.class)`, тому кожен запуск іде в іншому порядку. Кілька запусків поспіль (`scripts/stability.sh 5`) дали різні результати без змін у коді.
2. Ізольований запуск `-Dtest='OrderRegressionIT#returnOrder'` падає, хоча в повному наборі іноді проходить: ознака залежності від іншого тесту.
3. Фіксація seed (`-Djunit.jupiter.execution.order.random.seed=N`) відтворює падіння.
4. Прапорці `-Dregression.reverseFixture=true` і `-Dregression.policyDelayMs=...` у вихідному наборі змінюють поведінку без зміни коду: це видно в коді тестів.

## 3. Симптом → причина → виправлення

| # | Тест | Симптом | Причина | Виправлення |
|---|---|---|---|---|
| 1 | `returnOrder` | Падає, якщо виконується окремо або раніше за `createOrder` (`IllegalArgumentException: Некоректний ідентифікатор`, бо `orderId == 0`) | **Order dependency**: статичне поле `orderId` заповнює інший тест `createOrder` | Тест створює власне замовлення і повертає його; статичне поле видалено |
| 2 | `productStock`, `productRate` | Той із двох, що виконується другим, падає з `DuplicateKeyException` (порушення унікальності `sku`) | **Shared state / dirty data**: обидва створюють товар із одним і тим самим артикулом `REGRESSION-EQUIPMENT` в одній БД | Унікальний артикул у кожному тесті (`STOCK-xxxxxxxx`, `RATE-xxxxxxxx`) |
| 3 | `orderAfterPolicyCheck` | Падає (замовлень 0 замість 1) при затримці політики 200 мс, коли тест перевіряє через 50 мс; результат залежить від `regression.policyDelayMs` і навантаження машини | **Fixed wait**: `Thread.sleep(50)` припускає, що замовлення вже збережене, хоча воно з'являється лише після завершення політики | Детермінована синхронізація: `CountDownLatch` `policyEntered` (політику викликано) та `policyRelease` (дозвіл), `Future.get(10s)` для завершення. Перед дозволом перевіряємо, що замовлення ще немає; після нього — що воно рівно одне. `sleep` не використовується |
| 4 | `orderSelection` | Падає при `-Dregression.reverseFixture=true` (список `[B, A]` замість `[A, B]`); у звичайному запуску проходить «випадково» | **Непередбачуваний порядок результату**: SQL без `ORDER BY` не гарантує порядок рядків, тест покладався на порядок вставки | Явне `ORDER BY r.reference` |

Ніяких retry не додано: за вимогою роботи retry без усунення причини не є виправленням.

## 4. Незалежність тестів

- Усі тести створюють власні дані (унікальні `sku` і `reference` через UUID).
- Жоден тест не читає стан, залишений іншим (статичні змінні лише для репозиторіїв/сервісу, без бізнес-стану).
- Порядок виконання випадковий за замовчуванням, тому незалежність перевіряється кожним запуском.

## 5. Підтвердження стабільності

`bash scripts/stability.sh 5` (або `powershell -File scripts\stability.ps1 -Runs 5`): 5 запусків із різними seed, кожен другий із `reverseFixture=true`.

Результат (заповнити після запуску):

| Запуск | seed | reverseFixture | Результат |
|---|---|---|---|
| 1 |  | false |  |
| 2 |  | true |  |
| 3 |  | false |  |
| 4 |  | true |  |
| 5 |  | false |  |

## 6. Відповіді на теоретичні питання

- **Smoke vs regression.** Smoke — швидка перевірка критичних сценаріїв (мінута), regression — повна перевірка, що зміни не зламали наявне; smoke є підмножиною regression.
- **Failing vs flaky.** Failing стабільно падає на однакових даних. Flaky то проходить, то падає без змін у коді.
- **Fixed wait vs condition-based wait.** Фіксована пауза або занадто довга, або занадто коротка. Очікування умови (latch, `Future.get`, опитування стану) триває рівно стільки, скільки треба, і має таймаут як запобіжник.
- **Retry vs усунення причини.** Retry лише ховає симптом: тест далі залежить від порядку, спільних даних чи часу. Усунення причини робить результат повторюваним.
