import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/** ЛР2. Очікування виведені зі специфікації SUT A. Тести з тегом "defect" падають: це дефекти коду. */
class SubscriptionServiceTest {
    private SubscriptionService.SubscriptionState subscriptions;
    private SubscriptionService.NonprofitRegistry nonprofits;
    private SubscriptionService.BillingRepository billing;
    private SubscriptionService service;

    @BeforeEach
    void setUp() {
        subscriptions = mock(SubscriptionService.SubscriptionState.class);
        nonprofits = mock(SubscriptionService.NonprofitRegistry.class);
        billing = mock(SubscriptionService.BillingRepository.class);
        service = new SubscriptionService(subscriptions, nonprofits, billing);
        when(subscriptions.currentStatus()).thenReturn("Активна");
    }

    private static SubscriptionService.Request request(int users, int months, boolean claimed, boolean autoRenew) {
        return new SubscriptionService.Request(users, months, claimed, autoRenew);
    }

    @Test
    void activeSubscriptionIsRenewedAtBasePrice() {
        var result = service.process(request(2, 3, false, false));                 // Act
        assertEquals(new SubscriptionService.Result("Продовжено", 120_000, 0, "Активна"), result);
    }

    @Test
    void overdueSubscriptionPaysRestorationFeeWithoutDiscount() {
        when(subscriptions.currentStatus()).thenReturn("Прострочена");
        var result = service.process(request(1, 1, false, true));
        assertEquals(24_000, result.total());          // 20 000 - 5% + 5 000
        assertEquals(5_000, result.restorationFee());
        assertEquals("Активна", result.subscriptionState());
    }

    @Test
    void blockedSubscriptionIsRejectedAndNothingElseHappens() {
        when(subscriptions.currentStatus()).thenReturn("Заблокована");
        var result = service.process(request(1, 1, true, true));
        assertEquals("Підписку заблоковано", result.status());
        assertEquals("Заблокована", result.subscriptionState());
        verify(billing, never()).save(any(), any());
        verify(nonprofits, never()).isEligible();
    }

    @ParameterizedTest(name = "users={0}, months={1}, claimed={2}, eligible={3}, auto={4} -> {5}")
    @CsvSource({
            "1,  1,  false, false, false, 20000",
            "10, 1,  false, false, true,  190000",
            "10, 1,  true,  true,  false, 160000",
            "10, 1,  true,  false, false, 200000",
            "1,  12, false, false, false, 230000",
            "1,  10, false, false, false, 200000"
    })
    void totalFollowsSpecification(int users, int months, boolean claimed, boolean eligible, boolean auto, long expected) {
        when(nonprofits.isEligible()).thenReturn(eligible);
        assertEquals(expected, service.process(request(users, months, claimed, auto)).total());
    }

    @Test
    void savedArgumentsMatchRequestAndResult() {
        var request = request(3, 2, false, false);
        var result = service.process(request);
        var saved = ArgumentCaptor.forClass(SubscriptionService.Result.class);
        verify(billing, times(1)).save(org.mockito.ArgumentMatchers.eq(request), saved.capture());
        assertEquals(result, saved.getValue());
    }

    @Test
    void stateIsReadBeforeEligibilityAndSave() {
        when(nonprofits.isEligible()).thenReturn(true);
        service.process(request(1, 1, true, false));
        InOrder order = inOrder(subscriptions, nonprofits, billing);
        order.verify(subscriptions).currentStatus();
        order.verify(nonprofits).isEligible();
        order.verify(billing).save(any(), any());
    }

    @Test
    void invalidUsersAreRejectedBeforeDependencies() {
        assertThrows(IllegalArgumentException.class, () -> service.process(request(0, 1, false, false)));
        verify(subscriptions, never()).currentStatus();
        verify(billing, never()).save(any(), any());
    }

    @Test
    void eligibilityFailureStopsProcessing() {
        when(nonprofits.isEligible()).thenThrow(new IllegalStateException("реєстр недоступний"));
        assertThrows(IllegalStateException.class, () -> service.process(request(1, 1, true, false)));
        verify(billing, never()).save(any(), any());
    }

    @Test
    void saveFailureIsPropagated() {
        doThrow(new IllegalStateException("БД недоступна")).when(billing).save(any(), any());
        assertThrows(IllegalStateException.class, () -> service.process(request(1, 1, false, false)));
    }

    // ---------- Тести, що виявляють дефекти (очікування за специфікацією) ----------
    @Test @Tag("defect")
    void fiftyUsersAreAllowed() {                       // код: рядок 32, межа 49
        assertEquals(1_000_000, service.process(request(50, 1, false, false)).total());
    }

    @Test @Tag("defect")
    void nonprofitWithAutoRenewGets25Percent() {        // код: рядок 44, знижка 20
        when(nonprofits.isEligible()).thenReturn(true);
        assertEquals(150_000, service.process(request(10, 1, true, true)).total());
    }

    @Test @Tag("defect")
    void elevenMonthsHaveNoFixedDiscount() {            // код: рядок 54, >= 11
        assertEquals(220_000, service.process(request(1, 11, false, false)).total());
    }
}
