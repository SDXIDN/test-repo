package ua.course.store;

import org.junit.jupiter.api.*;
import java.util.Random;
import static org.junit.jupiter.api.Assertions.*;

/**
 * ЛР12: fuzz REST API. Бюджет -Dfuzz.cases (300), seed -Dfuzz.seed (20261223).
 * Інваріант: жодна відповідь не є 500. Тести з тегом defect зараз мають падати (артикул > 40 символів -> 500).
 */
@Tag("defect")
class OrderFuzzIT {
    private static ApiHarness api;

    @BeforeAll static void start() { api = new ApiHarness(); }
    @AfterAll static void stop() { if (api != null) api.close(); }

    private static String text(Random r) {
        String[] pool = {"", " ", "a", "'", "\"", "\\", "<x>", "Ї", "\u0000", "a".repeat(40), "a".repeat(41)};
        return pool[r.nextInt(pool.length)] + (r.nextBoolean() ? r.nextInt(1_000_000) : "");
    }

    private static String number(Random r) {
        String[] pool = {"-1", "0", "1", "20", "21", "99", "100", "1000000", "1000001", "9223372036854775808",
                "1.5", "null", "\"abc\"", "{}", "[]", "true"};
        return pool[r.nextInt(pool.length)];
    }

    private static String quote(String s) throws Exception {
        return new com.fasterxml.jackson.databind.ObjectMapper().writeValueAsString(s);
    }

    @Test
    void randomInputNeverCausesServerError() throws Exception {
        long seed = Long.getLong("fuzz.seed", 20261223L);
        int cases = Integer.getInteger("fuzz.cases", 300);
        var random = new Random(seed);
        for (int i = 0; i < cases; i++) {
            boolean product = random.nextBoolean();
            String path = product ? "/products" : "/orders";
            String body = product
                    ? "{\"sku\":" + quote(text(random)) + ",\"unitPrice\":" + number(random) + ",\"stock\":" + number(random) + "}"
                    : "{\"reference\":" + quote(text(random)) + ",\"productId\":" + number(random) + ",\"quantity\":" + number(random) + "}";
            var reply = api.send("POST", path, body);
            assertNotEquals(500, reply.status(), "seed=" + seed + " case=" + i + " " + path + " " + body);
        }
    }

    /** Детермінований regression-тест для знайденого класу входів. */
    @Test
    void tooLongSkuIsInvalidRequest() throws Exception {
        var reply = api.send("POST", "/products",
                "{\"sku\":\"" + "a".repeat(41) + "\",\"unitPrice\":100,\"stock\":1,\"onSale\":false}");
        assertEquals(400, reply.status(), reply.text());
    }
}
