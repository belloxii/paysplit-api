package com.paysplit.api.user;

import com.paysplit.api.audit.AuditEventService;
import java.util.Map;\nimport org.springframework.web.multipart.MultipartFile;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class UserProfileService {
    private final AppUserRepository users;
    private final AuditEventService audit;
    public UserProfileService(AppUserRepository users, AuditEventService audit) {
        this.users = users; this.audit = audit;
    }
    @Transactional(readOnly = true)
    public UserProfileResponse get(String email) {
        return UserProfileResponse.from(requireUser(email));
    }
    @Transactional
    public UserProfileResponse update(String email, UserProfileRequest request) {
        AppUser user = requireUser(email);
        String fullName = request.fullName().trim();
        String country = request.countryCode().trim().toUpperCase(java.util.Locale.ROOT);
        String currency = request.currency().trim().toUpperCase(java.util.Locale.ROOT);
        String phone = clean(request.phone());
        String employer = clean(request.employerName());
        user.updateProfile(fullName, phone, country, currency, employer);
        audit.record(user.getId(), "USER", user.getId(), "PROFILE_UPDATED",
                Map.of("countryCode", country, "currency", currency,
                        "phoneProvided", phone != null, "employerProvided", employer != null));
        return UserProfileResponse.from(user);
    }
    @Transactional(readOnly = true)\n    public String getPhotoFilename(String email) {\n        return requireUser(email).getProfilePhotoFilename();\n    }\n    @Transactional\n    public UserProfileResponse updatePhoto(String email, MultipartFile file, ProfilePhotoStorageService photos) {\n        AppUser user = requireUser(email);\n        String previous = user.getProfilePhotoFilename();\n        String saved = photos.store(file);\n        user.updateProfilePhoto(saved);\n        audit.record(user.getId(), "USER", user.getId(), "PROFILE_PHOTO_UPDATED",\n                Map.of("format", "JPEG", "dimensions", "256x256"));\n        if (previous != null && !previous.equals(saved)) photos.delete(previous);\n        return UserProfileResponse.from(user);\n    }\n    private AppUser requireUser(String email) {
        return users.findByEmailIgnoreCase(email)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
    }
    private String clean(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
