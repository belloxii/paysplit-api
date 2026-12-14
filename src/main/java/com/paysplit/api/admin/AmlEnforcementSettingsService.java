package com.paysplit.api.admin;

import com.paysplit.api.audit.AuditEventService;
import com.paysplit.api.user.AppUser;
import com.paysplit.api.user.AppUserRepository;
import java.util.Map;
import java.util.UUID;
import org.springframework.core.env.Environment;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class AmlEnforcementSettingsService {
    private static final String SETTING_KEY = "KYC_AML_ENFORCEMENT_ENABLED";
    private static final UUID SETTING_ID = UUID.fromString("00000000-0000-0000-0000-000000000037");

    private final JdbcTemplate jdbc;
    private final AppUserRepository users;
    private final AuditEventService audit;
    private final Environment environment;

    public AmlEnforcementSettingsService(JdbcTemplate jdbc, AppUserRepository users,
            AuditEventService audit, Environment environment) {
        this.jdbc = jdbc;
        this.users = users;
        this.audit = audit;
        this.environment = environment;
    }

    @Transactional(readOnly = true)
    public Settings get(String adminEmail) {
        requireAdmin(adminEmail);
        return new Settings(isEnabled(), canDisableHere(), environmentMode());
    }

    @Transactional
    public Settings update(String adminEmail, boolean enabled) {
        AppUser admin = requireAdmin(adminEmail);
        boolean previous = isEnabled();
        if (!enabled && !canDisableHere()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "AML enforcement can only be disabled in an isolated demo environment. Production enforcement is locked on.");
        }
        jdbc.update("""
                insert into app_system_setting (setting_key, boolean_value, updated_by, updated_at)
                values (?, ?, ?, now())
                on conflict (setting_key) do update
                  set boolean_value = excluded.boolean_value,
                      updated_by = excluded.updated_by,
                      updated_at = now()
                """, SETTING_KEY, enabled, admin.getId());
        audit.record(admin.getId(), "SYSTEM_SETTING", SETTING_ID,
                "ADMIN_KYC_AML_ENFORCEMENT_CHANGED",
                Map.of("setting", SETTING_KEY, "previousValue", previous,
                        "newValue", enabled, "environment", environmentMode()));
        return new Settings(enabled, canDisableHere(), environmentMode());
    }

    @Transactional(readOnly = true)
    public boolean isEnabled() {
        Boolean value = jdbc.query("""
                select boolean_value from app_system_setting where setting_key = ?
                """, rs -> rs.next() ? rs.getBoolean(1) : null, SETTING_KEY);
        return value == null || value || !canDisableHere();
    }

    private boolean canDisableHere() {
        boolean demo = false;
        for (String profile : environment.getActiveProfiles()) {
            if ("prod".equalsIgnoreCase(profile) || "production".equalsIgnoreCase(profile)) return false;
            if ("demo".equalsIgnoreCase(profile)) demo = true;
        }
        return demo;
    }

    private String environmentMode() {
        for (String profile : environment.getActiveProfiles()) {
            if ("prod".equalsIgnoreCase(profile) || "production".equalsIgnoreCase(profile)) return "PRODUCTION";
        }
        return canDisableHere() ? "DEMO" : "NON_DEMO";
    }

    private AppUser requireAdmin(String email) {
        AppUser admin = users.findByEmailIgnoreCase(email)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
        if (!"ADMIN".equalsIgnoreCase(admin.getRole())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Administrator access is required.");
        }
        return admin;
    }

    public record Settings(boolean amlEnforcementEnabled, boolean canDisableAmlEnforcement,
            String environmentMode) {}
}
