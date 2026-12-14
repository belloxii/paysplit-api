package com.paysplit.api.user;

import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/profile")
public class UserProfileController {
    private final UserProfileService profiles;
    private final UserDataExportService dataExports;
    private final ProfilePhotoStorageService photos;
    public UserProfileController(UserProfileService profiles, UserDataExportService dataExports) {
        this.profiles = profiles;
        this.dataExports = dataExports;
    }
    @GetMapping("/export")
    public UserDataExportService.UserDataExport export(@AuthenticationPrincipal UserDetails principal) {
        return dataExports.export(principal.getUsername());
    }
    @GetMapping
    public UserProfileResponse get(@AuthenticationPrincipal UserDetails principal) {
        return profiles.get(principal.getUsername());
    }
    @PutMapping
    public UserProfileResponse update(@AuthenticationPrincipal UserDetails principal,
            @Valid @RequestBody UserProfileRequest request) {
        return profiles.update(principal.getUsername(), request);
    }
}
