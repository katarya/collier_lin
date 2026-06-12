package com.lineage.service;

import io.openlineage.client.OpenLineage;
import io.openlineage.client.OpenLineageClient;
import io.openlineage.client.OpenLineageClientException;
import io.openlineage.client.transports.HttpConfig;
import io.openlineage.client.transports.HttpTransport;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.net.URI;

/**
 * Publishes OpenLineage RunEvents to a running Marquez instance.
 *
 * Uses the official OpenLineage {@link OpenLineageClient} over an {@link HttpTransport},
 * which handles serialization, retries and error reporting consistently with the spec.
 *
 * Configure {@code marquez.base-url} / {@code marquez.api-path} in application.yml
 * (defaults: http://localhost:5000 and /api/v1/lineage).
 */
@Service
public class MarquezPublisherService {

    private static final Logger log = LoggerFactory.getLogger(MarquezPublisherService.class);

    @Value("${marquez.base-url}")
    private String marquezBaseUrl;

    @Value("${marquez.api-path:/api/v1/lineage}")
    private String apiPath;

    private OpenLineageClient client;

    @PostConstruct
    void init() {
        HttpConfig httpConfig = new HttpConfig();
        httpConfig.setUrl(URI.create(marquezBaseUrl));
        httpConfig.setEndpoint(apiPath);
        this.client = new OpenLineageClient(new HttpTransport(httpConfig));
        log.info("Marquez publisher targeting {}{}", marquezBaseUrl, apiPath);
    }

    public void publish(OpenLineage.RunEvent event) {
        try {
            client.emit(event);
        } catch (OpenLineageClientException e) {
            String detail = "Marquez rejected RunEvent: " + e.getMessage();
            log.error(detail, e);
            throw new RuntimeException(detail, e);
        }
    }
}
