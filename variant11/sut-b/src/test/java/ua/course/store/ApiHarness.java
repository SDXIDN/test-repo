package ua.course.store;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.flywaydb.core.Flyway;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.web.servlet.context.ServletWebServerApplicationContext;
import org.testcontainers.containers.PostgreSQLContainer;

import java.net.URI;
import java.net.http.*;

/** Спільний запуск застосунку на випадковому порту з БД у контейнері (ЛР6, ЛР12). */
final class ApiHarness implements AutoCloseable {
    record Reply(int status, String text) {
        JsonNode json() throws Exception { return new ObjectMapper().readTree(text); }
    }

    private final PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:17.6-alpine");
    private final HttpClient http = HttpClient.newHttpClient();
    private final ServletWebServerApplicationContext app;

    ApiHarness() {
        postgres.start();
        Flyway.configure().dataSource(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword())
                .locations("classpath:db/migration").executeInTransaction(false).load().migrate();
        app = (ServletWebServerApplicationContext) SpringApplication.run(StoreApplication.class,
                "--server.port=0", "--spring.flyway.enabled=false",
                "--spring.datasource.url=" + postgres.getJdbcUrl(),
                "--spring.datasource.username=" + postgres.getUsername(),
                "--spring.datasource.password=" + postgres.getPassword());
    }

    Reply send(String method, String path, String body) throws Exception {
        var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + app.getWebServer().getPort() + path))
                .header("Content-Type", "application/json")
                .method(method, body == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(body))
                .build();
        var response = http.send(request, HttpResponse.BodyHandlers.ofString());
        return new Reply(response.statusCode(), response.body());
    }

    @Override
    public void close() {
        app.close();
        postgres.stop();
    }
}
