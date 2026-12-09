package com.paysplit.api.admin;

import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/admin")
public class AdminController {
    private final AdminService admin;

    public AdminController(AdminService admin) {
        this.admin = admin;
    }

    @GetMapping("/overview")
    public AdminService.Overview overview() {
        return admin.overview();
    }

    @GetMapping("/users")
    public AdminService.UserPage users(
            @RequestParam(defaultValue = "") String query,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return admin.users(query, page, size);
    }

    @GetMapping("/users/{userId}")
    public AdminService.UserDetail user(
            @AuthenticationPrincipal UserDetails principal,
            @PathVariable UUID userId) {
        return admin.userDetail(principal.getUsername(), userId);
    }
}
