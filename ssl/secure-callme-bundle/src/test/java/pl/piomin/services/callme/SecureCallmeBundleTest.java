package pl.piomin.services.callme;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.restclient.autoconfigure.RestClientSsl;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.web.client.RestClient;

import static org.junit.jupiter.api.Assertions.assertEquals;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
public class SecureCallmeBundleTest {

    @Autowired
    RestClient restClient;
    @LocalServerPort
    Integer port;

    @Test
    void call() {
        String res = restClient.get()
                .uri("https://localhost:" + port + "/callme")
                .retrieve()
                .body(String.class);
        assertEquals("I'm secure-callme-bundle!", res);
    }

    @TestConfiguration
    public static class TestRestClientConfiguration {
        @Bean
        RestClient restClient(RestClient.Builder builder, RestClientSsl ssl) {
            return builder.apply(ssl.fromBundle("server")).build();
        }
    }
}
