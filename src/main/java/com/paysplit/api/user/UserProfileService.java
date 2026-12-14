package com.paysplit.api.user;

import com.paysplit.api.audit.AuditEventService;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

@Service
public class UserProfileService {
    private final AppUserRepository users;
    private final AuditEventService audit;

    public UserProfileService(AppUserRepository users, AuditEventService audit) {
        this.users = users;
        this.audit = audit;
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

    @Transactional(readOnly = true)
    public String getPhotoFilename(String email) {
        String filename = requireUser(email).getProfilePhotoFilename();
        if (filename == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "No profile photo has been uploaded.");
        }
        return filename;
    }

    @Transactional
    public UserProfileResponse updatePhoto(String email, MultipartFile file, ProfilePhotoStorageService photos) {
        AppUser user = requireUser(email);
        String previous = user.getProfilePhotoFilename();
        String saved = photos.store(file);
        user.updateProfilePhoto(saved);
        audit.record(user.getId(), "USER", user.getId(), "PROFILE_PHOTO_UPDATED",
                Map.of("format", "JPEG", "dimensions", "256x256"));
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int status) {
                if (status == TransactionSynchronization.STATUS_COMMITTED) {
                    if (previous != null && !previous.equals(saved)) photos.delete(previous);
                } else {
                    photos.delete(saved);
                }
            }
        });
        return UserProfileResponse.from(user);
    }

    private AppUser requireUser(String email) {
        return users.findByEmailIgnoreCase(email)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
    }

    private String clean(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
