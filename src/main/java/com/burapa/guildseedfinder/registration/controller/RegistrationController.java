package com.burapa.guildseedfinder.registration.controller;

import com.burapa.guildseedfinder.registration.service.RegistrationService;

import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/auth/registration")
public class RegistrationController {
    private final RegistrationService registrations;
    public RegistrationController(RegistrationService registrations) { this.registrations = registrations; }

    @GetMapping
    public RegistrationService.Registration status(Authentication auth) { return registrations.status((String) auth.getPrincipal()); }

    @PostMapping
    public RegistrationService.Registration submit(Authentication auth, @RequestBody Map<String, Object> body) {
        return registrations.submit((String) auth.getPrincipal(), body);
    }
}
