package com.flowforge.backend.identity.controller;

import com.flowforge.backend.common.dto.PageResponse;
import com.flowforge.backend.identity.config.IdentityProperties;
import com.flowforge.backend.identity.dto.CsrfTokenResponse;
import com.flowforge.backend.identity.dto.CurrentUserResponse;
import com.flowforge.backend.identity.dto.LoginRequest;
import com.flowforge.backend.identity.dto.EmailVerificationRequest;
import com.flowforge.backend.identity.dto.ResendVerificationRequest;
import com.flowforge.backend.identity.dto.RegistrationRequest;
import com.flowforge.backend.identity.dto.RegistrationResponse;
import com.flowforge.backend.identity.entity.User;
import com.flowforge.backend.identity.exception.IdentityException;
import com.flowforge.backend.identity.service.IdentityPrincipal;
import com.flowforge.backend.identity.service.AuthenticationAuditService;
import com.flowforge.backend.identity.service.IdentityService;
import com.flowforge.backend.identity.service.LoginThrottleService;
import com.flowforge.backend.membership.service.MembershipService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.logout.SecurityContextLogoutHandler;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/auth")
public class IdentityController {

    private final IdentityService identityService;
    private final AuthenticationAuditService authenticationAuditService;
    private final LoginThrottleService loginThrottleService;
    private final MembershipService membershipService;
    private final IdentityProperties identityProperties;
    private final AuthenticationManager authenticationManager;
    private final SecurityContextRepository securityContextRepository;
    private final SecurityContextLogoutHandler logoutHandler = new SecurityContextLogoutHandler();

    public IdentityController(
            IdentityService identityService,
            AuthenticationAuditService authenticationAuditService,
            LoginThrottleService loginThrottleService,
            MembershipService membershipService,
            IdentityProperties identityProperties,
            AuthenticationManager authenticationManager,
            SecurityContextRepository securityContextRepository
    ) {
        this.identityService = identityService;
        this.authenticationAuditService = authenticationAuditService;
        this.loginThrottleService = loginThrottleService;
        this.membershipService = membershipService;
        this.identityProperties = identityProperties;
        this.authenticationManager = authenticationManager;
        this.securityContextRepository = securityContextRepository;
    }

    @PostMapping("/register")
    public ResponseEntity<RegistrationResponse> register(
            @Valid @RequestBody RegistrationRequest request
    ) {
        if (!identityProperties.registrationEnabled()) {
            throw new IdentityException(
                    HttpStatus.FORBIDDEN,
                    "REGISTRATION_DISABLED",
                    "Registration is not available."
            );
        }

        User user = identityService.register(request.email(), request.password(), request.displayName());
        return ResponseEntity.status(HttpStatus.CREATED).body(
                new RegistrationResponse(user.getId(), user.getEmail(), user.getStatus())
        );
    }

    @PostMapping("/login")
    public CurrentUserResponse login(
            @Valid @RequestBody LoginRequest request,
            HttpServletRequest servletRequest,
            HttpServletResponse servletResponse
    ) {
        String remoteAddress = servletRequest.getRemoteAddr();
        if (loginThrottleService.isSourceRateLimited(remoteAddress)) {
            throw new IdentityException(HttpStatus.TOO_MANY_REQUESTS, "LOGIN_RATE_LIMITED",
                    "Too many login requests. Please try again later.");
        }
        if (loginThrottleService.isBlocked(request.email(), remoteAddress)) {
            throw invalidCredentials();
        }

        Authentication authentication;
        try {
            authentication = authenticationManager.authenticate(
                    UsernamePasswordAuthenticationToken.unauthenticated(request.email(), request.password())
            );
        } catch (AuthenticationException exception) {
            loginThrottleService.recordFailure(request.email(), remoteAddress);
            authenticationAuditService.recordLoginFailure(request.email());
            throw invalidCredentials();
        }
        loginThrottleService.recordSuccess(request.email(), remoteAddress);
        authenticationAuditService.recordLoginSucceeded(
                ((IdentityPrincipal) authentication.getPrincipal()).getUserId());

        if (servletRequest.getSession(false) != null) {
            servletRequest.changeSessionId();
        }

        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(authentication);
        SecurityContextHolder.setContext(context);
        securityContextRepository.saveContext(context, servletRequest, servletResponse);

        return currentUserResponse((IdentityPrincipal) authentication.getPrincipal());
    }

    private static IdentityException invalidCredentials() {
        return new IdentityException(HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS",
                "The email or password is incorrect.");
    }

    @PostMapping("/verify-email")
    @org.springframework.web.bind.annotation.ResponseStatus(HttpStatus.NO_CONTENT)
    public void verifyEmail(@Valid @RequestBody EmailVerificationRequest request) {
        identityService.verifyEmail(request.token());
    }

    @PostMapping("/resend-verification")
    @org.springframework.web.bind.annotation.ResponseStatus(HttpStatus.ACCEPTED)
    public void resendVerification(@Valid @RequestBody ResendVerificationRequest request,
                                   HttpServletRequest servletRequest) {
        identityService.requestEmailVerification(request.email(), servletRequest.getRemoteAddr());
    }

    @PostMapping("/logout")
    public ResponseEntity<Void> logout(
            Authentication authentication,
            HttpServletRequest request,
            HttpServletResponse response
    ) {
        if (authentication != null && authentication.getPrincipal() instanceof IdentityPrincipal principal) {
            authenticationAuditService.recordLogout(principal.getUserId());
        }
        logoutHandler.logout(request, response, authentication);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/me")
    public CurrentUserResponse currentUser(@AuthenticationPrincipal IdentityPrincipal principal) {
        return currentUserResponse(principal);
    }

    private CurrentUserResponse currentUserResponse(IdentityPrincipal principal) {
        PageResponse<CurrentUserResponse.MembershipSummary> memberships =
                membershipService.currentUserMembershipPage(principal.getUserId(), 0, 100);
        return new CurrentUserResponse(principal.getUserId(), principal.getDisplayName(), principal.getUsername(),
                memberships.content(), memberships.totalElements() > memberships.content().size());
    }

    @GetMapping("/me/memberships")
    public PageResponse<CurrentUserResponse.MembershipSummary> currentUserMemberships(
            @AuthenticationPrincipal IdentityPrincipal principal,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "50") int size) {
        return membershipService.currentUserMembershipPage(principal.getUserId(), page, size);
    }

    @GetMapping("/csrf")
    public CsrfTokenResponse csrfToken(@RequestAttribute("_csrf") CsrfToken csrfToken) {
        return new CsrfTokenResponse(csrfToken.getHeaderName(), csrfToken.getToken());
    }

}
