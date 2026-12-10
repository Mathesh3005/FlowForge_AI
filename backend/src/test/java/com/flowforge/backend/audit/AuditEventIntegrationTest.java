package com.flowforge.backend.audit;

import com.flowforge.backend.audit.service.AuditEventService;
import com.flowforge.backend.integration.AuthenticatedApiIntegrationTest;
import com.flowforge.backend.identity.dto.LoginRequest;
import com.flowforge.backend.membership.repository.MembershipRepository;
import com.flowforge.backend.tenant.dto.TenantCreateRequest;
import com.flowforge.backend.tenant.repository.TenantRepository;
import com.flowforge.backend.tenant.service.TenantService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;

import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "flowforge.identity.registration-enabled=true")
@AutoConfigureMockMvc
class AuditEventIntegrationTest extends AuthenticatedApiIntegrationTest {

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private TenantService tenantService;

    @Autowired
    private TenantRepository tenantRepository;

    @Autowired
    private MembershipRepository membershipRepository;

    @Autowired
    private AuditEventService auditEventService;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Test
    void auditReadsAreTenantScopedAndRowsCannotBeChangedOrDeleted() throws Exception {
        TestUser owner = createUser();
        UUID firstTenantId = createTenant(owner);
        UUID secondTenantId = createTenant(owner);

        MvcResult firstTenantResult = mockMvc.perform(get("/api/v1/tenants/{tenantId}/audit-events", firstTenantId)
                        .session(owner.session()))
                .andExpect(status().isOk())
                .andReturn();
        MvcResult secondTenantResult = mockMvc.perform(get("/api/v1/tenants/{tenantId}/audit-events", secondTenantId)
                        .session(owner.session()))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode firstTenantEvents = objectMapper.readTree(firstTenantResult.getResponse().getContentAsString())
                .path("content");
        JsonNode secondTenantEvents = objectMapper.readTree(secondTenantResult.getResponse().getContentAsString())
                .path("content");

        assertTrue(firstTenantEvents.size() > 0);
        assertTrue(secondTenantEvents.size() > 0);
        assertTrue(containsTenantOnly(firstTenantEvents, firstTenantId));
        assertTrue(containsTenantOnly(secondTenantEvents, secondTenantId));
        JsonNode createdEvent = findEvent(firstTenantEvents, "TENANT_CREATED");
        assertEquals(firstTenantId.toString(), createdEvent.path("targetId").asText());
        assertEquals("USER", createdEvent.path("actorType").asText());
        assertEquals(membershipRepository.findByTenantIdAndUserId(firstTenantId, userId(owner)).orElseThrow().getId().toString(),
                createdEvent.path("actorMembershipId").asText());
        UUID eventId = UUID.fromString(createdEvent.path("id").asText());
        String originalAction = jdbcTemplate.queryForObject("SELECT action FROM audit_logs WHERE id = ?", String.class,
                eventId);

        assertThrows(DataAccessException.class,
                () -> jdbcTemplate.update("UPDATE audit_logs SET action = 'TAMPERED' WHERE id = ?", eventId));
        assertThrows(DataAccessException.class,
                () -> jdbcTemplate.update("DELETE FROM audit_logs WHERE id = ?", eventId));

        assertEquals(originalAction, jdbcTemplate.queryForObject("SELECT action FROM audit_logs WHERE id = ?",
                String.class, eventId));
        TestUser employee = createUser();
        invite(owner, firstTenantId, employee);
        acceptInvitation(employee, firstTenantId, currentMembershipId(employee));
        mockMvc.perform(get("/api/v1/tenants/{tenantId}/audit-events", firstTenantId)
                        .session(employee.session()))
                .andExpect(status().isForbidden());
    }

