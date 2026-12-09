package com.flowforge.backend.integration;

import com.flowforge.backend.identity.dto.RegistrationRequest;
import com.flowforge.backend.tenant.dto.TenantCreateRequest;
import com.flowforge.backend.membership.dto.InviteMembershipRequest;
import com.flowforge.backend.identity.dto.LoginRequest;
import com.flowforge.backend.identity.entity.User;
import com.flowforge.backend.identity.repository.UserRepository;
import com.flowforge.backend.identity.entity.UserStatus;
import com.flowforge.backend.membership.entity.MembershipStatus;
import com.flowforge.backend.tenant.entity.TenantStatus;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.UUID;
import java.time.Instant;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

public abstract class AuthenticatedApiIntegrationTest extends PostgresIntegrationTest {

    protected static final String PASSWORD = "correct-horse-battery";

    @Autowired
    protected MockMvc mockMvc;

    @Autowired
    protected ObjectMapper objectMapper;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    protected TestUser createUser() throws Exception {
        String email = "module-" + UUID.randomUUID() + "@example.com";
        User user = new User(email, passwordEncoder.encode(PASSWORD), "Module User");
        user.verifyEmail(Instant.now());
        userRepository.saveAndFlush(user);
        MvcResult login = mockMvc.perform(post("/api/v1/auth/login")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new LoginRequest(email, PASSWORD))))
                .andExpect(status().isOk())
                .andReturn();
        return new TestUser(email, (MockHttpSession) login.getRequest().getSession(false));
    }

    protected UUID createTenant(TestUser owner) throws Exception {
        String slug = "tenant-" + UUID.randomUUID().toString().replace("-", "");
        MvcResult result = mockMvc.perform(post("/api/v1/tenants")
                        .session(owner.session())
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new TenantCreateRequest("Example Tenant", slug))))
                .andExpect(status().isCreated())
                .andReturn();
        return UUID.fromString(objectMapper.readTree(result.getResponse().getContentAsString()).path("id").asText());
    }

    protected UUID invite(TestUser administrator, UUID tenantId, TestUser invitedUser) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/tenants/{tenantId}/memberships/invitations", tenantId)
                        .session(administrator.session())
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new InviteMembershipRequest(invitedUser.email()))))
                .andExpect(status().isCreated())
                .andReturn();
        return UUID.fromString(objectMapper.readTree(result.getResponse().getContentAsString()).path("id").asText());
    }

    protected void acceptInvitation(TestUser invitedUser, UUID tenantId, UUID membershipId) throws Exception {
        mockMvc.perform(post("/api/v1/tenants/{tenantId}/memberships/{membershipId}/accept", tenantId, membershipId)
                        .session(invitedUser.session())
                        .with(csrf()))
                .andExpect(status().isOk());
    }

    protected UUID currentMembershipId(TestUser user) throws Exception {
        MvcResult result = mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .get("/api/v1/auth/me").session(user.session()))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode memberships = objectMapper.readTree(result.getResponse().getContentAsString()).path("memberships");
        return UUID.fromString(memberships.get(0).path("membershipId").asText());
    }

    protected record TestUser(String email, MockHttpSession session) {
    }
}
