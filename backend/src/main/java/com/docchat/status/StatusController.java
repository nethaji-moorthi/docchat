package com.docchat.status;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import com.docchat.RegionRule;

import jakarta.servlet.http.HttpServletRequest;

/** Used by the hosting health check, and by the UI to tell when the server has woken up. */
@RestController
public class StatusController {

    /** @param offered false if DocChat is not offered in the visitor's region, so that the page can say so */
    public record Status(String app, String status, boolean offered) {
    }

    private final RegionRule regionRule;

    StatusController(RegionRule regionRule) {
        this.regionRule = regionRule;
    }

    @GetMapping("/api/status")
    public Status status(HttpServletRequest request) {
        return new Status("docchat", "UP", regionRule.isOffered(request));
    }
}
