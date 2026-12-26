package com.nexuspay;

import jakarta.servlet.ServletContext;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.ObjectMapper;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(PostgresTestConfiguration.class)
class NexusPayApplicationTests {

    @LocalServerPort
    private int port;

    @Test
    void startsWebServer() {
        assertTrue(port > 0);
    }

    @Test
    void connectsToPostgreSql17(@Autowired JdbcTemplate jdbc) {
        Integer version = jdbc.queryForObject("SHOW server_version_num", Integer.class);
        assertEquals(17, version / 10000);
    }

    @Test
    void loginRotatesTheSessionCookieOnTheHttpServer(@Autowired ObjectMapper json,
                                                      @Autowired ServletContext context) throws Exception {
        assertEquals(30, context.getSessionTimeout());
        URI api = URI.create("http://127.0.0.1:" + port + "/api/");
        try (HttpClient client = HttpClient.newHttpClient()) {
            HttpRequest csrf = HttpRequest.newBuilder(api.resolve("auth/csrf")).build();
            HttpResponse<String> response = client.send(csrf, HttpResponse.BodyHandlers.ofString());
            assertEquals(200, response.statusCode());
            String token = json.readTree(response.body()).path("token").asString();
            String initialCookie = sessionCookie(response);

            String email = UUID.randomUUID() + "@example.test";
            HttpRequest register = HttpRequest.newBuilder(api.resolve("users"))
                    .header("Cookie", initialCookie)
                    .header("X-CSRF-TOKEN", token)
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString("""
                            {"email":"%s","password":"simulated-password"}
                            """.formatted(email)))
                    .build();
            assertEquals(201, client.send(register, HttpResponse.BodyHandlers.discarding()).statusCode());

            HttpRequest login = HttpRequest.newBuilder(api.resolve("auth/login"))
                    .header("Cookie", initialCookie)
                    .header("X-CSRF-TOKEN", token)
                    .header("Content-Type", "application/x-www-form-urlencoded")
                    .POST(HttpRequest.BodyPublishers.ofString("email=" + email + "&password=simulated-password"))
                    .build();
            HttpResponse<Void> authenticated = client.send(login, HttpResponse.BodyHandlers.discarding());
            assertEquals(200, authenticated.statusCode());
            String newCookie = sessionCookie(authenticated);
            assertFalse(newCookie.equals(initialCookie));
            assertEquals(401, identityStatus(client, api, initialCookie));
            assertEquals(200, identityStatus(client, api, newCookie));

            var renewed = client.send(HttpRequest.newBuilder(api.resolve("auth/csrf"))
                    .header("Cookie", newCookie).GET().build(), HttpResponse.BodyHandlers.ofString());
            assertEquals(200, renewed.statusCode());
            HttpRequest logout = HttpRequest.newBuilder(api.resolve("auth/logout"))
                    .header("Cookie", newCookie)
                    .header("X-CSRF-TOKEN", json.readTree(renewed.body()).path("token").asString())
                    .POST(HttpRequest.BodyPublishers.noBody()).build();
            assertEquals(204, client.send(logout, HttpResponse.BodyHandlers.discarding()).statusCode());
            assertEquals(401, identityStatus(client, api, newCookie));
        }
    }

    private String sessionCookie(HttpResponse<?> response) {
        String cookie = response.headers().firstValue("Set-Cookie").orElseThrow();
        assertTrue(cookie.startsWith("JSESSIONID="));
        assertTrue(cookie.contains("HttpOnly"));
        assertTrue(cookie.contains("SameSite=Lax"));
        assertTrue(cookie.contains("Secure"));
        return cookie.split(";", 2)[0];
    }

    private int identityStatus(HttpClient client, URI api, String cookie) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(api.resolve("users/me")).header("Cookie", cookie).build();
        return client.send(request, HttpResponse.BodyHandlers.discarding()).statusCode();
    }
}
