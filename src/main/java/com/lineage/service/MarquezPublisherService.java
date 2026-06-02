package com.lineage.service;

import com.lineage.model.openlineage.RunEvent;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.*;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestTemplate;

/**
 * Publishes an OpenLineage RunEvent to a running Marquez instance.
 *
 * Configure marquez.base-url in application.yml (default: http://localhost:5000).
 */
@Service
public class MarquezPublisherService {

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

        ResponseEntity<String> response =
                restTemplate.postForEntity(url, new HttpEntity<>(event, headers), String.class);

        if (!response.getStatusCode().is2xxSuccessful()) {
            throw new RestClientException(
                    "Marquez returned non-2xx status: " + response.getStatusCode());
        }
    }
}
