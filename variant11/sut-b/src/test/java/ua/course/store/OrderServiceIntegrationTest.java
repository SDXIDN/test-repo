package ua.course.store;

import org.junit.jupiter.api.*;
import java.sql.Connection;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/**
 * ЛР4. Межа інтеграції: OrderService -> реальні репозиторії -> локальна тестова PostgreSQL.
 * Зовнішній OrderPolicy замінено mock. Міграції V1, V2 мають бути застосовані.
 * УВАГА: перед кожним тестом таблиці очищаються, тому ім'я БД мусить закінчуватися на _test.
 */
@Tag("integration")
class OrderServiceIntegrationTest {
    private Connection connection;
    private ProductRepository products;
    private OrderRepository orders;
    private OrderPolicy policy;
    private OrderService service;

    @BeforeEach
    void setUp() throws Exception {
        connection = Database.connect();
        assertTrue(connection.getCatalog().endsWith("_test"), "Потрібна окрема тестова БД");
        try (var statement = connection.createStatement()) {
            statement.execute("TRUNCATE order_items, orders, products RESTART IDENTITY CASCADE");
        }
        products = new ProductRepository(connection);
        orders = new OrderRepository(connection);
        policy = mock(OrderPolicy.class);
        when(policy.isAllowed(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.anyInt())).thenReturn(true);
        service = new OrderService(products, orders, policy);
    }

    @AfterEach
    void close() throws Exception { if (connection != null) connection.close(); }

    private Product product(long price, int stock) throws Exception {
        return products.create(new Product(0, "SKU-" + price + "-" + stock, price, stock, false));
    }

    private static OrderRequest request(Product p, int quantity, boolean coupon) {
        return new OrderRequest("ORD-1", p.id(), quantity, false, coupon);
    }

    // ---------- Repository <-> Database ----------
    @Test
    void savedProductIsReadBack_repositoryState() throws Exception {
        var saved = product(5000, 3);
        assertEquals(saved, products.findById(saved.id()));
    }

    @Test
    void savedOrderWithItemIsReadBack_repositoryState() throws Exception {
        var p = product(5000, 3);
        var saved = orders.create(new Order(0, "R-1", true, false, 5000, OrderStatus.CONFIRMED,
                new OrderItem(0, p.id(), 1, 5000, false)));
        assertEquals(saved, orders.findById(saved.id()));
    }

    @Test
    void updateAndDeleteChangeDatabase() throws Exception {
        var p = product(5000, 3);
        products.update(new Product(p.id(), p.sku(), 7000, 1, true));
        assertEquals(7000, products.findById(p.id()).unitPrice());
        products.delete(p.id());
        assertNull(products.findById(p.id()));
    }

    // ---------- Service -> Repository -> Database ----------
    @Test
    void orderAtThresholdIsStoredWithDiscount_serviceState() throws Exception {
        var p = product(50_000, 5);
        var placed = service.placeOrder(request(p, 2, false));
        var stored = orders.findById(placed.id());
        assertEquals(90_000, stored.total());                       // персональне правило
        assertEquals(OrderStatus.CONFIRMED, stored.status());
        verify(policy).isAllowed(p, 2);
    }

    @Test
    void insufficientStockLeavesNoOrder_serviceState() throws Exception {
        var p = product(5000, 1);
        assertThrows(OrderRejectedException.class, () -> service.placeOrder(request(p, 2, false)));
        assertTrue(orders.findAll().isEmpty());
        verifyNoMoreInteractions(policy);
    }

    @Test
    void belowThresholdWithoutCouponHasNoDiscount() throws Exception {
        var placed = service.placeOrder(request(product(49_999, 5), 2, false));
        assertEquals(99_998, orders.findById(placed.id()).total());
    }

    @Test
    void couponGivesDiscountForSmallOrder() throws Exception {
        var placed = service.placeOrder(request(product(10_000, 5), 1, true));
        var stored = orders.findById(placed.id());
        assertEquals(9_000, stored.total());
        assertTrue(stored.couponValid());
    }

    @Test
    void policyDenialLeavesNoOrder() throws Exception {
        var p = product(5000, 5);
        when(policy.isAllowed(p, 1)).thenReturn(false);
        assertThrows(OrderRejectedException.class, () -> service.placeOrder(request(p, 1, false)));
        assertTrue(orders.findAll().isEmpty());
    }

    @Test
    void policyFailureLeavesNoOrder() throws Exception {
        var p = product(5000, 5);
        when(policy.isAllowed(p, 1)).thenThrow(new IllegalStateException("down"));
        assertThrows(IllegalStateException.class, () -> service.placeOrder(request(p, 1, false)));
        assertTrue(orders.findAll().isEmpty());
    }

    @Test
    void returnIsVisibleInDatabase_persistedState() throws Exception {
        var placed = service.placeOrder(request(product(5000, 5), 1, false));
        service.returnOrder(placed.id());
        var stored = orders.findById(placed.id());
        assertEquals(OrderStatus.RETURNED, stored.status());
        assertEquals(5000, stored.total());
        assertThrows(OrderRejectedException.class, () -> service.returnOrder(placed.id()));
        assertEquals(stored, orders.findById(placed.id()));
    }
}
