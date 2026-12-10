package com.flowforge.backend.workflow;

import com.flowforge.backend.common.tenant.TenantAccessService;
import com.flowforge.backend.audit.service.AuditEventService;
import com.flowforge.backend.rbac.service.RbacService;
import com.flowforge.backend.workflow.entity.WorkflowDefinition;
import com.flowforge.backend.workflow.repository.WorkflowDefinitionRepository;
import com.flowforge.backend.workflow.repository.WorkflowVersionRepository;
import com.flowforge.backend.workflow.service.WorkflowDefinitionService;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;

import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class WorkflowDefinitionQueryCountTest {

    @Test
    void listingLoadsLatestVersionsWithOneBatchQueryPerPage() {
        WorkflowDefinitionRepository workflowRepository = mock(WorkflowDefinitionRepository.class);
        WorkflowVersionRepository versionRepository = mock(WorkflowVersionRepository.class);
        WorkflowDefinitionService service = new WorkflowDefinitionService(workflowRepository, versionRepository,
                mock(TenantAccessService.class), mock(RbacService.class), mock(AuditEventService.class));
        UUID actorId = UUID.randomUUID();
        UUID tenantId = UUID.randomUUID();
        List<WorkflowDefinition> definitions = IntStream.range(0, 3)
                .mapToObj(index -> definition(tenantId, UUID.randomUUID()))
                .toList();
        when(workflowRepository.search(eq(tenantId), isNull(), eq(""), any(Pageable.class)))
                .thenReturn(new PageImpl<>(definitions));
        when(versionRepository.findLatestVersionNumbers(eq(tenantId), anyCollection())).thenReturn(List.of());

        service.list(actorId, tenantId, null, null, 0, 20, "updatedAt", "desc");

        verify(versionRepository, times(1)).findLatestVersionNumbers(eq(tenantId), anyCollection());
        verify(versionRepository, never())
                .findFirstByTenantIdAndWorkflowDefinitionIdOrderByVersionNumberDesc(any(UUID.class), any(UUID.class));
    }

    private static WorkflowDefinition definition(UUID tenantId, UUID workflowId) {
        WorkflowDefinition definition = mock(WorkflowDefinition.class);
        when(definition.getId()).thenReturn(workflowId);
        when(definition.getTenantId()).thenReturn(tenantId);
        return definition;
    }
}