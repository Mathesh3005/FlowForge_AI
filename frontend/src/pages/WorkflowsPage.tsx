import { useQuery, useQueryClient } from "@tanstack/react-query";
import { useState, type FormEvent } from "react";
import { Link, useNavigate, useSearchParams } from "react-router-dom";
import { useAuth } from "../app/auth-context";
import { useSessionMutation } from "../app/session-mutation";
import { WorkflowMetadataDialog } from "../components/workflows/WorkflowMetadataDialog";
import {
  Badge,
  Button,
  EmptyState,
  ErrorState,
  Input,
  Select,
  Table,
  type TableColumn,
} from "../components/ui";
import { getWorkflowErrorMessage } from "../lib/workflow-errors";
import {
  createWorkflow,
  listWorkflows,
  workflowQueryKeys,
  type SortDirection,
  type WorkflowListParams,
  type WorkflowStatus,
  type WorkflowSummary,
} from "../lib/workflow-api";

const workflowPermissions = {
  read: "WORKFLOW_READ",
  create: "WORKFLOW_CREATE",
} as const;

const statusOptions: { label: string; value: WorkflowStatus }[] = [
  { label: "Draft", value: "DRAFT" },
  { label: "Published", value: "PUBLISHED" },
  { label: "Archived", value: "ARCHIVED" },
];

const sortOptions: {
  label: string;
  value: string;
  sort: WorkflowListParams["sort"];
  direction: SortDirection;
}[] = [
  {
    label: "Recently updated",
    value: "updatedAt:desc",
    sort: "updatedAt",
    direction: "desc",
  },
  {
    label: "Oldest updated",
    value: "updatedAt:asc",
    sort: "updatedAt",
    direction: "asc",
  },
  { label: "Name A–Z", value: "name:asc", sort: "name", direction: "asc" },
  { label: "Name Z–A", value: "name:desc", sort: "name", direction: "desc" },
  {
    label: "Newest created",
    value: "createdAt:desc",
    sort: "createdAt",
    direction: "desc",
  },
  {
    label: "Oldest created",
    value: "createdAt:asc",
    sort: "createdAt",
    direction: "asc",
  },
  {
    label: "Status A–Z",
    value: "status:asc",
    sort: "status",
    direction: "asc",
  },
  {
    label: "Status Z–A",
    value: "status:desc",
    sort: "status",
    direction: "desc",
  },
];

function statusTone(status: WorkflowStatus) {
  if (status === "PUBLISHED") return "green";
  if (status === "DRAFT") return "amber";
  return "neutral";
}

function formatDate(value: string) {
  const date = new Date(value);
  if (Number.isNaN(date.getTime())) return "Time unavailable";
  return new Intl.DateTimeFormat(undefined, {
    dateStyle: "medium",
    timeStyle: "short",
  }).format(date);
}

function detailHref(workflowId: string, tenantId: string) {
  const query = new URLSearchParams({ tenantId });
  return `/workflows/${encodeURIComponent(workflowId)}?${query.toString()}`;
}

