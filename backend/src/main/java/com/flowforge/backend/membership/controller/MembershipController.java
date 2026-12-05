package com.flowforge.backend.membership.controller;

import com.flowforge.backend.common.dto.PageResponse;
import com.flowforge.backend.identity.service.IdentityPrincipal;
import com.flowforge.backend.membership.dto.InviteMembershipRequest;
import com.flowforge.backend.membership.dto.MembershipResponse;
import com.flowforge.backend.membership.dto.MembershipStatusRequest;
import com.flowforge.backend.membership.service.MembershipService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/tenants/{tenantId}/memberships")
public class MembershipController {

    private final MembershipService membershipService;

    public MembershipController(MembershipService membershipService) {
        this.membershipService = membershipService;
    }

    @PostMapping("/invitations")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("@tenantAuthorization.hasPermission(#p0, authentication, 'MEMBERSHIP_MANAGE')")
    public MembershipResponse invite(@PathVariable UUID tenantId, @Valid @RequestBody InviteMembershipRequest request,
                                     @AuthenticationPrincipal IdentityPrincipal principal) {
        return membershipService.invite(principal.getUserId(), tenantId, request);
    }

    @GetMapping
    @PreAuthorize("@tenantAuthorization.hasPermission(#p0, authentication, 'MEMBERSHIP_READ')")
    public PageResponse<MembershipResponse> list(@PathVariable UUID tenantId,
                                                 @RequestParam(defaultValue = "0") int page,
                                                 @RequestParam(defaultValue = "20") int size,
                                                 @AuthenticationPrincipal IdentityPrincipal principal) {
        return membershipService.list(principal.getUserId(), tenantId, page, size);
    }

    @GetMapping("/{membershipId}")
    public MembershipResponse get(@PathVariable UUID tenantId, @PathVariable UUID membershipId,
                                  @AuthenticationPrincipal IdentityPrincipal principal) {
        return membershipService.get(principal.getUserId(), tenantId, membershipId);
    }

    @PostMapping("/{membershipId}/accept")
    public MembershipResponse accept(@PathVariable UUID tenantId, @PathVariable UUID membershipId,
                                     @AuthenticationPrincipal IdentityPrincipal principal) {
        return membershipService.accept(principal.getUserId(), tenantId, membershipId);
    }

    @PatchMapping("/{membershipId}/status")
    @PreAuthorize("@tenantAuthorization.hasPermission(#p0, authentication, 'MEMBERSHIP_MANAGE')")
    public MembershipResponse updateStatus(@PathVariable UUID tenantId, @PathVariable UUID membershipId,
                                           @Valid @RequestBody MembershipStatusRequest request,
                                           @AuthenticationPrincipal IdentityPrincipal principal) {
        return membershipService.updateStatus(principal.getUserId(), tenantId, membershipId, request.status());
    }

    @DeleteMapping("/{membershipId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("@tenantAuthorization.hasPermission(#p0, authentication, 'MEMBERSHIP_MANAGE')")
    public void remove(@PathVariable UUID tenantId, @PathVariable UUID membershipId,
                       @AuthenticationPrincipal IdentityPrincipal principal) {
        membershipService.remove(principal.getUserId(), tenantId, membershipId);
    }
}
