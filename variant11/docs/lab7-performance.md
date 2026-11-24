# ЛР7 — Performance and Load Testing (k6 + JMeter, SUT B, варіант 11)

Варіант «JMeter + k6» (до 7 балів): однаковий SUT, однаковий сценарій, максимально близький workload profile.
Файли: `perf/k6/store-scenario.js`, `perf/jmeter/store-scenario.jmx`, `perf/tools/analyze.py`, `perf/results/` (сюди потраплять результати).

## Сценарій (3 пов'язані запити, dynamic data)

| № | Запит | Динамічні дані |
|---|---|---|
| 1 | `POST /products` (унікальний `sku`, ціна 100 000 коп. = 1000 грн, залишок 10) | з відповіді береться `id` → `productId` |
| 2 | `POST /orders` (унікальний `reference`, `productId` із кроку 1, кількість 1) | перевіряється `total = 90000` (знижка 10% на порозі 1000 грн), `status = CONFIRMED`; береться `id` → `orderId` |
| 3 | `GET /orders/{orderId}` | `orderId` із кроку 2; перевіряється збережена сума |

Унікальні `sku`/`reference` потрібні, бо в БД на них `UNIQUE`; між запитами «час на роздуми» 1 с (однаковий у k6 і JMeter).
Сума 90 000 береться зі специфікації правила (рівно поріг, включно), тож функціональна коректність перевіряється під навантаженням.

## Підготовка

1. PostgreSQL + міграції, backend: `cd sut-b && mvn spring-boot:run` (адреса `http://127.0.0.1:8080`).
2. Встановіть k6 (≥ 0.49 для вбудованого HTML-дашборду) та Apache JMeter 5.6+ (потрібна Java).
3. Усі команди нижче виконуйте з папки `perf`.

## Workload profiles

| Профіль | k6 (`-e PROFILE=...`) | JMeter (`-J...`) | Мета |
|---|---|---|---|
| **baseline** | 1 VU, 1 хв | `threads=1 ramp=1 duration=60` | базова продуктивність |
| **load** | ramp 0→20 VU за 30 с, 2 хв утримання, спад 15 с | `threads=20 ramp=30 duration=165` | очікуване навантаження |
| **stress** | східці 20 → 50 → 100 → 150 VU по 1 хв, спад 30 с | `threads=150 ramp=240 duration=270` (лінійне зростання) | межа стійкості |
| **spike** | 5 → 150 VU за 10 с, 1 хв утримання, назад до 5 | `threads=150 ramp=10 duration=100` | різкий стрибок |

Для лабораторної достатньо baseline + load + одного з stress/spike (рекомендовано stress); spike можна додати за бажанням.
JMeter без плагінів не вміє східчастий профіль, тому stress там лінійний; це варто згадати в порівнянні інструментів.

## Запуск k6

```sh
# bash
K6_WEB_DASHBOARD=true K6_WEB_DASHBOARD_EXPORT=results/k6-baseline-report.html k6 run -e PROFILE=baseline k6/store-scenario.js
K6_WEB_DASHBOARD=true K6_WEB_DASHBOARD_EXPORT=results/k6-load-report.html     k6 run -e PROFILE=load     k6/store-scenario.js
K6_WEB_DASHBOARD=true K6_WEB_DASHBOARD_EXPORT=results/k6-stress-report.html   k6 run -e PROFILE=stress   k6/store-scenario.js
```

PowerShell:

```powershell
$env:K6_WEB_DASHBOARD="true"; $env:K6_WEB_DASHBOARD_EXPORT="results/k6-load-report.html"
k6 run -e PROFILE=load k6/store-scenario.js
```

Після кожного запуску скрипт друкує підсумок (avg, p95, throughput, error rate, чи пройдено thresholds) і зберігає `results/k6-<profile>-summary.json`. Інші змінні: `BASE_URL`, `THINK` (секунди).
Графічний звіт: `results/k6-<profile>-report.html`.

## Запуск JMeter

Папка `-o` має не існувати (видаліть її перед повторним запуском).

