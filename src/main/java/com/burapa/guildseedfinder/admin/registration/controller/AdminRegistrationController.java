package com.burapa.guildseedfinder.admin.registration.controller;

import com.burapa.guildseedfinder.auth.Model.UserProfile;
import com.burapa.guildseedfinder.registration.service.RegistrationService;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/admin/registrations")
public class AdminRegistrationController {
    private final RegistrationService registrations;
    public AdminRegistrationController(RegistrationService registrations) { this.registrations = registrations; }

    @GetMapping
    public List<RegistrationService.Registration> pending(Authentication auth) {
        return registrations.pending((UserProfile) auth.getPrincipal());
    }

    @PostMapping("/{uid}/approve")
    public UserProfile approve(Authentication auth, @PathVariable String uid, @RequestBody Map<String, Object> body) {
        return registrations.approve((UserProfile) auth.getPrincipal(), uid, body);
    }

    @PostMapping("/{uid}/reject")
    public void reject(Authentication auth, @PathVariable String uid) {
        registrations.reject((UserProfile) auth.getPrincipal(), uid);
    }
}