export function WorkflowsPage() {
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
  const canCreate = permissions.includes(workflowPermissions.create);

  const [searchText, setSearchText] = useState("");
  const [appliedSearch, setAppliedSearch] = useState("");
  const [status, setStatus] = useState<WorkflowStatus | "">("");
  const [sortValue, setSortValue] = useState("updatedAt:desc");
  const [page, setPage] = useState(0);
  const [createDialogOpen, setCreateDialogOpen] = useState(false);
  const selectedSort = sortOptions.find(
    (option) => option.value === sortValue,
  ) ?? sortOptions[0];
  const sort = selectedSort.sort;
  const direction = selectedSort.direction;

  const listParams: WorkflowListParams = {
    page,
    size: 20,
    sort,
    direction,
    ...(appliedSearch ? { search: appliedSearch } : {}),
    ...(status ? { status } : {}),
  };
  const workflowQuery = useQuery({
    queryKey: tenantId
      ? workflowQueryKeys.list(tenantId, listParams)
      : ["workflows", "unavailable"],
    queryFn: () => {
      if (!tenantId) throw new Error("An active workspace is required.");
      return listWorkflows(tenantId, listParams);
    },
    enabled: Boolean(tenantId && canRead && !tenantSelectionInvalid),
    retry: false,
  });

  const createMutation = useSessionMutation({
    mutationFn: ({
      targetTenantId,
      request,
    }: {
      targetTenantId: string;
      request: Parameters<typeof createWorkflow>[1];
    }) => createWorkflow(targetTenantId, request),
    onSuccess: async (created, variables) => {
      await queryClient.invalidateQueries({
        queryKey: workflowQueryKeys.tenant(variables.targetTenantId),
      });
      setCreateDialogOpen(false);
      navigate(detailHref(created.id, variables.targetTenantId));
    },
  });

  function handleSearch(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setAppliedSearch(searchText.trim());
    setPage(0);
  }

  function handleTenantChange(nextTenantId: string) {
    const nextParams = new URLSearchParams(searchParams);
    nextParams.set("tenantId", nextTenantId);
    setSearchParams(nextParams, { replace: true });
    setPage(0);
  }

  const columns: TableColumn<WorkflowSummary>[] = [
    {
      key: "name",
      header: "Workflow",
      render: (workflow) => (
        <div className="min-w-48">
          <Link
            className="font-medium text-slate-900 hover:text-brand-700"
            to={tenantId ? detailHref(workflow.id, tenantId) : "/workflows"}
          >
            {workflow.name}
          </Link>
          <p className="mt-1 max-w-md truncate text-xs text-slate-500">
            {workflow.description || "No description"}
          </p>
        </div>
      ),
    },
    {
      key: "status",
      header: "Status",
      render: (workflow) => (
        <Badge tone={statusTone(workflow.status)}>{workflow.status}</Badge>
      ),
    },
    {
      key: "version",
      header: "Latest version",
      render: (workflow) => (
        <span className="tabular-nums text-slate-600">
          v{workflow.latestVersionNumber}
        </span>
      ),
    },
    {
      key: "created",
      header: "Created",
      render: (workflow) => (
        <time
          className="whitespace-nowrap text-slate-500"
          dateTime={workflow.createdAt}
        >
          {formatDate(workflow.createdAt)}
        </time>
      ),
    },
    {
      key: "updated",
      header: "Last updated",
      render: (workflow) => (
        <time
          className="whitespace-nowrap text-slate-500"
          dateTime={workflow.updatedAt}
        >
          {formatDate(workflow.updatedAt)}
        </time>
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

  return (
    <section className="space-y-6">
      <header className="flex flex-col gap-4 lg:flex-row lg:items-end lg:justify-between">
        <div>
          <p className="text-sm text-slate-500">
            Browse and manage workflows available to your workspace.
          </p>
        </div>
        <div className="flex flex-col gap-3 sm:flex-row sm:items-end">
          {activeMemberships.length > 1 && (
            <div className="w-full sm:w-64">
              <Select
                label="Workspace"
                onChange={(event) => handleTenantChange(event.target.value)}
                options={activeMemberships.map((membership) => ({
                  label: membership.tenantName,
                  value: membership.tenantId,
                }))}
                placeholder="Select a workspace"
                value={tenantId ?? ""}
              />
            </div>
          )}
          {activeMemberships.length === 1 && (
            <div className="rounded-control border border-slate-200 bg-white px-4 py-2.5">
              <p className="text-[11px] font-medium uppercase tracking-wide text-slate-500">
                Workspace
              </p>
              <p className="mt-0.5 text-sm font-medium text-slate-900">
                {activeMemberships[0].tenantName}
              </p>
            </div>
          )}
          {canCreate && tenantId && (
            <Button onClick={() => setCreateDialogOpen(true)}>
              Create workflow
            </Button>
          )}
        </div>
      </header>

      {tenantSelectionInvalid ? (
        <EmptyState
          description="Choose a workspace where you have an active membership."
          title="Workspace unavailable"
        />
      ) : !tenantId ? (
        <EmptyState
          description="Choose an active workspace to browse workflows."
          title="Select a workspace"
        />
      ) : !canRead ? (
        <div
          className="rounded-control border border-amber-200 bg-amber-50 px-4 py-3 text-sm text-amber-900"
          role="note"
        >
          This membership does not include {workflowPermissions.read} access.
        </div>
      ) : (
        <>
          <form
            className="grid grid-cols-1 gap-3 rounded-panel border border-slate-200 bg-white p-4 shadow-card sm:grid-cols-2 xl:grid-cols-[minmax(16rem,1fr)_12rem_14rem_auto]"
            onSubmit={handleSearch}
          >
            <Input
              label="Search workflows"
              maxLength={100}
              onChange={(event) => setSearchText(event.target.value)}
              placeholder="Search by name or description"
              value={searchText}
            />
            <Select
              label="Status"
              onChange={(event) => {
                const nextStatus = statusOptions.find(
                  (option) => option.value === event.target.value,
                )?.value;
                setStatus(nextStatus ?? "");
                setPage(0);
              }}
              options={statusOptions}
              placeholder="All statuses"
              value={status}
            />
            <Select
              label="Sort by"
              onChange={(event) => {
                setSortValue(event.target.value);
                setPage(0);
              }}
              options={sortOptions}
              value={sortValue}
            />
            <div className="flex items-end gap-2">
              <Button className="w-full sm:w-auto" type="submit">
                Search
              </Button>
              {(appliedSearch || status) && (
                <Button
                  className="w-full sm:w-auto"
                  onClick={() => {
                    setSearchText("");
                    setAppliedSearch("");
                    setStatus("");
                    setPage(0);
                  }}
                  type="button"
                  variant="secondary"
                >
                  Clear
                </Button>
              )}
            </div>
          </form>

          {workflowQuery.isPending ? (
            <div
              aria-label="Loading workflows"
              className="h-56 animate-pulse rounded-panel border border-slate-200 bg-white"
              role="status"
            />
          ) : workflowQuery.isError ? (
            <ErrorState
              description={getWorkflowErrorMessage(
                workflowQuery.error,
                "Workflows could not be loaded. Try again.",
              )}
              onRetry={() => void workflowQuery.refetch()}
              title="Workflows unavailable"
            />
          ) : workflowQuery.data?.content.length === 0 ? (
            <div className="rounded-panel border border-slate-200 bg-white">
              <EmptyState
                description={
                  appliedSearch || status
                    ? "Try changing the search text or status filter."
                    : "Create a workflow to begin building an automation."
                }
                title={
                  appliedSearch || status
                    ? "No matching workflows"
                    : "No workflows yet"
                }
              />
            </div>
          ) : (
            <div className="space-y-4">
              <Table
                columns={columns}
                rowKey={(workflow) => workflow.id}
                rows={workflowQuery.data?.content ?? []}
              />
              <div className="flex flex-col gap-3 rounded-panel border border-slate-200 bg-white px-4 py-3 text-sm sm:flex-row sm:items-center sm:justify-between">
                <p className="text-slate-500">
                  {workflowQuery.data?.totalElements ?? 0} workflows
                </p>
                <div className="flex items-center justify-between gap-3 sm:justify-end">
                  <p aria-live="polite" className="text-slate-600">
                    Page{" "}
                    {workflowQuery.data?.totalPages
                      ? page + 1
                      : 0}{" "}
                    of {workflowQuery.data?.totalPages ?? 0}
                  </p>
                  <Button
                    disabled={page === 0 || workflowQuery.isFetching}
                    onClick={() => setPage((current) => current - 1)}
                    size="sm"
                    variant="secondary"
                  >
                    Previous
                  </Button>
                  <Button
                    disabled={
                      workflowQuery.data === undefined ||
                      page + 1 >= workflowQuery.data.totalPages ||
                      workflowQuery.isFetching
                    }
                    onClick={() => setPage((current) => current + 1)}
                    size="sm"
                    variant="secondary"
                  >
                    Next
                  </Button>
                </div>
              </div>
            </div>
          )}
        </>
      )}

      <WorkflowMetadataDialog
        isSubmitting={createMutation.isPending}
        mode="create"
        onClose={() => setCreateDialogOpen(false)}
        onSubmit={async ({ name, description }) => {
          if (!tenantId) throw new Error("An active workspace is required.");
          await createMutation.mutateAsync({
            targetTenantId: tenantId,
            request: { name, description, triggerType: "MANUAL" },
          });
        }}
        open={createDialogOpen}
      />
    </section>
  );
}
