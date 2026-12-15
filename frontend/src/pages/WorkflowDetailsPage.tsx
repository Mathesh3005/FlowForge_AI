import { useQuery, useQueryClient } from "@tanstack/react-query";
import { ArrowLeft, CalendarDays, Workflow } from "lucide-react";
import { useEffect, useState } from "react";
import {
  Link,
  useNavigate,
  useParams,
  useSearchParams,
} from "react-router-dom";
import { useAuth } from "../app/auth-context";
import { useSessionMutation } from "../app/session-mutation";
import { WorkflowDefinitionEditorDialog } from "../components/workflows/WorkflowDefinitionEditorDialog";
import { WorkflowAiGenerationDialog } from "../components/workflows/WorkflowAiGenerationDialog";
import { WorkflowAiAssistant } from "../components/workflows/WorkflowAiAssistant";
import { WorkflowOptimizationPanel } from "../components/workflows/WorkflowOptimizationPanel";
import { WorkflowMetadataDialog } from "../components/workflows/WorkflowMetadataDialog";
import {
  Badge,
  Button,
  Dialog,
  EmptyState,
  ErrorState,
  Select,
  Table,
  type TableColumn,
} from "../components/ui";
import {
  activateWorkflow,
  createWorkflowVersion,
  generateWorkflowDraft,
  getTenantRoleCodes,
  getWorkflow,
  getWorkflowVersion,
  publishWorkflowVersion,
  retireWorkflowVersion,
  updateWorkflow,
  updateWorkflowVersionDefinition,
  validateWorkflowVersion,
  workflowQueryKeys,
  type WorkflowMetadataRequest,
  type WorkflowAiGenerationRequest,
  type WorkflowStatus,
  type WorkflowVersionSummary,
} from "../lib/workflow-api";
import { getWorkflowErrorMessage } from "../lib/workflow-errors";

const workflowPermissions = {
  read: "WORKFLOW_READ",
  update: "WORKFLOW_UPDATE",
  publish: "WORKFLOW_PUBLISH",
} as const;

type ConfirmationAction =
  | { kind: "publish"; versionId: string; versionNumber: number }
  | { kind: "retire"; versionId: string; versionNumber: number }
  | { kind: "activate" };

function workflowStatusTone(status: WorkflowStatus) {
  if (status === "PUBLISHED") return "green";
  if (status === "DRAFT") return "amber";
  return "neutral";
}

function versionStatusTone(status: WorkflowVersionSummary["status"]) {
  if (status === "PUBLISHED") return "green";
  if (status === "DRAFT") return "amber";
  return "neutral";
}

function formatDate(value: string | null) {
  if (!value) return "—";
  const date = new Date(value);
  if (Number.isNaN(date.getTime())) return "Time unavailable";
  return new Intl.DateTimeFormat(undefined, {
    dateStyle: "medium",
    timeStyle: "short",
  }).format(date);
}

function listHref(tenantId: string) {
  return `/workflows?${new URLSearchParams({ tenantId }).toString()}`;
}

function DetailSkeleton() {
  return (
    <div
      aria-label="Loading workflow details"
      className="h-80 animate-pulse rounded-panel border border-border-subtle bg-surface"
      role="status"
    />
  );
}

function MutationError({ error, fallback }: { error: unknown; fallback: string }) {
  return (
    <p className="text-sm text-red-700" role="alert">
      {getWorkflowErrorMessage(error, fallback)}
    </p>
  );
}

function versionQueryKey(
  tenantId: string,
  workflowId: string,
  versionId: string,
) {
  return workflowQueryKeys.version(tenantId, workflowId, versionId);
}

