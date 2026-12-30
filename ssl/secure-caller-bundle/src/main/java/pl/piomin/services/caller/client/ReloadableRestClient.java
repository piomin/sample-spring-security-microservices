package pl.piomin.services.caller.client;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.restclient.autoconfigure.RestClientSsl;
import org.springframework.boot.ssl.SslBundle;
import org.springframework.boot.ssl.SslBundles;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.security.KeyStoreException;

/**
 * Holds a {@link RestClient} which is rebuilt each time the "client" SSL bundle is reloaded.
 * Callers have to use {@link #get()} on each request instead of keeping the returned instance.
 */
@Component
public class ReloadableRestClient {

    private static final Logger LOG = LoggerFactory.getLogger(ReloadableRestClient.class);
    private static final String BUNDLE_NAME = "client";

    private final RestClient.Builder builder;
    private final RestClientSsl ssl;
    private volatile RestClient restClient;

    public ReloadableRestClient(RestClient.Builder restClientBuilder,
                                RestClientSsl ssl,
                                SslBundles sslBundles,
                                @Value("${client.url}") String clientUrl) {
        this.builder = restClientBuilder.baseUrl(clientUrl);
        this.ssl = ssl;
        this.restClient = build(sslBundles.getBundle(BUNDLE_NAME));
        sslBundles.addBundleUpdateHandler(BUNDLE_NAME, this::reload);
    }

    public RestClient get() {
        return restClient;
    }

    private void reload(SslBundle sslBundle) {
        try {
            LOG.info("Bundle updated: {}", sslBundle.getStores().getKeyStore().getCertificate("certificate"));
        } catch (KeyStoreException e) {
            LOG.error("Error on getting certificate", e);
        }
        restClient = build(sslBundle);
    }

    private RestClient build(SslBundle sslBundle) {
        return builder.clone()
                .apply(ssl.fromBundle(sslBundle))
                .build();
    }
}
