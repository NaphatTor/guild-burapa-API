package com.burapa.guildseedfinder.admin;

import com.burapa.guildseedfinder.auth.UserProfile;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1")
public class RegistrationController {
    private final RegistrationService registrations;
    public RegistrationController(RegistrationService registrations) { this.registrations = registrations; }

    @GetMapping("/auth/registration")
    public RegistrationService.Registration status(Authentication auth) { return registrations.status((String) auth.getPrincipal()); }

    @PostMapping("/auth/registration")
    public RegistrationService.Registration submit(Authentication auth, @RequestBody Map<String, Object> body) {
        return registrations.submit((String) auth.getPrincipal(), body);
    }

    @GetMapping("/admin/registrations")
    public List<RegistrationService.Registration> pending(Authentication auth) {
        return registrations.pending((UserProfile) auth.getPrincipal());
    }

    @PostMapping("/admin/registrations/{uid}/approve")
    public UserProfile approve(Authentication auth, @PathVariable String uid, @RequestBody Map<String, Object> body) {
        return registrations.approve((UserProfile) auth.getPrincipal(), uid, body);
    }

    @PostMapping("/admin/registrations/{uid}/reject")
    public void reject(Authentication auth, @PathVariable String uid) {
        registrations.reject((UserProfile) auth.getPrincipal(), uid);
    }
}
