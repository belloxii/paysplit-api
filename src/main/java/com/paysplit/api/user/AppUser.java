package com.paysplit.api.user;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "app_user")
public class AppUser {
    @Id private UUID id;
    @Column(name = "email", nullable = false, unique = true, length = 320) private String email;
    @Column(name = "account_id", nullable = false, unique = true, length = 20, insertable = false, updatable = false) private String accountId;
    @Column(name = "password_hash", nullable = false, length = 255) private String passwordHash;
    @Column(name = "full_name", nullable = false, length = 120) private String fullName;
    @Column(name = "role", nullable = false, length = 20) private String role = "USER";
    @Column(name = "phone", length = 30) private String phone;
    @Column(name = "country_code", nullable = false, length = 2) private String countryCode = "NG";
    @Column(name = "currency", nullable = false, length = 3) private String currency = "NGN";
    @Column(name = "employer_name", length = 160) private String employerName;
    @Column(name = "profile_photo_filename", length = 80) private String profilePhotoFilename;
    @Column(name = "password_changed_at") private Instant passwordChangedAt;
    @Column(name = "email_verified", nullable = false) private boolean emailVerified = false;
    @Column(name = "created_at", nullable = false) private Instant createdAt;
    @Column(name = "updated_at", nullable = false) private Instant updatedAt;

    protected AppUser() {}
    public AppUser(String email, String passwordHash, String fullName) {
        this.id = UUID.randomUUID();
        this.email = email;
        this.passwordHash = passwordHash;
        this.fullName = fullName;
        this.role = "USER";
    }
    public void updateProfile(String fullName, String phone, String countryCode,
            String currency, String employerName) {
        this.fullName = fullName;
        this.phone = phone;
        this.countryCode = countryCode;
        this.currency = currency;
        this.employerName = employerName;
    }
    public void updateProfilePhoto(String filename) { this.profilePhotoFilename = filename; }
    public String getProfilePhotoFilename() { return profilePhotoFilename; }
    public void markEmailVerified() { this.emailVerified = true; }
    public boolean isEmailVerified() { return emailVerified; }
    public void changePassword(String passwordHash) {
        this.passwordHash = passwordHash;
        this.passwordChangedAt = Instant.now();
    }
    @PrePersist void onCreate() {
        Instant now = Instant.now();
        createdAt = now;
        updatedAt = now;
        if (role == null || role.isBlank()) role = "USER";
    }
    @PreUpdate void onUpdate() { updatedAt = Instant.now(); }
    public UUID getId() { return id; }
    public String getEmail() { return email; }
    public String getAccountId() { return accountId; }
    public String getPasswordHash() { return passwordHash; }
    public String getFullName() { return fullName; }
    public String getRole() { return role; }
    public String getPhone() { return phone; }
    public String getCountryCode() { return countryCode; }
    public String getCurrency() { return currency; }
    public String getEmployerName() { return employerName; }
    public Instant getPasswordChangedAt() { return passwordChangedAt; }
    public Instant getCreatedAt() { return createdAt; }
}
