package pl.piomin.services.controller;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.client.RestClient;

@RestController
public class SecureCallerController {

    private final RestClient restClient;

    @Value("${client.url}")
    String clientUrl;

    public SecureCallerController(RestClient restClient) {
        this.restClient = restClient;
    }

    @GetMapping("/caller")
    public String call() {
        return "I'm `secure-caller`! calling... " +
                restClient.get().uri(clientUrl).retrieve().body(String.class);
    }
}
