package com.flowforge.backend.tenant;

import com.flowforge.backend.integration.AuthenticatedApiIntegrationTest;
import com.flowforge.backend.membership.entity.MembershipStatus;
import com.flowforge.backend.membership.entity.TenantMembership;
import com.flowforge.backend.membership.repository.MembershipRepository;
import com.flowforge.backend.membership.service.MembershipService;
import com.flowforge.backend.identity.entity.User;
import com.flowforge.backend.identity.repository.UserRepository;
import com.flowforge.backend.rbac.repository.RoleRepository;
import com.flowforge.backend.common.exception.ApiException;
import org.junit.jupiter.api.Test;
import org.hamcrest.Matchers;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.web.servlet.MvcResult;

import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "flowforge.identity.registration-enabled=true")
@AutoConfigureMockMvc
class TenantMembershipRbacIntegrationTest extends AuthenticatedApiIntegrationTest {

    @Autowired
    private MembershipRepository membershipRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private MembershipService membershipService;

    @Autowired
    private RoleRepository roleRepository;

    @Test
    void unverifiedAccountCannotBeInvitedOrAcceptAnExistingInvitation() throws Exception {
        TestUser owner = createUser();
        UUID tenantId = createTenant(owner);
        User unverifiedUser = userRepository.saveAndFlush(User.pendingVerification(
                "unverified-" + UUID.randomUUID() + "@example.com", "unused-password-hash", "Unverified User"));

        mockMvc.perform(post("/api/v1/tenants/{tenantId}/memberships/invitations", tenantId)
                        .session(owner.session()).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new com.flowforge.backend.membership.dto.InviteMembershipRequest(unverifiedUser.getEmail()))))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("USER_NOT_FOUND"));

        TenantMembership preexistingInvitation = membershipRepository.saveAndFlush(
                new TenantMembership(tenantId, unverifiedUser.getId(), MembershipStatus.INVITED));
        ApiException exception = assertThrows(ApiException.class,
                () -> membershipService.accept(unverifiedUser.getId(), tenantId, preexistingInvitation.getId()));
        assertEquals(org.springframework.http.HttpStatus.FORBIDDEN, exception.getStatus());
        assertEquals("EMAIL_NOT_VERIFIED", exception.getCode());
        assertEquals(MembershipStatus.INVITED,
                membershipRepository.findById(preexistingInvitation.getId()).orElseThrow().getStatus());
    }

    @Test
    void createsUpdatesListsAndProtectsTenantOwnershipAndLifecycle() throws Exception {
        TestUser owner = createUser();
        UUID tenantId = createTenant(owner);

        mockMvc.perform(get("/api/v1/auth/me").session(owner.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.memberships[0].tenantId").value(tenantId.toString()))
                .andExpect(jsonPath("$.memberships[0].roles", Matchers.hasItem("TENANT_ADMIN")))
                .andExpect(jsonPath("$.memberships[0].permissions", Matchers.hasItem("EMPLOYEE_READ")));

        mockMvc.perform(get("/api/v1/tenants").session(owner.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].id").value(tenantId.toString()));
        mockMvc.perform(put("/api/v1/tenants/{tenantId}", tenantId)
                        .session(owner.session())
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Updated Tenant","slug":"updated-tenant"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Updated Tenant"));

        TestUser otherUser = createUser();
        mockMvc.perform(get("/api/v1/tenants/{tenantId}", tenantId).session(otherUser.session()))
                .andExpect(status().isNotFound());

        mockMvc.perform(post("/api/v1/tenants/{tenantId}/suspend", tenantId)
                        .session(owner.session()).with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SUSPENDED"));
        mockMvc.perform(post("/api/v1/tenants/{tenantId}/activate", tenantId)
                        .session(owner.session()).with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACTIVE"));
        mockMvc.perform(post("/api/v1/tenants/{tenantId}/activate", tenantId)
                        .session(owner.session()).with(csrf()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVALID_TENANT_STATUS"));
    }

    @Test
    void invitationAcceptanceSuspensionAndRemovalPreserveMembershipHistory() throws Exception {
        TestUser owner = createUser();
        UUID tenantId = createTenant(owner);
        TestUser invitedUser = createUser();
        UUID membershipId = invite(owner, tenantId, invitedUser);

        mockMvc.perform(post("/api/v1/tenants/{tenantId}/memberships/invitations", tenantId)
                        .session(owner.session()).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new com.flowforge.backend.membership.dto.InviteMembershipRequest(invitedUser.email()))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("MEMBERSHIP_ALREADY_EXISTS"));

        TestUser unrelatedUser = createUser();
        mockMvc.perform(post("/api/v1/tenants/{tenantId}/memberships/{membershipId}/accept", tenantId, membershipId)
                        .session(unrelatedUser.session()).with(csrf()))
                .andExpect(status().isNotFound());
        acceptInvitation(invitedUser, tenantId, membershipId);

        MvcResult firstPage = mockMvc.perform(get("/api/v1/tenants/{tenantId}/memberships", tenantId)
                        .session(owner.session()).param("page", "0").param("size", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.content.length()").value(1))
                .andReturn();
        MvcResult secondPage = mockMvc.perform(get("/api/v1/tenants/{tenantId}/memberships", tenantId)
                        .session(owner.session()).param("page", "1").param("size", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.content.length()").value(1))
                .andReturn();
        org.junit.jupiter.api.Assertions.assertNotEquals(
                objectMapper.readTree(firstPage.getResponse().getContentAsString()).path("content").get(0)
                        .path("id").asString(),
                objectMapper.readTree(secondPage.getResponse().getContentAsString()).path("content").get(0)
                        .path("id").asString());

        mockMvc.perform(patch("/api/v1/tenants/{tenantId}/memberships/{membershipId}/status", tenantId, membershipId)
                        .session(owner.session()).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"SUSPENDED\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SUSPENDED"));
        mockMvc.perform(get("/api/v1/tenants/{tenantId}", tenantId).session(invitedUser.session()))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/tenants/{tenantId}/memberships/{membershipId}", tenantId, membershipId)
                        .session(invitedUser.session()))
                .andExpect(status().isNotFound());
        mockMvc.perform(delete("/api/v1/tenants/{tenantId}/memberships/{membershipId}", tenantId, membershipId)
                        .session(owner.session()).with(csrf()))
                .andExpect(status().isNoContent());
        assertEquals(MembershipStatus.REMOVED,
                membershipRepository.findById(membershipId).orElseThrow().getStatus());
    }

    @Test
    void rolePermissionsAreEvaluatedAndCannotCrossTenantOrEscalatePrivileges() throws Exception {
        TestUser administrator = createUser();
        UUID tenantId = createTenant(administrator);
        TestUser member = createUser();
        UUID membershipId = invite(administrator, tenantId, member);
        acceptInvitation(member, tenantId, membershipId);

        mockMvc.perform(get("/api/v1/tenants/{tenantId}/employees", tenantId).session(member.session()))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/tenants/{tenantId}/roles", tenantId).session(member.session()))
                .andExpect(status().isForbidden());
        MvcResult roleResult = mockMvc.perform(post("/api/v1/tenants/{tenantId}/roles", tenantId)
                        .session(administrator.session()).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"code":"REPORT_VIEWER","name":"Report viewer","permissions":["EMPLOYEE_READ"]}
                                """))
                .andExpect(status().isCreated())
                .andReturn();
        UUID roleId = UUID.fromString(objectMapper.readTree(roleResult.getResponse().getContentAsString())
                .path("id").asString());

        mockMvc.perform(put("/api/v1/tenants/{tenantId}/roles/{roleId}/permissions", tenantId, roleId)
                        .session(administrator.session()).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"permissions\":[\"EMPLOYEE_READ\"]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.permissions[0]").value("EMPLOYEE_READ"));

        mockMvc.perform(post("/api/v1/tenants/{tenantId}/roles", tenantId)
                        .session(administrator.session()).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"code":"BROKEN_ROLE","name":"Broken role","permissions":["NOT_A_PERMISSION"]}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("UNKNOWN_PERMISSION"));
        mockMvc.perform(post("/api/v1/tenants/{tenantId}/memberships/{membershipId}/roles", tenantId, membershipId)
                        .session(administrator.session()).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"roleId\":\"" + roleId + "\"}"))
                .andExpect(status().isCreated());
        mockMvc.perform(get("/api/v1/tenants/{tenantId}/employees", tenantId).session(member.session()))
                .andExpect(status().isOk());
        MvcResult tenantRoles = mockMvc.perform(get("/api/v1/tenants/{tenantId}/roles", tenantId)
                        .session(administrator.session()))
                .andExpect(status().isOk())
                .andReturn();
        org.junit.jupiter.api.Assertions.assertTrue(objectMapper.readTree(
                        tenantRoles.getResponse().getContentAsString()).toString().contains("REPORT_VIEWER"));
        org.junit.jupiter.api.Assertions.assertTrue(objectMapper.readTree(
                        tenantRoles.getResponse().getContentAsString()).toString().contains(tenantId.toString()));
        mockMvc.perform(delete("/api/v1/tenants/{tenantId}/memberships/{membershipId}/roles/{roleId}",
                        tenantId, membershipId, roleId)
                        .session(administrator.session()).with(csrf()))
                .andExpect(status().isNoContent());
        mockMvc.perform(get("/api/v1/tenants/{tenantId}/employees", tenantId).session(member.session()))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/v1/tenants/{tenantId}/roles", tenantId)
                        .session(member.session()).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"code":"PRIVILEGE_ESCALATION","name":"Privilege escalation","permissions":["ROLE_MANAGE"]}
                                """))
                .andExpect(status().isForbidden());

        TestUser secondAdministrator = createUser();
        UUID secondTenantId = createTenant(secondAdministrator);
        MvcResult foreignRoles = mockMvc.perform(get("/api/v1/tenants/{tenantId}/roles", secondTenantId)
                        .session(secondAdministrator.session()))
                .andExpect(status().isOk())
                .andReturn();
        org.junit.jupiter.api.Assertions.assertTrue(objectMapper.readTree(
                        foreignRoles.getResponse().getContentAsString()).toString().contains(secondTenantId.toString()));
        org.junit.jupiter.api.Assertions.assertFalse(objectMapper.readTree(
                        foreignRoles.getResponse().getContentAsString()).toString().contains("REPORT_VIEWER"));
        UUID foreignRoleId = UUID.fromString(objectMapper.readTree(foreignRoles.getResponse().getContentAsString())
                .get(0).path("id").asString());
        mockMvc.perform(post("/api/v1/tenants/{tenantId}/memberships/{membershipId}/roles", tenantId, membershipId)
                        .session(administrator.session()).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"roleId\":\"" + foreignRoleId + "\"}"))
                .andExpect(status().isNotFound());
    }

    @Test
    void concurrentAdministratorSuspensionsCannotRemoveEveryActiveAdministrator() throws Exception {
        TestUser firstAdministrator = createUser();
        UUID tenantId = createTenant(firstAdministrator);
        TestUser secondAdministrator = createUser();
        UUID secondMembershipId = invite(firstAdministrator, tenantId, secondAdministrator);
        acceptInvitation(secondAdministrator, tenantId, secondMembershipId);
        UUID firstMembershipId = currentMembershipId(firstAdministrator);
        UUID firstAdministratorId = userRepository.findByEmail(firstAdministrator.email()).orElseThrow().getId();
        UUID secondAdministratorId = userRepository.findByEmail(secondAdministrator.email()).orElseThrow().getId();
        UUID tenantAdminRoleId = roleRepository.findByTenantIdAndCode(tenantId, "TENANT_ADMIN").orElseThrow().getId();

        mockMvc.perform(post("/api/v1/tenants/{tenantId}/memberships/{membershipId}/roles",
                        tenantId, secondMembershipId)
                        .session(firstAdministrator.session()).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"roleId\":\"" + tenantAdminRoleId + "\"}"))
                .andExpect(status().isCreated());

        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            Future<Boolean> firstSuspension = executor.submit(() -> suspendAfterBarrier(
                    ready, start, firstAdministratorId, tenantId, secondMembershipId));
            Future<Boolean> secondSuspension = executor.submit(() -> suspendAfterBarrier(
                    ready, start, secondAdministratorId, tenantId, firstMembershipId));
            assertTrue(ready.await(10, TimeUnit.SECONDS));
            start.countDown();

            int successfulSuspensions = (firstSuspension.get(20, TimeUnit.SECONDS) ? 1 : 0)
                    + (secondSuspension.get(20, TimeUnit.SECONDS) ? 1 : 0);
            assertEquals(1, successfulSuspensions);
            long activeAdministrators = java.util.stream.Stream.of(firstMembershipId, secondMembershipId)
                    .map(membershipId -> membershipRepository.findById(membershipId).orElseThrow())
                    .filter(membership -> membership.getStatus() == MembershipStatus.ACTIVE)
                    .count();
            assertEquals(1, activeAdministrators);
        } finally {
            executor.shutdownNow();
        }
    }

    private boolean suspendAfterBarrier(CountDownLatch ready, CountDownLatch start, UUID actorUserId,
                                        UUID tenantId, UUID targetMembershipId) throws InterruptedException {
        ready.countDown();
        if (!start.await(10, TimeUnit.SECONDS)) {
            throw new IllegalStateException("Concurrent membership test did not start.");
        }
        try {
            membershipService.updateStatus(actorUserId, tenantId, targetMembershipId, MembershipStatus.SUSPENDED);
            return true;
        } catch (ApiException | AccessDeniedException expected) {
            return false;
        }
    }
}
