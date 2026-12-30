package pl.piomin.services;

import org.apache.hc.client5.http.classic.HttpClient;
import org.apache.hc.client5.http.impl.classic.HttpClients;
import org.apache.hc.client5.http.impl.io.PoolingHttpClientConnectionManagerBuilder;
import org.apache.hc.client5.http.io.HttpClientConnectionManager;
import org.apache.hc.client5.http.ssl.DefaultClientTlsStrategy;
import org.apache.hc.core5.ssl.SSLContextBuilder;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.http.client.HttpComponentsClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import pl.piomin.services.configuration.ClientSSLProperties;

import javax.net.ssl.SSLContext;
import java.io.File;
import java.io.IOException;
import java.security.GeneralSecurityException;


@SpringBootApplication
@EnableConfigurationProperties(ClientSSLProperties.class)
public class SecureCaller {

    public static void main(String[] args) {
        SpringApplication.run(SecureCaller.class, args);
    }

    @Bean
    RestClient restClient(RestClient.Builder builder, ClientSSLProperties clientSSLProperties)
            throws GeneralSecurityException, IOException {
        final SSLContext sslContext = new SSLContextBuilder()
                .loadTrustMaterial(
                        new File(clientSSLProperties.trustStore()),
                        clientSSLProperties.trustStorePassword().toCharArray())
                .loadKeyMaterial(
                        new File(clientSSLProperties.keyStore()),
                        clientSSLProperties.keyStorePassword().toCharArray(),
                        clientSSLProperties.keyStorePassword().toCharArray()
                )
                .build();

        final HttpClientConnectionManager cm = PoolingHttpClientConnectionManagerBuilder.create()
                .setTlsSocketStrategy(new DefaultClientTlsStrategy(sslContext))
                .build();

        final HttpClient httpClient = HttpClients.custom()
                .setConnectionManager(cm)
                .evictExpiredConnections()
                .build();

        return builder
                .requestFactory(new HttpComponentsClientHttpRequestFactory(httpClient))
                .build();
    }
}
