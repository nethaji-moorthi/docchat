package com.docchat.status;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** Used by the hosting health check, and by the UI to tell when the server has woken up. */
@RestController
public class StatusController {

    public record Status(String app, String status) {
    }

    @GetMapping("/api/status")
    public Status status() {
        return new Status("docchat", "UP");
    }
}
