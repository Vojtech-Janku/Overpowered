package io.github.vojtechjanku.overpowered;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.test.context.DynamicPropertyRegistrar;

/**
 * Google's side of "Continue with Google": the page where a person picks their account, and the
 * address where the app trades the code from it for a signed answer. The app checks the signature,
 * the audience and the nonce as it does with the real one.
 */
public class FakeGoogle implements AutoCloseable {

    /** {@code hostedDomain} is set for an address of a company or school whose mail Google runs. */
    public record Account(String id, String email, boolean verified, String hostedDomain) {

        /** A new account with this address, which Google knows belongs to the person. */
        public static Account of(String email) {
            return new Account(UUID.randomUUID().toString(), email, true, null);
        }
    }

    private record Answer(Account account, String nonce) { }

    private static final String CLIENT_ID = "the-game";

    private final Map<String, Account> accounts = new ConcurrentHashMap<>();
    private final Map<String, Answer> answers = new ConcurrentHashMap<>();
    private final HttpServer server;
    private final RSAKey key;

    FakeGoogle() throws IOException, JOSEException {
        key = new RSAKeyGenerator(2048).keyID("test").generate();
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/auth", this::pickAccount);
        server.createContext("/token", this::token);
        server.createContext("/certs", exchange ->
                send(exchange, "application/json", new JWKSet(key.toPublicJWK()).toString()));
        server.start();
    }

    private String url(String path) {
        return "http://localhost:" + server.getAddress().getPort() + path;
    }

    /** The page where people pick an account offers this one from now on. */
    public void knows(Account account) {
        accounts.put(account.email(), account);
    }

    /** What comes back to the app once the person picks {@code account}; {@code sentTo} is where the app sent them. */
    public Map<String, String> pick(URI sentTo, Account account) {
        Map<String, String> asked = parameters(sentTo.getRawQuery());
        String code = UUID.randomUUID().toString();
        answers.put(code, new Answer(account, asked.get("nonce")));
        return Map.of("code", code, "state", asked.get("state"));
    }

    private void pickAccount(HttpExchange exchange) throws IOException {
        URI sentTo = exchange.getRequestURI();
        Map<String, String> asked = parameters(sentTo.getRawQuery());
        String links = accounts.values().stream()
                .map(account -> link(asked, pick(sentTo, account), account.email()))
                .collect(Collectors.joining());
        String cancel = link(asked, Map.of("error", "access_denied", "state", asked.get("state")), "Cancel");
        send(exchange, "text/html", "<title>Pick an account</title>" + links + cancel);
    }

    private static String link(Map<String, String> asked, Map<String, String> answer, String text) {
        String query = answer.entrySet().stream()
                .map(e -> e.getKey() + "=" + URLEncoder.encode(e.getValue(), StandardCharsets.UTF_8))
                .collect(Collectors.joining("&"));
        return "<p><a href=\"%s?%s\">%s</a></p>".formatted(asked.get("redirect_uri"), query, text);
    }

    private void token(HttpExchange exchange) throws IOException {
        String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
        Answer answer = answers.remove(parameters(body).get("code"));
        if (answer == null) {
            exchange.sendResponseHeaders(400, -1);
            return;
        }
        send(exchange, "application/json", """
                {"access_token": "unused", "token_type": "Bearer", "expires_in": 3600, "id_token": "%s"}
                """.formatted(signed(answer)));
    }

    private String signed(Answer answer) {
        Instant now = Instant.now();
        var claims = new JWTClaimsSet.Builder()
                .issuer("https://accounts.google.com")
                .audience(CLIENT_ID)
                .subject(answer.account().id())
                .claim("email", answer.account().email())
                .claim("email_verified", answer.account().verified())
                .claim("nonce", answer.nonce())
                .issueTime(Date.from(now))
                .expirationTime(Date.from(now.plusSeconds(3600)));
        if (answer.account().hostedDomain() != null) {
            claims.claim("hd", answer.account().hostedDomain());
        }
        try {
            var token = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.RS256).keyID("test").build(), claims.build());
            token.sign(new RSASSASigner(key));
            return token.serialize();
        } catch (JOSEException e) {
            throw new IllegalStateException(e);
        }
    }

    private static Map<String, String> parameters(String query) {
        return Stream.of(query.split("&"))
                .map(pair -> pair.split("=", 2))
                .collect(Collectors.toMap(pair -> pair[0], pair -> URLDecoder.decode(pair[1], StandardCharsets.UTF_8)));
    }

    private static void send(HttpExchange exchange, String type, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", type + "; charset=utf-8");
        exchange.sendResponseHeaders(200, bytes.length);
        try (var out = exchange.getResponseBody()) {
            out.write(bytes);
        }
    }

    @Override
    public void close() {
        server.stop(0);
    }

    /** For a test with {@code @ActiveProfiles("google")}: the profile of a real server, pointed here. */
    @TestConfiguration(proxyBeanMethods = false)
    public static class Configuration {

        @Bean
        FakeGoogle google() throws Exception {
            return new FakeGoogle();
        }

        @Bean
        DynamicPropertyRegistrar googleIsFake(FakeGoogle google) {
            String provider = "spring.security.oauth2.client.provider.google.";
            return properties -> {
                properties.add(provider + "authorization-uri", () -> google.url("/auth"));
                properties.add(provider + "token-uri", () -> google.url("/token"));
                properties.add(provider + "jwk-set-uri", () -> google.url("/certs"));
            };
        }
    }
}