export function WorkflowDetailsPage() {
  const { workflowId } = useParams();
  const { currentUser } = useAuth();
  const queryClient = useQueryClient();
  const navigate = useNavigate();
  const [searchParams, setSearchParams] = useSearchParams();
  const activeMemberships = (currentUser?.memberships ?? []).filter(
    (membership) => membership.status === "ACTIVE",
  );
  const requestedTenantId = searchParams.get("tenantId");
  const selectedMembership =
    requestedTenantId === null
      ? activeMemberships[0]
      : activeMemberships.find(
          (membership) => membership.tenantId === requestedTenantId,
        );
  const tenantSelectionInvalid =
    requestedTenantId !== null && !selectedMembership;
  const tenantId = selectedMembership?.tenantId;
  const permissions = selectedMembership?.permissions ?? [];
  const canRead = permissions.includes(workflowPermissions.read);
  const canReadAnalytics = permissions.includes("WORKFLOW_RUN_READ");
  const canUpdate = permissions.includes(workflowPermissions.update);
  const canPublish = permissions.includes(workflowPermissions.publish);

  const [selectedVersionId, setSelectedVersionId] = useState<string | null>(
    null,
  );
  const [metadataDialogOpen, setMetadataDialogOpen] = useState(false);
  const [definitionEditorOpen, setDefinitionEditorOpen] = useState(false);
  const [aiGenerationDialogOpen, setAiGenerationDialogOpen] = useState(false);
  const [confirmationAction, setConfirmationAction] =
    useState<ConfirmationAction | null>(null);
  const [validationResult, setValidationResult] = useState<{
    versionId: string;
    result: Awaited<ReturnType<typeof validateWorkflowVersion>>;
  } | null>(null);
  const [actionError, setActionError] = useState<unknown>();

  const workflowQuery = useQuery({
    queryKey:
      tenantId && workflowId
        ? workflowQueryKeys.detail(tenantId, workflowId)
        : ["workflows", "detail-unavailable"],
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
  const workflow = workflowQuery.data;

  useEffect(() => {
    if (!workflow) return;
    if (!workflow.versions.some((version) => version.id === selectedVersionId)) {
      setSelectedVersionId(
        workflow.versions.find(
          (version) => version.id === workflow.currentPublishedVersionId,
        )?.id ??
          workflow.versions[0]?.id ??
          null,
      );
    }
  }, [selectedVersionId, workflow]);

  useEffect(() => {
    setSelectedVersionId(null);
    setValidationResult(null);
  }, [tenantId, workflowId]);

  const selectedVersionSummary = workflow?.versions.find(
    (version) => version.id === selectedVersionId,
  );
  const currentPublishedVersion = workflow?.versions.find(
    (version) => version.id === workflow.currentPublishedVersionId,
  );
  const versionQuery = useQuery({
    queryKey:
      tenantId && workflowId && selectedVersionId
        ? versionQueryKey(tenantId, workflowId, selectedVersionId)
        : ["workflows", "version-unavailable"],
    queryFn: () => {
      if (!tenantId || !workflowId || !selectedVersionId) {
        throw new Error("Select a workflow version to continue.");
      }
      return getWorkflowVersion(tenantId, workflowId, selectedVersionId);
    },
    enabled: Boolean(
      tenantId &&
        workflowId &&
        selectedVersionId &&
        selectedVersionSummary &&
        canRead,
    ),
    retry: false,
  });
  const approvalRolesQuery = useQuery({
    queryKey:
      tenantId
        ? workflowQueryKeys.roleCatalog(tenantId)
        : ["tenant-roles", "unavailable"],
    queryFn: () => {
      if (!tenantId) {
        throw new Error("The tenant could not be identified.");
      }
      return getTenantRoleCodes(tenantId);
    },
    enabled: Boolean(
      tenantId && canUpdate && aiGenerationDialogOpen && !tenantSelectionInvalid,
    ),
    retry: false,
  });

  const invalidateWorkflow = async (
    targetTenantId: string,
    targetWorkflowId: string,
  ) => {
    await queryClient.invalidateQueries({
      queryKey: workflowQueryKeys.tenant(targetTenantId),
    });
    await queryClient.invalidateQueries({
      queryKey: workflowQueryKeys.detail(targetTenantId, targetWorkflowId),
    });
  };

  const updateMetadataMutation = useSessionMutation({
    mutationFn: ({
      targetTenantId,
      targetWorkflowId,
      request,
    }: {
      targetTenantId: string;
      targetWorkflowId: string;
      request: WorkflowMetadataRequest;
    }) => updateWorkflow(targetTenantId, targetWorkflowId, request),
    onSuccess: async (_updated, variables) => {
      await invalidateWorkflow(
        variables.targetTenantId,
        variables.targetWorkflowId,
      );
      setMetadataDialogOpen(false);
    },
  });

  const createVersionMutation = useSessionMutation({
    mutationFn: ({
      targetTenantId,
      targetWorkflowId,
      sourceVersionId,
    }: {
      targetTenantId: string;
      targetWorkflowId: string;
      sourceVersionId?: string;
    }) =>
      createWorkflowVersion(
        targetTenantId,
        targetWorkflowId,
        sourceVersionId,
      ),
    onSuccess: async (created, variables) => {
      setSelectedVersionId(created.id);
      setValidationResult(null);
      await invalidateWorkflow(
        variables.targetTenantId,
        variables.targetWorkflowId,
      );
    },
  });

  const generateDraftMutation = useSessionMutation({
    mutationFn: ({
      targetTenantId,
      targetWorkflowId,
      request,
    }: {
      targetTenantId: string;
      targetWorkflowId: string;
      request: WorkflowAiGenerationRequest;
    }) => generateWorkflowDraft(targetTenantId, targetWorkflowId, request),
    onSuccess: async (created, variables) => {
      await invalidateWorkflow(
        variables.targetTenantId,
        variables.targetWorkflowId,
      );
      setAiGenerationDialogOpen(false);
      const query = new URLSearchParams({ tenantId: variables.targetTenantId });
      navigate(
        `/workflows/${encodeURIComponent(created.workflowId)}/versions/${encodeURIComponent(created.id)}/designer?${query.toString()}`,
      );
    },
  });

  const updateDefinitionMutation = useSessionMutation({
    mutationFn: ({
      targetTenantId,
      targetWorkflowId,
      versionId,
      request,
    }: {
      targetTenantId: string;
      targetWorkflowId: string;
      versionId: string;
      request: Parameters<typeof updateWorkflowVersionDefinition>[3];
    }) =>
      updateWorkflowVersionDefinition(
        targetTenantId,
        targetWorkflowId,
        versionId,
        request,
      ),
    onSuccess: async (updated, variables) => {
      queryClient.setQueryData(
        versionQueryKey(
          variables.targetTenantId,
          variables.targetWorkflowId,
          variables.versionId,
        ),
        updated,
      );
      setValidationResult(null);
      await invalidateWorkflow(
        variables.targetTenantId,
        variables.targetWorkflowId,
      );
      setDefinitionEditorOpen(false);
    },
  });

  const publishMutation = useSessionMutation({
    mutationFn: ({
      targetTenantId,
      targetWorkflowId,
      versionId,
    }: {
      targetTenantId: string;
      targetWorkflowId: string;
      versionId: string;
    }) => publishWorkflowVersion(targetTenantId, targetWorkflowId, versionId),
    onSuccess: async (updated, variables) => {
      queryClient.setQueryData(
        versionQueryKey(
          variables.targetTenantId,
          variables.targetWorkflowId,
          variables.versionId,
        ),
        updated,
      );
      await invalidateWorkflow(
        variables.targetTenantId,
        variables.targetWorkflowId,
      );
    },
  });

  const retireMutation = useSessionMutation({
    mutationFn: ({
      targetTenantId,
      targetWorkflowId,
      versionId,
    }: {
      targetTenantId: string;
      targetWorkflowId: string;
      versionId: string;
    }) => retireWorkflowVersion(targetTenantId, targetWorkflowId, versionId),
    onSuccess: async (updated, variables) => {
      queryClient.setQueryData(
        versionQueryKey(
          variables.targetTenantId,
          variables.targetWorkflowId,
          variables.versionId,
        ),
        updated,
      );
      await invalidateWorkflow(
        variables.targetTenantId,
        variables.targetWorkflowId,
      );
    },
  });

  const activateMutation = useSessionMutation({
    mutationFn: ({
      targetTenantId,
      targetWorkflowId,
    }: {
      targetTenantId: string;
      targetWorkflowId: string;
    }) => activateWorkflow(targetTenantId, targetWorkflowId),
    onSuccess: async (_updated, variables) => {
      await invalidateWorkflow(
        variables.targetTenantId,
        variables.targetWorkflowId,
      );
    },
  });

  const isActionPending =
    createVersionMutation.isPending ||
    updateDefinitionMutation.isPending ||
    publishMutation.isPending ||
    retireMutation.isPending ||
    activateMutation.isPending;

  async function confirmLifecycleAction() {
    if (!tenantId || !workflowId || !confirmationAction) return;
    setActionError(undefined);
    try {
      if (confirmationAction.kind === "publish") {
        const validation = await validateWorkflowVersion(
          tenantId,
          workflowId,
          confirmationAction.versionId,
        );
        setValidationResult({
          versionId: confirmationAction.versionId,
          result: validation,
        });
        if (!validation.valid) {
          setConfirmationAction(null);
          return;
        }
        await publishMutation.mutateAsync({
          targetTenantId: tenantId,
          targetWorkflowId: workflowId,
          versionId: confirmationAction.versionId,
        });
      } else if (confirmationAction.kind === "retire") {
        await retireMutation.mutateAsync({
          targetTenantId: tenantId,
          targetWorkflowId: workflowId,
          versionId: confirmationAction.versionId,
        });
      } else {
        await activateMutation.mutateAsync({
          targetTenantId: tenantId,
          targetWorkflowId: workflowId,
        });
      }
      setConfirmationAction(null);
    } catch (error) {
      setActionError(error);
      setConfirmationAction(null);
    }
  }

  function handleTenantChange(nextTenantId: string) {
    const nextParams = new URLSearchParams(searchParams);
    nextParams.set("tenantId", nextTenantId);
    setSearchParams(nextParams, { replace: true });
    setSelectedVersionId(null);
  }

  const versionColumns: TableColumn<WorkflowVersionSummary>[] = [
    {
      key: "version",
      header: "Version",
      render: (version) => (
        <div className="flex items-center gap-2">
          <span className="font-medium text-text-primary">
            Version {version.versionNumber}
          </span>
          {version.id === workflow?.currentPublishedVersionId && (
            <Badge tone="blue">Current</Badge>
          )}
        </div>
      ),
    },
    {
      key: "status",
      header: "Status",
      render: (version) => (
        <Badge tone={versionStatusTone(version.status)}>{version.status}</Badge>
      ),
    },
    {
      key: "trigger",
      header: "Trigger",
      render: (version) => (
        <span className="text-text-secondary">{version.triggerType}</span>
      ),
    },
    {
      key: "created",
      header: "Created",
      render: (version) => (
        <time className="whitespace-nowrap text-text-muted">
          {formatDate(version.createdAt)}
        </time>
      ),
    },
    {
      key: "published",
      header: "Published",
      render: (version) => (
        <time className="whitespace-nowrap text-text-muted">
          {formatDate(version.publishedAt)}
        </time>
      ),
    },
    {
      key: "actions",
      header: "",
      render: (version) => (
        <Button
          aria-current={selectedVersionId === version.id ? "true" : undefined}
          onClick={() => {
            setSelectedVersionId(version.id);
            setValidationResult(null);
            setActionError(undefined);
          }}
          size="sm"
          variant="secondary"
        >
          {selectedVersionId === version.id ? "Selected" : "View version"}
        </Button>
      ),
    },
  ];

  if (activeMemberships.length === 0) {
    return (
      <EmptyState
        description="Your account does not currently have an active workspace membership."
        title="No active workspace"
      />
    );
  }

  if (tenantSelectionInvalid || !tenantId || !workflowId) {
    return (
      <EmptyState
        description="Choose a workspace where you have an active membership and open a workflow from its list."
        title="Workflow unavailable"
      />
    );
  }

  return (
    <section className="space-y-6">
      <div className="flex flex-col gap-4 sm:flex-row sm:items-center sm:justify-between">
        <Link
          className="inline-flex min-h-9 w-fit items-center gap-2 rounded-control px-2 text-sm font-medium text-brand-700 transition-colors hover:bg-surface-hover focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-brand-500"
          to={listHref(tenantId)}
        >
          <ArrowLeft aria-hidden="true" size={16} />
          Back to workflows
        </Link>
        {activeMemberships.length > 1 && (
          <div className="w-full sm:max-w-xs">
            <Select
              label="Workspace"
              onChange={(event) => handleTenantChange(event.target.value)}
              options={activeMemberships.map((membership) => ({
                label: membership.tenantName,
                value: membership.tenantId,
              }))}
              value={tenantId}
            />
          </div>
        )}
      </div>

      {!canRead ? (
        <div
          className="rounded-control border border-amber-200 bg-amber-50 px-4 py-3 text-sm text-amber-900"
          role="note"
        >
          This membership does not include {workflowPermissions.read} access.
        </div>
      ) : workflowQuery.isPending ? (
        <DetailSkeleton />
      ) : workflowQuery.isError ? (
        <ErrorState
          description={getWorkflowErrorMessage(
            workflowQuery.error,
            "Workflow details could not be loaded. Try again.",
          )}
          onRetry={() => void workflowQuery.refetch()}
          title="Workflow unavailable"
        />
      ) : workflow ? (
        <>
          <header className="rounded-shell border border-border-subtle bg-surface p-5 shadow-card sm:p-7">
            <div className="flex flex-col gap-6 xl:flex-row xl:items-start xl:justify-between">
              <div className="min-w-0 flex-1">
                <div className="mb-3 flex items-center gap-2 text-sm font-medium text-accent-secondary">
                  <Workflow aria-hidden="true" size={16} />
                  <span>Workflow overview</span>
                </div>
                <div className="flex flex-wrap items-center gap-3">
                  <h1 className="break-words text-2xl font-semibold tracking-tight text-text-primary sm:text-3xl">
                    {workflow.name}
                  </h1>
                  <Badge tone={workflowStatusTone(workflow.status)}>
                    {workflow.status}
                  </Badge>
                </div>
                <p className="mt-2 max-w-3xl text-sm leading-6 text-text-secondary">
                  {workflow.description || "No description provided."}
                </p>
                <dl className="mt-6 grid grid-cols-2 gap-4 border-t border-border-subtle pt-5 text-sm sm:grid-cols-4">
                  <div className="space-y-1">
                    <dt className="text-xs font-medium uppercase tracking-wide text-text-muted">
                      Latest version
                    </dt>
                    <dd className="font-semibold tabular-nums text-text-primary">
                      v{workflow.latestVersionNumber}
                    </dd>
                  </div>
                  <div className="space-y-1">
                    <dt className="text-xs font-medium uppercase tracking-wide text-text-muted">
                      Current published
                    </dt>
                    <dd className="font-semibold tabular-nums text-text-primary">
                      {currentPublishedVersion
                        ? `v${currentPublishedVersion.versionNumber}`
                        : "None"}
                    </dd>
                  </div>
                  <div className="space-y-1">
                    <dt className="text-xs font-medium uppercase tracking-wide text-text-muted">
                      Created
                    </dt>
                    <dd className="font-medium text-text-primary">
                      <CalendarDays
                        aria-hidden="true"
                        className="mr-1 inline-block text-text-muted"
                        size={14}
                      />
                      {formatDate(workflow.createdAt)}
                    </dd>
                  </div>
                  <div className="space-y-1">
                    <dt className="text-xs font-medium uppercase tracking-wide text-text-muted">
                      Last updated
                    </dt>
                    <dd className="font-medium text-text-primary">
                      {formatDate(workflow.updatedAt)}
                    </dd>
                  </div>
                </dl>
              </div>
              <div className="flex flex-wrap gap-2 xl:max-w-sm xl:justify-end">
                {canUpdate && workflow.status !== "ARCHIVED" && (
                  <>
                    <Button
                      onClick={() => setAiGenerationDialogOpen(true)}
                      variant="secondary"
                    >
                      Generate draft with AI
                    </Button>
                    <Button
                      onClick={() => setMetadataDialogOpen(true)}
                      variant="secondary"
                    >
                      Edit details
                    </Button>
                    <Button
                      disabled={createVersionMutation.isPending}
                      onClick={() =>
                        createVersionMutation.mutate({
                          targetTenantId: tenantId,
                          targetWorkflowId: workflowId,
                          sourceVersionId:
                            workflow.versions[0]?.id ?? undefined,
                        })
                      }
                      variant="secondary"
                    >
                      Create draft
                    </Button>
                  </>
                )}
                {canUpdate &&
                  workflow.status === "ARCHIVED" &&
                  workflow.currentPublishedVersionId && (
                    <Button
                      disabled={activateMutation.isPending}
                      onClick={() => setConfirmationAction({ kind: "activate" })}
                      variant="secondary"
                    >
                      Activate workflow
                    </Button>
                  )}
              </div>
            </div>
            {workflow.status === "ARCHIVED" && (
              <p
                className="mt-5 rounded-control border border-amber-200 bg-amber-50 px-4 py-3 text-sm text-amber-900"
                role="note"
              >
                Archived workflows cannot be edited or receive new versions.
                {workflow.currentPublishedVersionId
                  ? " Activate this workflow to resume management."
                  : " No current published version is available to activate it."}
              </p>
            )}
            {createVersionMutation.isError && (
              <div className="mt-4">
                <MutationError
                  error={createVersionMutation.error}
                  fallback="A draft version could not be created."
                />
              </div>
            )}
          </header>

          <section
            aria-labelledby="workflow-versions-title"
            className="space-y-4 rounded-panel border border-border-subtle bg-surface p-5 shadow-card sm:p-6"
          >
            <div className="flex flex-col gap-1 sm:flex-row sm:items-end sm:justify-between">
              <h3
                className="text-base font-semibold text-text-primary"
                id="workflow-versions-title"
              >
                Version history
              </h3>
              <p className="text-sm text-text-secondary">
                Version definitions are editable only while they are drafts.
              </p>
            </div>
            {workflow.versions.length === 0 ? (
              <EmptyState
                description="Create a draft version to begin defining this workflow."
                title="No versions available"
              />
            ) : (
              <Table
                columns={versionColumns}
                emptyDescription="No versions are available."
                emptyTitle="No versions"
                rowKey={(version) => version.id}
                rows={workflow.versions}
              />
            )}
          </section>

          {selectedVersionSummary && (
            <section
              aria-labelledby="selected-version-title"
              className="space-y-4 rounded-panel border border-border-subtle bg-surface p-5 shadow-card sm:p-6"
            >
              <div className="flex flex-col gap-3 sm:flex-row sm:items-start sm:justify-between">
                <div>
                  <div className="flex flex-wrap items-center gap-2">
                    <h3
                      className="text-base font-semibold text-text-primary"
                      id="selected-version-title"
                    >
                      Version {selectedVersionSummary.versionNumber}
                    </h3>
                    <Badge
                      tone={versionStatusTone(selectedVersionSummary.status)}
                    >
                      {selectedVersionSummary.status}
                    </Badge>
                  </div>
                  <p className="mt-1 text-sm text-text-secondary">
                    {selectedVersionSummary.triggerType} trigger · Created{" "}
                    {formatDate(selectedVersionSummary.createdAt)}
                    {selectedVersionSummary.publishedAt
                      ? ` · Published ${formatDate(selectedVersionSummary.publishedAt)}`
                      : ""}
                  </p>
                </div>
                <div className="flex flex-wrap gap-2">
                  {selectedVersionSummary.status === "DRAFT" &&
                    canRead &&
                    workflow.status !== "ARCHIVED" && (
                      <Button
                        disabled={versionQuery.isPending}
                        onClick={() =>
                          navigate(
                            `/workflows/${encodeURIComponent(
                              workflow.id,
                            )}/versions/${encodeURIComponent(
                              selectedVersionSummary.id,
                            )}/designer?${new URLSearchParams(
                              tenantId ? { tenantId } : {},
                            )}`,
                          )
                        }
                      >
                        Open visual designer
                      </Button>
                    )}
                  {selectedVersionSummary.status === "DRAFT" &&
                    canUpdate &&
                    workflow.status !== "ARCHIVED" && (
                      <Button
                        disabled={versionQuery.isPending}
                        onClick={() => setDefinitionEditorOpen(true)}
                        variant="secondary"
                      >
                        Edit draft definition
                      </Button>
                    )}
                  {selectedVersionSummary.status === "DRAFT" &&
                    canPublish &&
                    workflow.status !== "ARCHIVED" && (
                      <Button
                        onClick={() =>
                          setConfirmationAction({
                            kind: "publish",
                            versionId: selectedVersionSummary.id,
                            versionNumber: selectedVersionSummary.versionNumber,
                          })
                        }
                      >
                        Publish version
                      </Button>
                    )}
                  {selectedVersionSummary.status === "PUBLISHED" &&
                    canPublish && (
                      <Button
                        onClick={() =>
                          setConfirmationAction({
                            kind: "retire",
                            versionId: selectedVersionSummary.id,
                            versionNumber: selectedVersionSummary.versionNumber,
                          })
                        }
                        variant="danger"
                      >
                        Retire version
                      </Button>
                    )}
                </div>
              </div>

              {selectedVersionSummary.status !== "DRAFT" && (
                <p
                  className="rounded-control bg-slate-50 px-4 py-3 text-sm text-slate-600"
                  role="note"
                >
                  {selectedVersionSummary.status === "PUBLISHED"
                    ? "Published versions are immutable."
                    : "Retired versions are immutable."}
                </p>
              )}
              {selectedVersionSummary.status === "DRAFT" && !canUpdate && (
                <p
                  className="rounded-control bg-slate-50 px-4 py-3 text-sm text-slate-600"
                  role="note"
                >
                  This membership does not include {workflowPermissions.update}{" "}
                  access, so the draft definition is read-only.
                </p>
              )}
              {selectedVersionSummary.status === "DRAFT" &&
                !canPublish &&
                workflow.status !== "ARCHIVED" && (
                  <p
                    className="rounded-control bg-slate-50 px-4 py-3 text-sm text-slate-600"
                    role="note"
                  >
                    This membership does not include {workflowPermissions.publish}{" "}
                    access, so publishing is unavailable.
                  </p>
                )}

              {actionError !== undefined && (
                <MutationError
                  error={actionError}
                  fallback="The workflow lifecycle action could not be completed."
                />
              )}
              {validationResult?.versionId === selectedVersionSummary.id && (
                validationResult.result.valid ? (
                  <p
                    className="rounded-control border border-emerald-200 bg-emerald-50 px-4 py-3 text-sm text-emerald-800"
                    role="status"
                  >
                    Backend validation passed.
                  </p>
                ) : (
                  <div
                    className="rounded-control border border-amber-200 bg-amber-50 px-4 py-3 text-sm text-amber-900"
                    role="alert"
                  >
                    <p className="font-medium">
                      Resolve the following validation issues before publishing:
                    </p>
                    <ul className="mt-2 list-disc space-y-1 pl-5">
                      {validationResult.result.issues.map((issue, index) => (
                        <li key={`${issue.code}-${issue.path}-${index}`}>
                          <span className="font-medium">{issue.path}:</span>{" "}
                          {issue.message}
                        </li>
                      ))}
                    </ul>
                  </div>
                )
              )}
              {versionQuery.isPending ? (
                <div
                  aria-label="Loading version definition"
                  className="h-40 animate-pulse rounded-control bg-slate-100"
                  role="status"
                />
              ) : versionQuery.isError ? (
                <ErrorState
                  description={getWorkflowErrorMessage(
                    versionQuery.error,
                    "Version details could not be loaded. Try again.",
                  )}
                  onRetry={() => void versionQuery.refetch()}
                  title="Version unavailable"
                />
              ) : versionQuery.data ? (
                <div className="grid grid-cols-1 gap-4 sm:grid-cols-2">
                  <div className="rounded-control border border-slate-200 p-4">
                    <p className="text-sm font-medium text-slate-700">
                      Input schema
                    </p>
                    <pre className="mt-2 max-h-56 overflow-auto text-xs text-slate-600">
                      {JSON.stringify(versionQuery.data.inputSchema, null, 2)}
                    </pre>
                  </div>
                  <div className="rounded-control border border-slate-200 p-4">
                    <p className="text-sm font-medium text-slate-700">
                      Definition
                    </p>
                    <p className="mt-2 text-sm text-slate-600">
                      {versionQuery.data.steps.length} steps ·{" "}
                      {versionQuery.data.transitions.length} transitions
                    </p>
                    <details className="mt-3">
                      <summary className="cursor-pointer text-sm font-medium text-brand-700">
                        View steps and transitions
                      </summary>
                      <pre className="mt-2 max-h-56 overflow-auto text-xs text-slate-600">
                        {JSON.stringify(
                          {
                            steps: versionQuery.data.steps,
                            transitions: versionQuery.data.transitions,
                          },
                          null,
                          2,
                        )}
                      </pre>
                    </details>
                  </div>
                </div>
              ) : null}
              {tenantId && workflow && (
                <WorkflowAiAssistant
                  tenantId={tenantId}
                  key={`${workflow.id}-${selectedVersionSummary.id}`}
                  versionId={selectedVersionSummary.id}
                  versionNumber={selectedVersionSummary.versionNumber}
                  workflowId={workflow.id}
                  workflowName={workflow.name}
                />
              )}
            </section>
          )}
          {tenantId && workflow ? (
            <WorkflowOptimizationPanel
              canReadAnalytics={canReadAnalytics}
              tenantId={tenantId}
              versions={workflow.versions}
              workflowId={workflow.id}
            />
          ) : null}
        </>
      ) : null}

      {workflow && (
        <WorkflowMetadataDialog
          initialDescription={workflow.description}
          initialName={workflow.name}
          isSubmitting={updateMetadataMutation.isPending}
          mode="edit"
          onClose={() => setMetadataDialogOpen(false)}
          onSubmit={async (request) => {
            await updateMetadataMutation.mutateAsync({
              targetTenantId: tenantId,
              targetWorkflowId: workflow.id,
              request,
            });
          }}
          open={metadataDialogOpen}
        />
      )}
      <WorkflowAiGenerationDialog
        error={
          generateDraftMutation.isError
            ? getWorkflowErrorMessage(
                generateDraftMutation.error,
                "AI draft generation failed. Please try again.",
              )
            : undefined
        }
        isSubmitting={generateDraftMutation.isPending}
        roleCatalogLoading={approvalRolesQuery.isLoading}
        roleCatalogUnavailable={approvalRolesQuery.isError}
        onClose={() => {
          setAiGenerationDialogOpen(false);
          generateDraftMutation.reset();
        }}
        onSubmit={async (request) => {
          if (!tenantId || !workflow) return;
          await generateDraftMutation.mutateAsync({
            targetTenantId: tenantId,
            targetWorkflowId: workflow.id,
            request,
          });
        }}
        open={aiGenerationDialogOpen}
        roleCodes={approvalRolesQuery.data ?? []}
      />
      {versionQuery.data && (
        <WorkflowDefinitionEditorDialog
          isSubmitting={updateDefinitionMutation.isPending}
          onClose={() => setDefinitionEditorOpen(false)}
          onSave={async (request) => {
            await updateDefinitionMutation.mutateAsync({
              targetTenantId: tenantId,
              targetWorkflowId: workflowId,
              versionId: versionQuery.data.id,
              request,
            });
          }}
          open={definitionEditorOpen}
          version={versionQuery.data}
        />
      )}
      <ConfirmationDialog
        action={confirmationAction}
        isPending={isActionPending}
        onCancel={() => setConfirmationAction(null)}
        onConfirm={() => void confirmLifecycleAction()}
      />
    </section>
  );
}

function ConfirmationDialog({
  action,
  isPending,
  onCancel,
  onConfirm,
}: {
  action: ConfirmationAction | null;
  isPending: boolean;
  onCancel: () => void;
  onConfirm: () => void;
}) {
  const title =
    action?.kind === "publish"
      ? `Publish version ${action.versionNumber}?`
      : action?.kind === "retire"
        ? `Retire version ${action.versionNumber}?`
        : "Activate this workflow?";
  const description =
    action?.kind === "publish"
      ? "The backend will validate the draft before publishing. Published versions are immutable."
      : action?.kind === "retire"
        ? "The version will become RETIRED and immutable. If it is current, it will no longer be the current published version."
        : "Activation is available only when this workflow has a published version.";

  return (
    <Dialog
      description={description}
      onClose={onCancel}
      open={action !== null}
      title={title}
    >
      {action && (
        <>
          <div
            className={`mb-5 rounded-control border px-4 py-3 text-sm ${
              action.kind === "retire"
                ? "border-red-200 bg-red-50 text-red-800"
                : "border-border-subtle bg-surface-raised text-text-secondary"
            }`}
            role="note"
          >
            <p className="font-semibold text-text-primary">
              {action.kind === "publish"
                ? `Version ${action.versionNumber} will be published`
                : action.kind === "retire"
                  ? `Version ${action.versionNumber} will be retired`
                  : "Workflow will be activated"}
            </p>
            <p className="mt-1">
              {action.kind === "publish"
                ? "The draft must pass backend validation and becomes immutable after publishing."
                : action.kind === "retire"
                  ? "The version becomes immutable. If it is current, it will no longer be the current published version."
                  : "Activation is supported only when a published version is available."}
            </p>
          </div>
          <div className="flex justify-end gap-3">
            <Button
              disabled={isPending}
              onClick={onCancel}
              variant="secondary"
            >
              Cancel
            </Button>
            <Button
              disabled={isPending}
              onClick={onConfirm}
              variant={action.kind === "retire" ? "danger" : "primary"}
            >
              {isPending
                ? "Working…"
                : action.kind === "publish"
                  ? "Validate and publish"
                  : action.kind === "retire"
                    ? "Retire version"
                    : "Activate workflow"}
            </Button>
          </div>
        </>
      )}
    </Dialog>
  );
}
