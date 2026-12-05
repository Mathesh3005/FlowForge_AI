package com.flowforge.backend.tenant.controller;

import com.flowforge.backend.common.dto.PageResponse;
import com.flowforge.backend.identity.service.IdentityPrincipal;
import com.flowforge.backend.tenant.dto.TenantCreateRequest;
import com.flowforge.backend.tenant.dto.TenantResponse;
import com.flowforge.backend.tenant.dto.TenantUpdateRequest;
import com.flowforge.backend.tenant.service.TenantService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/tenants")
public class TenantController {

    private final TenantService tenantService;

    public TenantController(TenantService tenantService) {
        this.tenantService = tenantService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public TenantResponse create(@Valid @RequestBody TenantCreateRequest request,
                                 @AuthenticationPrincipal IdentityPrincipal principal) {
        return tenantService.create(principal.getUserId(), request);
    }

    @GetMapping
    public PageResponse<TenantResponse> list(@AuthenticationPrincipal IdentityPrincipal principal,
                                             @RequestParam(defaultValue = "0") int page,
                                             @RequestParam(defaultValue = "20") int size) {
        return tenantService.listAccessible(principal.getUserId(), page, size);
    }

    @GetMapping("/{tenantId}")
    public TenantResponse get(@PathVariable UUID tenantId, @AuthenticationPrincipal IdentityPrincipal principal) {
        return tenantService.get(principal.getUserId(), tenantId);
    }

    @PutMapping("/{tenantId}")
    public TenantResponse update(@PathVariable UUID tenantId, @Valid @RequestBody TenantUpdateRequest request,
                                 @AuthenticationPrincipal IdentityPrincipal principal) {
        return tenantService.update(principal.getUserId(), tenantId, request);
    }

    @PostMapping("/{tenantId}/suspend")
    public TenantResponse suspend(@PathVariable UUID tenantId, @AuthenticationPrincipal IdentityPrincipal principal) {
        return tenantService.suspend(principal.getUserId(), tenantId);
    }

    @PostMapping("/{tenantId}/activate")
    public TenantResponse activate(@PathVariable UUID tenantId, @AuthenticationPrincipal IdentityPrincipal principal) {
        return tenantService.activate(principal.getUserId(), tenantId);
    }
}
