package com.flowforge.backend.identity.service;

import com.flowforge.backend.identity.entity.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

@Service
public class IdentityUserDetailsService implements UserDetailsService {

    private final IdentityService identityService;

    public IdentityUserDetailsService(IdentityService identityService) {
        this.identityService = identityService;
    }

    @Override
    public UserDetails loadUserByUsername(String email) throws UsernameNotFoundException {
        try {
            User user = identityService.findByEmail(email)
                    .orElseThrow(() -> new UsernameNotFoundException("Invalid credentials."));
            return new IdentityPrincipal(user);
        } catch (IllegalArgumentException exception) {
            throw new UsernameNotFoundException("Invalid credentials.", exception);
        }
    }
}
