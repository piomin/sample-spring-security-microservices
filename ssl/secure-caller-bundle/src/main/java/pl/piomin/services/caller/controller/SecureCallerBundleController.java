package pl.piomin.services.caller.controller;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import pl.piomin.services.caller.client.ReloadableRestClient;

@RestController
public class SecureCallerBundleController {

    private final ReloadableRestClient restClient;

    public SecureCallerBundleController(ReloadableRestClient restClient) {
        this.restClient = restClient;
    }

    @GetMapping({"/caller", "/caller/client"})
    public String call() {
        return "I'm `secure-caller`! calling... " +
                restClient.get().get().retrieve().body(String.class);
    }
}