    @Test
    void auditInsertFailureRollsBackTenantCreationAndItsEarlierAuditEvents() throws Exception {
        TestUser owner = createUser();
        TestUser differentUser = createUser();
        UUID ownerId = userId(owner);
        UUID differentUserId = userId(differentUser);
        String slug = "rollback-" + UUID.randomUUID().toString().replace("-", "");
        TransactionTemplate transaction = new TransactionTemplate(transactionManager);

        assertThrows(RuntimeException.class, () -> transaction.execute(status -> {
            var tenant = tenantService.create(ownerId, new TenantCreateRequest("Rollback tenant", slug));
            UUID membershipId = membershipRepository.findByTenantIdAndUserId(tenant.id(), ownerId)
                    .orElseThrow().getId();
            auditEventService.recordUserEvent(tenant.id(), differentUserId, membershipId, "FORGED_EVENT",
                    "TENANT", tenant.id(), Map.of());
            return tenant;
        }));

        assertFalse(tenantRepository.existsBySlug(slug));
    }

    @Test
    void authenticationOutcomesAreAuditedWithoutStoringCredentials() throws Exception {
        TestUser owner = createUser();
        UUID tenantId = createTenant(owner);
        UUID ownerId = userId(owner);

        mockMvc.perform(post("/api/v1/auth/login").with(csrf())
                        .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new LoginRequest(owner.email(), "wrong-password"))))
                .andExpect(status().isUnauthorized());
        MvcResult login = mockMvc.perform(post("/api/v1/auth/login").with(csrf())
                        .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new LoginRequest(owner.email(), PASSWORD))))
                .andExpect(status().isOk())
                .andReturn();
        mockMvc.perform(post("/api/v1/auth/logout")
                        .session((org.springframework.mock.web.MockHttpSession) login.getRequest().getSession(false))
                        .with(csrf()))
                .andExpect(status().isNoContent());

        var actions = jdbcTemplate.queryForList("SELECT action FROM audit_logs WHERE tenant_id = ?",
                String.class, tenantId);
        assertTrue(actions.contains("AUTHENTICATION_FAILED"));
        assertTrue(actions.contains("AUTHENTICATION_SUCCEEDED"));
        assertTrue(actions.contains("AUTHENTICATION_LOGGED_OUT"));
        var authenticationMetadata = jdbcTemplate.queryForList(
                "SELECT metadata::text FROM audit_logs WHERE tenant_id = ? AND action LIKE 'AUTHENTICATION_%'",
                String.class, tenantId);
        assertTrue(authenticationMetadata.stream().noneMatch(value ->
                value.contains(owner.email()) || value.contains(PASSWORD) || value.contains("wrong-password")));
        assertEquals(1, jdbcTemplate.queryForObject("SELECT count(*) FROM audit_logs WHERE tenant_id = ? " +
                "AND action = 'AUTHENTICATION_FAILED' AND actor_type = 'SYSTEM' AND actor_user_id IS NULL " +
                "AND resource_type = 'USER' AND resource_id = ?", Integer.class, tenantId, ownerId));
        assertTrue(jdbcTemplate.queryForList("SELECT actor_user_id FROM audit_logs " +
                "WHERE tenant_id = ? AND action IN ('AUTHENTICATION_SUCCEEDED', 'AUTHENTICATION_LOGGED_OUT')",
                UUID.class, tenantId)
                .stream().allMatch(ownerId::equals));
    }

    private boolean containsTenantOnly(JsonNode events, UUID tenantId) {
        for (JsonNode event : events) {
            if (!tenantId.toString().equals(event.path("tenantId").asText())) {
                return false;
            }
        }
        return true;
    }

    private JsonNode findEvent(JsonNode events, String eventType) {
        for (JsonNode event : events) {
            if (eventType.equals(event.path("eventType").asText())) {
                return event;
            }
        }
        throw new AssertionError("Expected audit event was not returned: " + eventType);
    }

    private UUID userId(TestUser user) {
        return jdbcTemplate.queryForObject("SELECT id FROM users WHERE email = ?", UUID.class, user.email());
    }
}