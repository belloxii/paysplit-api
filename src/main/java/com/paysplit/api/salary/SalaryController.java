package com.paysplit.api.salary;

import jakarta.validation.Valid;
import java.net.URI;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
public class SalaryController {
    private final SalaryCycleService service;
    public SalaryController(SalaryCycleService service) { this.service = service; }

    @GetMapping("/salary-schedule")
    public ResponseEntity<SalaryScheduleResponse> schedule(@AuthenticationPrincipal UserDetails principal) {
        SalaryScheduleResponse schedule = service.getSchedule(principal.getUsername());
        return schedule == null ? ResponseEntity.noContent().build() : ResponseEntity.ok(schedule);
    }

    @PutMapping("/salary-schedule")
    public SalaryScheduleResponse saveSchedule(@AuthenticationPrincipal UserDetails principal,
            @Valid @RequestBody SalaryScheduleRequest request) {
        return service.saveSchedule(principal.getUsername(), request);
    }

    @GetMapping("/salary-cycles")
    public List<SalaryCycleResponse> history(@AuthenticationPrincipal UserDetails principal) {
        return service.history(principal.getUsername());
    }

    @PostMapping("/salary-cycles/run-now")
    public ResponseEntity<SalaryCycleResponse> runNow(@AuthenticationPrincipal UserDetails principal,
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            @Valid @RequestBody RunSalaryCycleRequest request) {
        SalaryCycleResponse result = service.runNow(principal.getUsername(), idempotencyKey, request);
        return ResponseEntity.created(URI.create("/api/v1/salary-cycles")).body(result);
    }
}