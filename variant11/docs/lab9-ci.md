# ЛР9 — CI/CD (GitHub Actions)

Файли: `.github/workflows/ci.yml`, `sut-b/src/test/java/ua/course/store/OrderServiceCalculationTest.java`.

## Що додано і чому

У SUT B немає готових unit-тестів (лише `EnvironmentTest` і regression suite), а pipeline за вимогою має містити
unit та integration/API етапи. Тому додано `OrderServiceCalculationTest` (тег `unit`): 11 параметризованих випадків
персонального правила «10% від 1000 грн або за купоном» (межі 99 999 / 100 000, округлення вниз, купон, максимум)
плюс перевірки невалідних цін і кількості. Тест не потребує БД.

## Структура pipeline

| Job (stage) | Що робить | Падає, якщо |
|---|---|---|
| `build` | `mvn test-compile`, потім `mvn -DskipTests package`, зберігає jar як artifact | помилка компіляції |
| `unit-tests` (needs build) | `mvn test -Dgroups=unit`, зберігає `surefire-reports` | впав будь-який unit-тест |
| `integration-tests` (needs unit-tests) | PostgreSQL service, міграції, `EnvironmentTest`, `mvn -Pregression test` (Testcontainers), зберігає звіти | впав integration-тест |

Trigger: `push` і `pull_request`. Кроки не мають `continue-on-error`, тож невдалий етап не приховується: job і весь pipeline стають червоними.
Звіти (JUnit XML + txt) завантажуються з `if: always()`, тобто і після падіння.

## Як запустити

1. Створіть репозиторій на GitHub і покладіть у корінь папки `sut-b`, `sut-c-ui` (як у варіанті) та `.github/`.
   Якщо `sut-b` лежить глибше, змініть `SUT_DIR` у верхній частині `ci.yml`.
2. `git add . && git commit -m "ci" && git push`: pipeline стартує автоматично (вкладка **Actions**).
3. Результати: на сторінці run → Artifacts (`unit-test-report`, `integration-test-report`, `sut-b-jar`).

> Файли `.env`, `target/` не комітьте (`sut-b/.gitignore` це вже враховує).

## Сценарій 1: успішний pipeline

Просто push без змін. Усі три jobs зелені. Покажіть artifacts.

## Сценарій 2: failed pipeline (навмисна помилка в коді)

```sh
git checkout -b demo/failing-pipeline
```

У `sut-b/src/main/java/ua/course/store/OrderService.java` змініть поріг включно на строго більше:

```java
// було:  int discountPercent = subtotal >= 100000 || couponValid ? 10 : 0;
int discountPercent = subtotal > 100000 || couponValid ? 10 : 0;
```

```sh
git commit -am "demo: break discount threshold" && git push -u origin demo/failing-pipeline
```

Очікування: `build` зелений, `unit-tests` **червоний**. Падають випадки `50000×2` і `100000×1` (очікувалось 90000, фактично 100000), `integration-tests` пропускається (`needs`). Причину видно в логах кроку *Run unit tests* та в artifact `unit-test-report` (`TEST-ua.course.store.OrderServiceCalculationTest.xml`). Після демонстрації поверніть рядок назад і запушіть: pipeline знову зелений.

Альтернатива: відкрийте pull request з цієї гілки в `main`: перевірка так само запуститься (trigger `pull_request`).

## Для захисту: терміни

- **CI**: автоматичне збирання й тестування після кожної зміни в репозиторії.
- **Pipeline**: послідовність етапів build → unit → integration.
- **Stage / Job**: окремий крок pipeline; тут це jobs `build`, `unit-tests`, `integration-tests`.
- **Trigger**: подія запуску (`push`, `pull_request`).
- **Runner**: віртуальна машина `ubuntu-latest`, де виконуються jobs.
- **Artifact / test report**: збережені результати (JUnit XML, jar), доступні після завершення run.
