package ua.course.store;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;

/**
 * Unit-тести персонального правила варіанта 11: «10% від 1000 грн або за підтвердженим купоном».
 * Без БД і без мережі: репозиторії підмінені mock-ами, calculateTotal їх не використовує.
 * Очікування виведені зі специфікації (README SUT B), а не з коду.
 */
@Tag("unit")
class OrderServiceCalculationTest {
    private final OrderService service =
            new OrderService(mock(ProductRepository.class), mock(OrderRepository.class), (product, quantity) -> true);

    @ParameterizedTest(name = "ціна {0} × {1}, купон={2} → {3}")
    @DisplayName("Знижка 10% від 1000 грн (100 000 коп.) включно або за купоном")
    @CsvSource({
            // unitPrice, quantity, coupon, expectedTotal
            "49999,  2, false, 99998",    // 99 998 < порогу: без знижки
            "50000,  2, false, 90000",    // рівно 100 000: поріг включний
            "99999,  1, false, 99999",    // на копійку нижче порогу
            "100000, 1, false, 90000",    // рівно поріг, одна одиниця
            "100001, 1, false, 90001",    // знижка 10000,1 → округлення вниз до 10000
            "10000,  1, true,  9000",     // купон при малій сумі
            "99999,  1, true,  90000",    // купон + нижче порогу: 9999,9 → 9999
            "100000, 1, true,  90000",    // і поріг, і купон: знижка одна, не подвійна
            "100,    1, false, 100",      // мінімальна ціна, без знижки
            "100,    1, true,  90",       // мінімальна ціна з купоном
            "1000000,20, false, 18000000" // максимум: 20 000 000 − 2 000 000
    })
    void discountRule(long unitPrice, int quantity, boolean coupon, long expected) {
        assertEquals(expected, service.calculateTotal(unitPrice, quantity, false, coupon, false));
    }

    @Test
    @DisplayName("Преміальність і акційність не впливають на суму")
    void otherFlagsDoNotAffectTotal() {
        long plain = service.calculateTotal(50000, 2, false, false, false);
        assertEquals(plain, service.calculateTotal(50000, 2, true, false, true));
        assertEquals(plain, service.calculateTotal(50000, 2, true, false, false));
        assertEquals(plain, service.calculateTotal(50000, 2, false, false, true));
    }

    @Test
    @DisplayName("Коротка форма calculateTotal не застосовує купон")
    void shortFormUsesFalseFlags() {
        assertEquals(10000, service.calculateTotal(10000, 1));
        assertEquals(90000, service.calculateTotal(50000, 2));
    }

    @ParameterizedTest(name = "кількість {0} відхиляється")
    @ValueSource(ints = {0, -1, 21, 100})
    @DisplayName("Кількість поза 1–20 — IllegalArgumentException")
    void invalidQuantity(int quantity) {
        assertThrows(IllegalArgumentException.class, () -> service.calculateTotal(10000, quantity));
    }

    @ParameterizedTest(name = "ціна {0} відхиляється")
    @ValueSource(longs = {0, 99, 1_000_001})
    @DisplayName("Ціна поза 100–1 000 000 — IllegalArgumentException")
    void invalidPrice(long unitPrice) {
        assertThrows(IllegalArgumentException.class, () -> service.calculateTotal(unitPrice, 1));
    }
}
