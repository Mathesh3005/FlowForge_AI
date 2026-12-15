import { useQuery, useQueryClient } from "@tanstack/react-query";
import { Link, useParams, useSearchParams } from "react-router-dom";
import { useAuth } from "../app/auth-context";
import { useSessionMutation } from "../app/session-mutation";
import { WorkflowGraphEditor } from "../components/workflows/WorkflowGraphEditor";
import { ErrorState, LoadingState } from "../components/ui";
import {
  getWorkflow,
  getWorkflowVersion,
  publishWorkflowVersion,
  updateWorkflowVersionDefinition,
  validateWorkflowVersion,
  workflowQueryKeys,
  type WorkflowDefinitionUpdateRequest,
} from "../lib/workflow-api";
import { getWorkflowErrorMessage } from "../lib/workflow-errors";

export function WorkflowCanvasPage() {
  const { workflowId, versionId } = useParams();
  const { currentUser } = useAuth();
  const [searchParams] = useSearchParams();
  const queryClient = useQueryClient();
  const activeMemberships = (currentUser?.memberships ?? []).filter(
    (membership) => membership.status === "ACTIVE",
  );
  const requestedTenantId = searchParams.get("tenantId");
  const membership =
    requestedTenantId === null
      ? activeMemberships[0]
      : activeMemberships.find(
          (candidate) => candidate.tenantId === requestedTenantId,
        );
  const tenantSelectionInvalid =
    requestedTenantId !== null && membership === undefined;
  const tenantId = membership?.tenantId;
  const permissions = membership?.permissions ?? [];
  const canRead = permissions.includes("WORKFLOW_READ");
  const canUpdate = permissions.includes("WORKFLOW_UPDATE");
  const canPublish = permissions.includes("WORKFLOW_PUBLISH");

  const workflowQuery = useQuery({
    queryKey:
      tenantId && workflowId
        ? workflowQueryKeys.detail(tenantId, workflowId)
        : ["workflows", "designer-workflow-unavailable"],
    queryFn: () => {
      if (!tenantId || !workflowId) {
        throw new Error("The workflow could not be identified.");
      }
      return getWorkflow(tenantId, workflowId);
    },
    enabled: Boolean(
      tenantId && workflowId && canRead && !tenantSelectionInvalid,
    ),
    retry: false,
  });

  const versionQuery = useQuery({
    queryKey:
      tenantId && workflowId && versionId
        ? workflowQueryKeys.version(tenantId, workflowId, versionId)
        : ["workflows", "designer-version-unavailable"],
    queryFn: () => {
      if (!tenantId || !workflowId || !versionId) {
        throw new Error("The workflow version could not be identified.");
      }
      return getWorkflowVersion(tenantId, workflowId, versionId);
    },
    enabled: Boolean(
      tenantId && workflowId && versionId && canRead && !tenantSelectionInvalid,
    ),
    retry: false,
  });

  const invalidateDesignerQueries = async () => {
    if (!tenantId || !workflowId) return;
    await queryClient.invalidateQueries({
      queryKey: workflowQueryKeys.tenant(tenantId),
    });
    await queryClient.invalidateQueries({
      queryKey: workflowQueryKeys.detail(tenantId, workflowId),
    });
  };

  const saveMutation = useSessionMutation({
    mutationFn: (definition: WorkflowDefinitionUpdateRequest) => {
      if (!tenantId || !workflowId || !versionId) {
        throw new Error("The workflow version could not be identified.");
      }
      return updateWorkflowVersionDefinition(
        tenantId,
        workflowId,
        versionId,
        definition,
      );
    },
    onSuccess: async (updated) => {
      if (tenantId && workflowId && versionId) {
        queryClient.setQueryData(
          workflowQueryKeys.version(tenantId, workflowId, versionId),
          updated,
        );
      }
      await invalidateDesignerQueries();
    },
  });

  const publishMutation = useSessionMutation({
    mutationFn: () => {
      if (!tenantId || !workflowId || !versionId) {
        throw new Error("The workflow version could not be identified.");
      }
      return publishWorkflowVersion(tenantId, workflowId, versionId);
    },
    onSuccess: async (updated) => {
      if (tenantId && workflowId && versionId) {
        queryClient.setQueryData(
          workflowQueryKeys.version(tenantId, workflowId, versionId),
          updated,
        );
      }
      await invalidateDesignerQueries();
    },
  });

  const workflowHref = `/workflows/${encodeURIComponent(
    workflowId ?? "",
  )}?${new URLSearchParams(tenantId ? { tenantId } : {})}`;

  if (!membership || tenantSelectionInvalid) {
    return (
      <section className="space-y-4">
        <ErrorState
          description="Select an active workspace membership to open this workflow designer."
          title="Workspace unavailable"
        />
        <div className="text-center">
          <Link
            className="text-sm font-medium text-brand-700 hover:text-accent-primary"
            to="/workflows"
          >
            View workflows
          </Link>
        </div>
      </section>
    );
  }

  if (!canRead) {
    return (
      <section className="space-y-4">
        <ErrorState
          description="Your current workspace membership does not have permission to view this workflow."
          title="Access denied"
        />
        <div className="text-center">
          <Link
            className="text-sm font-medium text-brand-700 hover:text-accent-primary"
            to={`/workflows?${new URLSearchParams({
              tenantId: membership.tenantId,
            })}`}
          >
            Back to workflows
          </Link>
        </div>
      </section>
    );
  }

  if (workflowQuery.isPending || versionQuery.isPending) {
    return <LoadingState label="Loading workflow draft…" />;
  }

  if (workflowQuery.isError) {
    return (
      <ErrorState
        description={getWorkflowErrorMessage(
          workflowQuery.error,
          "Workflow details could not be loaded.",
        )}
        onRetry={() => void workflowQuery.refetch()}
        title="Workflow unavailable"
      />
    );
  }

  if (versionQuery.isError) {
    return (
      <ErrorState
        description={getWorkflowErrorMessage(
          versionQuery.error,
          "The workflow version could not be loaded.",
        )}
        onRetry={() => void versionQuery.refetch()}
        title="Draft unavailable"
      />
    );
  }

  const workflow = workflowQuery.data;
  const version = versionQuery.data;
  if (!workflow || !version) {
    return (
      <ErrorState
        description="The workflow response was incomplete. Try loading it again."
        onRetry={() => {
          void workflowQuery.refetch();
          void versionQuery.refetch();
        }}
        title="Workflow unavailable"
      />
    );
  }

  if (version.workflowId !== workflow.id) {
    return (
      <ErrorState
        description="The selected version does not belong to this workflow."
        title="Workflow version mismatch"
      />
    );
  }

  const isDraft = version.status === "DRAFT";
  const isArchived = workflow.status === "ARCHIVED";
  const canEdit = canUpdate && isDraft && !isArchived;
  const canPublishVersion = canPublish && isDraft && !isArchived;
  const editRestriction = isArchived
    ? "This workflow is archived, so its draft definitions are read-only."
    : "This membership does not include WORKFLOW_UPDATE access. The draft is read-only.";

  return (
    <div>
      <WorkflowGraphEditor
        canEdit={canEdit}
        canPublish={canPublishVersion}
        editRestriction={editRestriction}
        isSaving={saveMutation.isPending}
        onPublish={async () => {
          await publishMutation.mutateAsync();
        }}
        onSave={async (definition) => {
          await saveMutation.mutateAsync(definition);
        }}
        onValidate={() => {
          if (!tenantId || !workflowId || !versionId) {
            throw new Error("The workflow version could not be identified.");
          }
          return validateWorkflowVersion(tenantId, workflowId, versionId);
        }}
        version={version}
        workflowHref={workflowHref}
        workflowName={workflow.name}
      />
    </div>
  );
}
