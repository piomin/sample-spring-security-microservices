package pl.piomin.services.configuration;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("client.ssl")
public record ClientSSLProperties(String keyStore,
                                  String keyStorePassword,
                                  String trustStore,
                                  String trustStorePassword) {
}
