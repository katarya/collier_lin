package com.lineage.service;

import com.lineage.model.openlineage.RunEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.*;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.client.RestTemplate;

/**
 * Publishes an OpenLineage RunEvent to a running Marquez instance.
 *
 * Configure marquez.base-url in application.yml (default: http://localhost:5000).
 */
@Service
public class MarquezPublisherService {

    private static final Logger log = LoggerFactory.getLogger(MarquezPublisherService.class);

    @Value("${marquez.base-url}")
    private String marquezBaseUrl;

    @Value("${marquez.api-path:/api/v1/lineage}")
    private String apiPath;

    private final RestTemplate restTemplate;

    public MarquezPublisherService(RestTemplate restTemplate) {
        this.restTemplate = restTemplate;
    }

    public void publish(RunEvent event) {
        String url = marquezBaseUrl + apiPath;
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);

        try {
            restTemplate.postForEntity(url, new HttpEntity<>(event, headers), String.class);
        } catch (RestClientResponseException e) {
            // Marquez returned a 4xx/5xx — include the response body so the caller knows why
            String detail = String.format("Marquez rejected RunEvent — HTTP %s: %s",
                    e.getStatusCode(), e.getResponseBodyAsString());
            log.error(detail);
            throw new RuntimeException(detail, e);
        }
    }
}
