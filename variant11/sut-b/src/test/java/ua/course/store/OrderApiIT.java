package ua.course.store;

import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;

/** ЛР6. Автоматизовані REST API тести. */
class OrderApiIT {
    private static ApiHarness api;

    @BeforeAll static void start() { api = new ApiHarness(); }
    @AfterAll static void stop() { if (api != null) api.close(); }

    private static long createProduct(long price, int stock) throws Exception {
        var reply = api.send("POST", "/products", "{\"sku\":\"" + UUID.randomUUID().toString().substring(0, 20)
                + "\",\"unitPrice\":" + price + ",\"stock\":" + stock + ",\"onSale\":false}");
        assertEquals(201, reply.status(), reply.text());
        return reply.json().path("id").asLong();
    }

    private static ApiHarness.Reply postOrder(long productId, int quantity, boolean coupon) throws Exception {
        return api.send("POST", "/orders", "{\"reference\":\"" + UUID.randomUUID().toString().substring(0, 20)
                + "\",\"productId\":" + productId + ",\"quantity\":" + quantity
                + ",\"premium\":false,\"couponValid\":" + coupon + "}");
    }

    private static long createOrder() throws Exception {
        var reply = postOrder(createProduct(5000, 5), 1, false);
        assertEquals(201, reply.status(), reply.text());
        return reply.json().path("id").asLong();
    }

    @Test
    void postCreatesOrderWith201() throws Exception {
        var productId = createProduct(50_000, 5);
        var reply = postOrder(productId, 2, false);
        assertEquals(201, reply.status());
        assertTrue(reply.json().path("id").asLong() > 0);
        assertEquals("CONFIRMED", reply.json().path("status").asText());
        assertEquals(90_000, reply.json().path("total").asLong());
        assertEquals(productId, reply.json().path("item").path("productId").asLong());
    }

    @Test
    void getReturnsCreatedOrder() throws Exception {
        var id = createOrder();
        var reply = api.send("GET", "/orders/" + id, null);
        assertEquals(200, reply.status());
        assertEquals(id, reply.json().path("id").asLong());
        assertEquals(5000, reply.json().path("total").asLong());
    }

    @Test
    void getMissingOrderReturns404() throws Exception {
        var reply = api.send("GET", "/orders/999999", null);
        assertEquals(404, reply.status());
        assertEquals("NOT_FOUND", reply.json().path("code").asText());
        assertFalse(reply.json().path("message").asText().isBlank());
    }

    @Test
    void returnChangesState() throws Exception {
        var reply = api.send("POST", "/orders/" + createOrder() + "/return", null);
        assertEquals(200, reply.status());
        assertEquals("RETURNED", reply.json().path("status").asText());
    }

    @Test
    void repeatedReturnIs409AndOrderIsUnchanged() throws Exception {
        var id = createOrder();
        api.send("POST", "/orders/" + id + "/return", null);
        var before = api.send("GET", "/orders/" + id, null).json();
        var reply = api.send("POST", "/orders/" + id + "/return", null);
        assertEquals(409, reply.status());
        assertEquals("ORDER_CONFLICT", reply.json().path("code").asText());
        assertEquals(before, api.send("GET", "/orders/" + id, null).json());
    }

    @Test
    void insufficientStockReturns409() throws Exception {
        var reply = postOrder(createProduct(5000, 1), 2, false);
        assertEquals(409, reply.status());
        assertEquals("ORDER_CONFLICT", reply.json().path("code").asText());
    }

    @ParameterizedTest(name = "{0} x {1}, купон={2} -> {3}")
    @CsvSource({"49999,2,false,99998", "50000,2,false,90000", "10000,1,true,9000", "100001,1,false,90001"})
    void discountRule(long price, int quantity, boolean coupon, long expected) throws Exception {
        var reply = postOrder(createProduct(price, 20), quantity, coupon);
        assertEquals(201, reply.status(), reply.text());
        assertEquals(expected, reply.json().path("total").asLong());
    }

    @Test
    void workflowPostGetReturnGet() throws Exception {
        var id = createOrder();
        assertEquals("CONFIRMED", api.send("GET", "/orders/" + id, null).json().path("status").asText());
        assertEquals(200, api.send("POST", "/orders/" + id + "/return", null).status());
        assertEquals("RETURNED", api.send("GET", "/orders/" + id, null).json().path("status").asText());
    }
}
