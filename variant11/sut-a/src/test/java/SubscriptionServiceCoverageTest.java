import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/** ЛР3: тести, додані після аналізу покриття та мутацій. */
class SubscriptionServiceCoverageTest {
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

    private static SubscriptionService.Request request(int users, int months) {
        return new SubscriptionService.Request(users, months, false, false);
    }

    @Test
    void nullRequestIsRejected() {
        assertThrows(IllegalArgumentException.class, () -> service.process(null));
        verify(subscriptions, never()).currentStatus();
    }

    @Test
    void nullDependenciesAreRejected() {
        assertThrows(NullPointerException.class, () -> new SubscriptionService(null, nonprofits, billing));
        assertThrows(NullPointerException.class, () -> new SubscriptionService(subscriptions, null, billing));
        assertThrows(NullPointerException.class, () -> new SubscriptionService(subscriptions, nonprofits, null));
    }

    @Test
    void unknownStateIsServiceError() {
        when(subscriptions.currentStatus()).thenReturn("Інша");
        assertThrows(IllegalStateException.class, () -> service.process(request(1, 1)));
        verify(billing, never()).save(any(), any());
    }

    @ParameterizedTest
    @CsvSource({"0, 1", "-1, 1", "51, 1", "1, 0", "1, 13"})
    void valuesOutsideRangesAreRejected(int users, int months) {
        assertThrows(IllegalArgumentException.class, () -> service.process(request(users, months)));
    }

    @ParameterizedTest
    @CsvSource({"1, 1, 20000", "49, 1, 980000", "1, 12, 230000"})
    void boundaryValuesAreAccepted(int users, int months, long expected) {
        assertEquals(expected, service.process(request(users, months)).total());
    }

    /** Гілка nonprofit && autoRenew; суму перевіряє тест дефекту в SubscriptionServiceTest. */
    @Test
    void nonprofitWithAutoRenewIsRenewedAndSaved() {
        when(nonprofits.isEligible()).thenReturn(true);
        var result = service.process(new SubscriptionService.Request(1, 1, true, true));
        assertEquals("Продовжено", result.status());
        assertEquals(0, result.restorationFee());
        assertTrue(result.total() < 20_000);
        verify(billing).save(any(), any());
    }

    /** Мутант (рядок 39): для заблокованої підписки сума й внесок мають бути 0. */
    @Test
    void blockedResultHasZeroAmounts() {
        when(subscriptions.currentStatus()).thenReturn("Заблокована");
        var result = service.process(request(1, 1));
        assertEquals(0, result.total());
        assertEquals(0, result.restorationFee());
    }

    /** Мутант (рядок 41): без заявленої пільги реєстр не питають і знижки немає. */
    @Test
    void unclaimedBenefitIsNotAppliedEvenIfRegistryConfirms() {
        when(nonprofits.isEligible()).thenReturn(true);
        assertEquals(200_000, service.process(request(10, 1)).total());
        verify(nonprofits, never()).isEligible();
    }
}
