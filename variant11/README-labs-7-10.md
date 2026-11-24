# Лабораторні 7–10 (варіант 11): що куди копіювати

Усі шляхи вказано відносно папки `variant11` (там, де лежать `sut-a`, `sut-b`, `sut-c-ui`).
Скопіюйте вміст цього архіву поверх неї із заміною файлів.

| ЛР | Файли | Опис |
|---|---|---|
| 7 | `perf/` | k6- і JMeter-сценарії, скрипт зведення; інструкція `docs/lab7-performance.md` |
| 8 | `sut-b/src/test/java/ua/course/store/OrderRegressionIT.java` (замінює), `sut-b/pom.xml` (замінює), `sut-b/scripts/stability.*`; звіт `docs/lab8-report.md` | smoke/regression, виправлено 4 проблеми |
| 9 | `.github/workflows/ci.yml` (у корінь git-репозиторію), `sut-b/src/test/java/ua/course/store/OrderServiceCalculationTest.java`; інструкція `docs/lab9-ci.md` | CI: build → unit → integration |
| 10 | `e2e-tests/`; інструкція `docs/lab10-e2e.md` | Playwright, 5 сценаріїв, Chromium + Firefox |

Увага: код не запускався (у середовищі, де його створено, немає Maven, Docker, PostgreSQL, браузерів і мережі).
Перевірено лише синтаксис JS/XML/YAML, логіку підсумків k6 та скрипт `analyze.py` на синтетичних даних.
