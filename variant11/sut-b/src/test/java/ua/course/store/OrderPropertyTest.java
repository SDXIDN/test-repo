package ua.course.store;

import net.jqwik.api.*;
import org.junit.jupiter.api.Tag;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.*;

/** ЛР12: property-based тести. Кожен випадок створює власні mock-и (незалежність і при shrinking). */
@Tag("property")
class OrderPropertyTest {
    record Input(long price, int quantity, boolean premium, boolean coupon, boolean onSale) {}

    /** Власний генератор: половина випадків біля порогу 100 000 коп. */
    @Provide
    Arbitrary<Input> inputs() {
        Arbitrary<Integer> quantity = Arbitraries.integers().between(1, 20);
        Arbitrary<Input> any = Combinators.combine(Arbitraries.longs().between(100, 1_000_000), quantity,
                Arbitraries.of(true, false), Arbitraries.of(true, false), Arbitraries.of(true, false)).as(Input::new);
        Arbitrary<Input> nearThreshold = quantity.flatMap(q -> Combinators.combine(
                Arbitraries.longs().between(100_000 / q - 2, 100_000 / q + 2),
                Arbitraries.of(true, false), Arbitraries.of(true, false), Arbitraries.of(true, false))
                .as((price, p, c, s) -> new Input(price, q, p, c, s)));
        return Arbitraries.oneOf(any, nearThreshold);
    }

    private static OrderService service(ProductRepository products, OrderRepository orders) {
        return new OrderService(products, orders, (p, q) -> true);
    }

    private static long total(Input in) {
        return service(mock(ProductRepository.class), mock(OrderRepository.class))
                .calculateTotal(in.price(), in.quantity(), in.premium(), in.coupon(), in.onSale());
    }

    @Property(tries = 1000)
    void personalDiscountRule(@ForAll("inputs") Input in) {
        long subtotal = in.price() * in.quantity();
        long expected = subtotal >= 100_000 || in.coupon() ? subtotal - subtotal / 10 : subtotal;
        assertEquals(expected, total(in));
    }

    @Property(tries = 1000)
    void totalIsNeverNegativeOrAboveSubtotal(@ForAll("inputs") Input in) {
        long result = total(in);
        assertTrue(result >= 0 && result <= in.price() * in.quantity());
    }

    @Property(tries = 500)
    void rejectedOrderNeverChangesState(@ForAll("inputs") Input in) throws Exception {
        var products = mock(ProductRepository.class);
        var orders = mock(OrderRepository.class);
        when(products.findById(1)).thenReturn(new Product(1, "S", in.price(), in.quantity() - 1, in.onSale()));
        assertThrows(OrderRejectedException.class, () -> service(products, orders)
                .placeOrder(new OrderRequest("R", 1, in.quantity(), in.premium(), in.coupon())));
        verify(orders, never()).create(any());
    }

    /** Fuzz на рівні Service: дозволені лише успіх, IllegalArgumentException або бізнес-відмова. */
    @Property(tries = 2000)
    void serviceFuzz(@ForAll String reference, @ForAll long productId, @ForAll int quantity) throws Exception {
        var products = mock(ProductRepository.class);
        var orders = mock(OrderRepository.class);
        when(products.findById(anyLong())).thenReturn(new Product(1, "S", 100, 10, false));
        try {
            service(products, orders).placeOrder(new OrderRequest(reference, productId, quantity, false, false));
        } catch (IllegalArgumentException | OrderRejectedException expected) {
            // бізнес-відмова не є дефектом
        }
    }

}
