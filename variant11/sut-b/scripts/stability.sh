#!/usr/bin/env bash
# ЛР8: кілька послідовних запусків regression-набору з різним порядком тестів.
# Запуск із папки sut-b:  bash scripts/stability.sh [кількість_запусків]
set -u
RUNS="${1:-5}"
failed=0
for i in $(seq 1 "$RUNS"); do
  seed=$((RANDOM * 32768 + RANDOM))
  if [ $((i % 2)) -eq 0 ]; then reverse=true; else reverse=false; fi
  echo "=== Запуск $i/$RUNS  seed=$seed  reverseFixture=$reverse"
  if ! mvn -B -q -Pregression test \
        -Djunit.jupiter.execution.order.random.seed="$seed" \
        -Dregression.reverseFixture="$reverse"; then
    echo "!!! ПАДІННЯ у запуску $i (seed=$seed, reverseFixture=$reverse)"
    failed=1
  fi
done
if [ "$failed" -eq 0 ]; then echo "OK: усі $RUNS запусків пройшли"; else echo "Є падіння"; fi
exit "$failed"
