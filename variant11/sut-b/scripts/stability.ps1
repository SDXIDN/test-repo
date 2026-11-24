# ЛР8: кілька послідовних запусків regression-набору з різним порядком тестів.
# Запуск із папки sut-b:  powershell -File scripts\stability.ps1 -Runs 5
param([int]$Runs = 5)
$failed = 0
for ($i = 1; $i -le $Runs; $i++) {
    $seed = Get-Random -Minimum 1 -Maximum 2000000000
    $reverse = if ($i % 2 -eq 0) { "true" } else { "false" }
    Write-Host "=== Запуск $i/$Runs  seed=$seed  reverseFixture=$reverse"
    mvn -B -q -Pregression test "-Djunit.jupiter.execution.order.random.seed=$seed" "-Dregression.reverseFixture=$reverse"
    if ($LASTEXITCODE -ne 0) {
        Write-Host "!!! ПАДІННЯ у запуску $i (seed=$seed, reverseFixture=$reverse)"
        $failed = 1
    }
}
if ($failed -eq 0) { Write-Host "OK: усі $Runs запусків пройшли" } else { Write-Host "Є падіння" }
exit $failed
