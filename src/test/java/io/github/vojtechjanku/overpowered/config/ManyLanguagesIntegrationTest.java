package io.github.vojtechjanku.overpowered.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

import io.github.vojtechjanku.overpowered.TestcontainersConfiguration;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;

/**
 * A browser set up with many languages still gets the page. Tomcat parses the Accept-Language
 * header for every request, and by default it gives up after ten languages with an exception,
 * which became a 500 on every page, the tab icon included. This needs a real Tomcat: MockMvc
 * never parses the header the same way.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(TestcontainersConfiguration.class)
class ManyLanguagesIntegrationTest {

    /** Twelve languages, as a browser in Switzerland can easily send them. */
    private static final String MANY_LANGUAGES = "de-CH,de;q=0.9,fr-CH;q=0.8,fr;q=0.7,it-CH;q=0.6,it;q=0.5,"
            + "rm;q=0.4,en-GB;q=0.3,en-US;q=0.2,en;q=0.1,es;q=0.1,pt;q=0.1";

    @LocalServerPort
    int port;

    @Test
    void aBrowserWithManyLanguagesStillGetsThePage() throws Exception {
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/login.html"))
                .header("Accept-Language", MANY_LANGUAGES)
                .build();

        HttpResponse<String> response;
        try (HttpClient client = HttpClient.newHttpClient()) {
            response = client.send(request, HttpResponse.BodyHandlers.ofString());
        }

        assertThat(response.statusCode()).isEqualTo(200);
    }
}
