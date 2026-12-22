package ua.course.store;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.net.URI;
import java.net.http.*;
import java.time.Duration;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** ЛР5. PostgreSQL і WireMock у контейнерах; порти та облікові дані беруться з контейнерів. */
@Testcontainers
class OrderTestcontainersIT {
    @Container
    static final PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:17.6-alpine");
    @Container
    static final GenericContainer<?> wiremock = new GenericContainer<>("wiremock/wiremock:3.9.1")
            .withExposedPorts(8080)
            .waitingFor(Wait.forHttp("/__admin/mappings").forStatusCode(200));

    private static final HttpClient http = HttpClient.newHttpClient();
    private static final ObjectMapper json = new ObjectMapper();
    private static JdbcTemplate jdbc;
    private ProductRepository products;
    private OrderRepository orders;
    private OrderService service;

    @BeforeAll
    static void migrate() {
        Flyway.configure().dataSource(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword())
                .locations("classpath:db/migration").executeInTransaction(false).load().migrate();
        jdbc = new JdbcTemplate(new DriverManagerDataSource(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword()));
    }

    private static String wiremockUrl() { return "http://" + wiremock.getHost() + ":" + wiremock.getMappedPort(8080); }

    private static String admin(String method, String path, String body) throws Exception {
        var request = HttpRequest.newBuilder(URI.create(wiremockUrl() + "/__admin" + path))
                .method(method, HttpRequest.BodyPublishers.ofString(body)).build();
        var response = http.send(request, HttpResponse.BodyHandlers.ofString());
        assertTrue(response.statusCode() < 300, response.body());
        return response.body();
    }

    private static void stub(int status, String responseBody) throws Exception {
        admin("POST", "/mappings", json.writeValueAsString(java.util.Map.of(
                "request", java.util.Map.of("method", "POST", "urlPath", "/order-policy"),
                "response", java.util.Map.of("status", status, "body", responseBody,
                        "headers", java.util.Map.of("Content-Type", "application/json")))));
    }

    private static int requestCount() throws Exception {
        return json.readTree(admin("GET", "/requests", "")).path("requests").size();
    }

    @BeforeEach
    void cleanState() throws Exception {
        jdbc.execute("TRUNCATE order_items, orders, products RESTART IDENTITY CASCADE");
        admin("POST", "/reset", "");
        products = new ProductRepository(jdbc);
        orders = new OrderRepository(jdbc);
        service = new OrderService(products, orders,
                new HttpOrderPolicy(URI.create(wiremockUrl()), Duration.ofSeconds(5)));
    }

    private Product product(int stock) throws Exception {
        return products.create(new Product(0, UUID.randomUUID().toString(), 50_000, stock, false));
    }

    private static OrderRequest request(Product p, int quantity) {
        return new OrderRequest(UUID.randomUUID().toString(), p.id(), quantity, false, false);
    }

    private static void assertPolicyRequest(Product p, int quantity) throws Exception {
        var requests = json.readTree(admin("GET", "/requests", "")).path("requests");
        assertEquals(1, requests.size());
        var sent = requests.get(0).path("request");
        assertEquals("POST", sent.path("method").asText());
        assertEquals("/order-policy", sent.path("url").asText());
        var body = json.readTree(sent.path("body").asText());
        assertEquals(p.id(), body.path("productId").asLong());
        assertEquals(quantity, body.path("quantity").asInt());
    }

    @Test
    void allowedOrderIsPersisted() throws Exception {
        stub(200, "{\"allowed\":true}");
        var p = product(5);
        var placed = service.placeOrder(request(p, 2));
        var stored = orders.findById(placed.id());
        assertEquals(90_000, stored.total());
        assertEquals(OrderStatus.CONFIRMED, stored.status());
        assertPolicyRequest(p, 2);
    }

    @Test
    void externalDenialLeavesNoOrder() throws Exception {
        stub(200, "{\"allowed\":false}");
        var p = product(5);
        assertThrows(OrderRejectedException.class, () -> service.placeOrder(request(p, 1)));
        assertTrue(orders.findAll().isEmpty());
        assertPolicyRequest(p, 1);
    }

    @Test
    void unavailableServiceLeavesNoOrder() throws Exception {
        stub(503, "{}");
        var p = product(5);
        assertThrows(IllegalStateException.class, () -> service.placeOrder(request(p, 1)));
        assertTrue(orders.findAll().isEmpty());
        assertPolicyRequest(p, 1);
    }

    @Test
    void localStockRejectionDoesNotCallService() throws Exception {
        stub(200, "{\"allowed\":true}");
        var p = product(1);
        assertThrows(OrderRejectedException.class, () -> service.placeOrder(request(p, 2)));
        assertTrue(orders.findAll().isEmpty());
        assertEquals(0, requestCount());
    }
}
