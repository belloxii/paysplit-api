package com.paysplit.api.user;

import jakarta.validation.Valid;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/v1/profile")
public class UserProfileController {
    private final UserProfileService profiles;
    private final UserDataExportService dataExports;
    private final ProfilePhotoStorageService photos;

    public UserProfileController(UserProfileService profiles, UserDataExportService dataExports,
            ProfilePhotoStorageService photos) {
        this.profiles = profiles;
        this.dataExports = dataExports;
        this.photos = photos;
    }

    @GetMapping("/export")
    public UserDataExportService.UserDataExport export(@AuthenticationPrincipal UserDetails principal) {
        return dataExports.export(principal.getUsername());
    }

    @GetMapping
    public UserProfileResponse get(@AuthenticationPrincipal UserDetails principal) {
        return profiles.get(principal.getUsername());
    }

    @GetMapping(value = "/photo", produces = MediaType.IMAGE_JPEG_VALUE)
    public ResponseEntity<ByteArrayResource> photo(@AuthenticationPrincipal UserDetails principal) {
        byte[] image = photos.read(profiles.getPhotoFilename(principal.getUsername()));
        return ResponseEntity.ok()
                .contentType(MediaType.IMAGE_JPEG)
                .contentLength(image.length)
                .cacheControl(CacheControl.noCache().mustRevalidate())
                .body(new ByteArrayResource(image));
    }

    @PostMapping(value = "/photo", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public UserProfileResponse uploadPhoto(@AuthenticationPrincipal UserDetails principal,
            @RequestPart("file") MultipartFile file) {
        return profiles.updatePhoto(principal.getUsername(), file, photos);
    }

    @PutMapping
    public UserProfileResponse update(@AuthenticationPrincipal UserDetails principal,
            @Valid @RequestBody UserProfileRequest request) {
        return profiles.update(principal.getUsername(), request);
    }
}