```sh
jmeter -n -t jmeter/store-scenario.jmx -Jthreads=1  -Jramp=1   -Jduration=60  -l results/jmeter-baseline.jtl -e -o results/jmeter-baseline-report
jmeter -n -t jmeter/store-scenario.jmx -Jthreads=20 -Jramp=30  -Jduration=165 -l results/jmeter-load.jtl     -e -o results/jmeter-load-report
jmeter -n -t jmeter/store-scenario.jmx -Jthreads=150 -Jramp=240 -Jduration=270 -l results/jmeter-stress.jtl   -e -o results/jmeter-stress-report
```

Графічний звіт: `results/jmeter-<profile>-report/index.html`. Інші параметри: `-Jhost`, `-Jport`, `-Jthink` (мс, за замовчуванням 1000).
План також відкривається в JMeter GUI (File → Open) для демонстрації структури: Thread Group, HTTP Defaults, JSON Extractor, assertions, Constant Timer. У GUI тестові прогони не виконуйте.

## Thresholds / acceptance criteria

| Профіль | p95 response time | Error rate |
|---|---|---|
| baseline, load | < 500 мс (також avg < 300 мс у k6) | < 1% |
| stress, spike | < 1500 мс | < 5% |

- **k6**: описані в `options.thresholds`, k6 завершується з кодом ≠ 0, якщо їх порушено; додатково є thresholds по кожному запиту (`create_product`, `create_order`, `read_order`) і по `checks`.
- **JMeter**: не має вбудованих thresholds, тому їх перевіряє `perf/tools/analyze.py` за тими ж числами; assertions у плані (код відповіді, `total`, `status`) рахуються помилками в error rate.

## Зведення і порівняння

```sh
python tools/analyze.py                      # results/comparison.md (+ comparison.png, якщо є matplotlib)
python tools/analyze.py --fail-on-threshold  # код виходу 1 при порушенні threshold
```

## Звіт: результати (заповнити після запусків)

| Профіль | Інструмент | avg, мс | p95, мс | Throughput, req/s | Error rate | Thresholds |
|---|---|---|---|---|---|---|
| baseline | k6 |  |  |  |  |  |
| baseline | JMeter |  |  |  |  |  |
| load | k6 |  |  |  |  |  |
| load | JMeter |  |  |  |  |  |
| stress | k6 |  |  |  |  |  |
| stress | JMeter |  |  |  |  |  |

## Підказки для інтерпретації (перевірте на своїх даних)

- baseline → load: throughput зростає приблизно пропорційно кількості VU (кожен VU робить ≈ 1 запит за секунду через think time 1 с, тож 20 VU ≈ 20 req/s), а avg і p95 мають зрости помірно. Різке зростання p95 уже на load означає, що очікуване навантаження вище за пропускну здатність.
- stress: throughput перестає рости, а час відповіді й error rate зростають: це і є межа стійкості. Спільні ресурси, які можуть її задавати: пул з'єднань HikariCP (за замовчуванням 10), потоки Tomcat, PostgreSQL. Вказуйте причину як гіпотезу, якщо не перевіряли її метриками.
- **Average vs p95**: avg ховає «хвіст»; p95 показує час, у який вкладаються 95% запитів, тому чутливіший до деградації.
- **Throughput** вимірюється лише для успішно оброблених запитів у ідеалі; тут це загальна кількість запитів за секунду, тож при зростанні помилок порівнюйте її з error rate.
- **Error rate у k6** (`http_req_failed`) враховує лише HTTP-помилки; невдалі `checks` (наприклад, неправильна сума) видно окремо у `checks`. У JMeter assertions входять в error rate.

## Порівняння інструментів (для захисту)

| Аспект | k6 | JMeter |
|---|---|---|
| Опис сценарію | код JavaScript | XML-план (GUI) |
| Ресурси | легкий, одна модель VU у Go | потоки Java, важчий |
| Профілі навантаження | `ramping-vus`, `constant-arrival-rate`, східці з коробки | Thread Group; східці й складні форми потребують плагінів |
| Thresholds | вбудовані, дають код виходу ≠ 0 | немає, потрібні скрипти / CI-аналіз |
| Звіти | вбудований web-дашборд (HTML) | HTML-дашборд із `-e -o` |
| Кореляція даних | змінні JS | JSON Extractor / `${var}` |
| Перцентилі | лінійна інтерполяція | власний розрахунок; можуть трохи відрізнятися |

Невеликі відмінності в цифрах між інструментами нормальні: різні моделі користувачів, розрахунок перцентилів і накладні витрати самого інструмента.
