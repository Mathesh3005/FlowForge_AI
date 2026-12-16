import { useQueries, useQuery, useQueryClient } from "@tanstack/react-query";
import { useState, type FormEvent } from "react";
import { useSearchParams } from "react-router-dom";
import { useAuth } from "../app/auth-context";
import { useSessionMutation } from "../app/session-mutation";
import {
  Badge,
  Button,
  Dialog,
  EmptyState,
  ErrorState,
  Input,
  Select,
} from "../components/ui";
import {
  createEmployee,
  employeeQueryKeys,
  listEmployees,
  updateEmployee,
  updateEmployeeStatus,
  type EmployeeCreateRequest,
  type EmployeeRecord,
  type EmployeeSortField,
  type EmploymentStatus,
  type EmployeeUpdateRequest,
  type EmployeeListParams,
  type SortDirection,
} from "../lib/employee-api";
import { getApiErrorResponse } from "../lib/api-errors";
import {
  getEmployeeErrorMessage,
  getEmployeeFieldError,
} from "../lib/employee-errors";
import {
  getTenantMembership,
  listTenantMemberships,
  membershipQueryKeys,
  type MembershipRecord,
} from "../lib/membership-api";

const pageSize = 20;
const membershipPageSize = 100;
const permissions = {
  read: "EMPLOYEE_READ",
  create: "EMPLOYEE_CREATE",
  update: "EMPLOYEE_UPDATE",
  statusManage: "EMPLOYEE_STATUS_MANAGE",
  membershipRead: "MEMBERSHIP_READ",
} as const;

const employmentStatuses: EmploymentStatus[] = ["ACTIVE", "INACTIVE", "ON_LEAVE"];
const sortFields: { label: string; value: EmployeeSortField }[] = [
  { label: "Employee number", value: "employeeNumber" },
  { label: "Department", value: "department" },
  { label: "Job title", value: "jobTitle" },
  { label: "Employment status", value: "employmentStatus" },
  { label: "Start date", value: "startDate" },
  { label: "Created date", value: "createdAt" },
];

interface EmployeeFilters {
  search: string;
  department: string;
  status: EmploymentStatus | "";
  sort: EmployeeSortField;
  direction: SortDirection;
}

interface EmployeeForm {
  membershipId: string;
  employeeNumber: string;
  department: string;
  jobTitle: string;
  managerEmployeeId: string;
  startDate: string;
}

interface MembershipDetails {
  displayName: string;
  email: string;
  status: string;
  roles: string[];
}

const emptyFilters: EmployeeFilters = {
  search: "",
  department: "",
  status: "",
  sort: "employeeNumber",
  direction: "asc",
};

const emptyForm: EmployeeForm = {
  membershipId: "",
  employeeNumber: "",
  department: "",
  jobTitle: "",
  managerEmployeeId: "",
  startDate: "",
};

function statusTone(
  status: EmploymentStatus | string,
): "green" | "amber" | "neutral" {
  if (status === "ACTIVE") return "green";
  if (status === "ON_LEAVE") return "amber";
  return "neutral";
}

function statusLabel(status: EmploymentStatus | string) {
  if (status === "ON_LEAVE") return "On leave";
  if (status === "ACTIVE") return "Active";
  if (status === "INACTIVE") return "Inactive";
  if (status === "INVITED") return "Invited";
  if (status === "SUSPENDED") return "Suspended";
  if (status === "REMOVED") return "Removed";
  return status.replaceAll("_", " ").toLowerCase();
}

function formatDate(value: string | null) {
  if (!value) return "—";
  const date = new Date(/^\d{4}-\d{2}-\d{2}$/.test(value) ? `${value}T00:00:00` : value);
  if (Number.isNaN(date.getTime())) return "Date unavailable";
  return new Intl.DateTimeFormat(undefined, { dateStyle: "medium" }).format(date);
}

function employeeFormFromRecord(employee: EmployeeRecord): EmployeeForm {
  return {
    membershipId: employee.membershipId,
    employeeNumber: employee.employeeNumber,
    department: employee.department ?? "",
    jobTitle: employee.jobTitle ?? "",
    managerEmployeeId: employee.managerEmployeeId ?? "",
    startDate: employee.startDate ?? "",
  };
}

function EmployeesSkeleton() {
  return (
    <section aria-label="Loading employees" className="space-y-6" role="status">
      <span className="sr-only">Loading employees…</span>
      <div aria-hidden="true" className="h-24 animate-pulse rounded-panel border border-border-subtle bg-surface" />
      <div aria-hidden="true" className="h-32 animate-pulse rounded-panel border border-border-subtle bg-surface" />
      <div aria-hidden="true" className="h-72 animate-pulse rounded-panel border border-border-subtle bg-surface" />
    </section>
  );
}

export function EmployeesPage() {
  const { currentUser } = useAuth();
  const [searchParams, setSearchParams] = useSearchParams();
  const queryClient = useQueryClient();
  const [page, setPage] = useState(0);
  const [filters, setFilters] = useState<EmployeeFilters>(emptyFilters);
  const [appliedFilters, setAppliedFilters] = useState<EmployeeFilters>(emptyFilters);
  const [employeeDialogMode, setEmployeeDialogMode] = useState<"create" | "edit" | null>(null);
  const [editingEmployee, setEditingEmployee] = useState<EmployeeRecord | null>(null);
  const [employeeForm, setEmployeeForm] = useState<EmployeeForm>(emptyForm);
  const [statusEmployee, setStatusEmployee] = useState<EmployeeRecord | null>(null);
  const [nextStatus, setNextStatus] = useState<EmploymentStatus>("ACTIVE");
  const [announcement, setAnnouncement] = useState("");

  const activeMemberships = (currentUser?.memberships ?? []).filter(
    (membership) => membership.status === "ACTIVE",
  );
  const requestedTenantId = searchParams.get("tenantId");
  const selectedMembership =
    requestedTenantId === null
      ? activeMemberships[0]
      : activeMemberships.find((membership) => membership.tenantId === requestedTenantId);
  const tenantSelectionInvalid = requestedTenantId !== null && !selectedMembership;
  const tenantId = selectedMembership?.tenantId;
  const tenantPermissions = selectedMembership?.permissions ?? [];
  const canRead = tenantPermissions.includes(permissions.read);
  const canCreate = tenantPermissions.includes(permissions.create);
  const canUpdate = tenantPermissions.includes(permissions.update);
  const canManageStatus = tenantPermissions.includes(permissions.statusManage);
  const canReadMemberships = tenantPermissions.includes(permissions.membershipRead);

  const listParams: EmployeeListParams = {
    page,
    size: pageSize,
    search: appliedFilters.search,
    department: appliedFilters.department,
    status: appliedFilters.status || undefined,
    sort: appliedFilters.sort,
    direction: appliedFilters.direction,
  };

  const employeesQuery = useQuery({
    queryKey: tenantId
      ? employeeQueryKeys.list(tenantId, listParams)
      : ["employees", "unavailable", "list"],
    queryFn: () => {
      if (!tenantId) throw new Error("An active workspace is required.");
      return listEmployees(tenantId, listParams);
    },
    enabled: Boolean(
      tenantId && canRead && activeMemberships.length > 0 && !tenantSelectionInvalid,
    ),
    retry: false,
  });

  const membershipsQuery = useQuery({
    queryKey: tenantId
      ? membershipQueryKeys.list(tenantId, 0, membershipPageSize)
      : ["memberships", "unavailable", "list"],
    queryFn: () => {
      if (!tenantId) throw new Error("An active workspace is required.");
      return listTenantMemberships(tenantId, 0, membershipPageSize);
    },
    enabled: Boolean(tenantId && canRead && canReadMemberships && !tenantSelectionInvalid),
    retry: false,
  });

  const employees = employeesQuery.data?.content ?? [];
  const listedMembershipIds = new Set(
    (membershipsQuery.data?.content ?? []).map((membership) => membership.id),
  );
  const membershipIdsForLookup =
    canReadMemberships && membershipsQuery.isSuccess
      ? [...new Set(
          employees
            .map((employee) => employee.membershipId)
            .filter((membershipId) => !listedMembershipIds.has(membershipId)),
        )]
      : [];
  const missingMembershipQueries = useQueries({
    queries: membershipIdsForLookup.map((membershipId) => ({
      queryKey: membershipQueryKeys.detail(tenantId ?? "", membershipId),
      queryFn: () => {
        if (!tenantId) throw new Error("An active workspace is required.");
        return getTenantMembership(tenantId, membershipId);
      },
      enabled: Boolean(tenantId && canReadMemberships),
      retry: false,
    })),
  });

  const membershipDetails = new Map<string, MembershipDetails>();
  for (const membership of currentUser?.memberships ?? []) {
    if (membership.tenantId === tenantId) {
      membershipDetails.set(membership.membershipId, {
        displayName: currentUser?.displayName ?? "",
        email: currentUser?.email ?? "",
        status: membership.status,
        roles: membership.roles,
      });
    }
  }
  for (const membership of membershipsQuery.data?.content ?? []) {
    membershipDetails.set(membership.id, toMembershipDetails(membership));
  }
  missingMembershipQueries.forEach((query, index) => {
    if (query.data) {
      membershipDetails.set(membershipIdsForLookup[index], toMembershipDetails(query.data));
    }
  });
  const membershipDetailsPendingIds = new Set(
    missingMembershipQueries.flatMap((query, index) =>
      query.isPending ? [membershipIdsForLookup[index]] : [],
    ),
  );

  const createMutation = useSessionMutation({
    mutationFn: ({ tenantId: targetTenantId, request }: {
      tenantId: string;
      request: EmployeeCreateRequest;
    }) => createEmployee(targetTenantId, request),
    onSuccess: async (_employee, variables) => {
      await queryClient.invalidateQueries({
        queryKey: employeeQueryKeys.tenant(variables.tenantId),
      });
      setEmployeeDialogMode(null);
      setAnnouncement("Employee created.");
    },
  });

  const updateMutation = useSessionMutation({
    mutationFn: ({ tenantId: targetTenantId, employeeId, request }: {
      tenantId: string;
      employeeId: string;
      request: EmployeeUpdateRequest;
    }) => updateEmployee(targetTenantId, employeeId, request),
    onSuccess: async (_employee, variables) => {
      await queryClient.invalidateQueries({
        queryKey: employeeQueryKeys.tenant(variables.tenantId),
      });
      setEmployeeDialogMode(null);
      setAnnouncement("Employee details updated.");
    },
  });

  const statusMutation = useSessionMutation({
    mutationFn: ({ tenantId: targetTenantId, employeeId, status }: {
      tenantId: string;
      employeeId: string;
      status: EmploymentStatus;
    }) => updateEmployeeStatus(targetTenantId, employeeId, status),
    onSuccess: async (_employee, variables) => {
      await queryClient.invalidateQueries({
        queryKey: employeeQueryKeys.tenant(variables.tenantId),
      });
      setStatusEmployee(null);
      setAnnouncement("Employee status updated.");
    },
  });

  function handleTenantChange(nextTenantId: string) {
    const nextParams = new URLSearchParams(searchParams);
    nextParams.set("tenantId", nextTenantId);
    setSearchParams(nextParams, { replace: true });
    setPage(0);
  }

  function handleApplyFilters(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setAppliedFilters({
      ...filters,
      search: filters.search.trim(),
      department: filters.department.trim(),
    });
    setPage(0);
  }

  function handleClearFilters() {
    setFilters(emptyFilters);
    setAppliedFilters(emptyFilters);
    setPage(0);
  }

  function openCreateDialog() {
    setEditingEmployee(null);
    setEmployeeForm(emptyForm);
    createMutation.reset();
    updateMutation.reset();
    setEmployeeDialogMode("create");
  }

  function openEditDialog(employee: EmployeeRecord) {
    setEditingEmployee(employee);
    setEmployeeForm(employeeFormFromRecord(employee));
    updateMutation.reset();
    createMutation.reset();
    setEmployeeDialogMode("edit");
  }

  function openStatusDialog(employee: EmployeeRecord) {
    setStatusEmployee(employee);
    setNextStatus(employee.employmentStatus);
    statusMutation.reset();
  }

  function handleEmployeeSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!tenantId || !employeeDialogMode) return;

    if (employeeDialogMode === "create" && canCreate) {
      const request: EmployeeCreateRequest = {
        membershipId: employeeForm.membershipId.trim(),
        employeeNumber: employeeForm.employeeNumber.trim(),
        department: employeeForm.department.trim() || null,
        jobTitle: employeeForm.jobTitle.trim() || null,
        managerEmployeeId: employeeForm.managerEmployeeId.trim() || null,
        startDate: employeeForm.startDate || null,
      };
      createMutation.mutate({ tenantId, request });
    } else if (employeeDialogMode === "edit" && editingEmployee && canUpdate) {
      const request: EmployeeUpdateRequest = {
        employeeNumber: employeeForm.employeeNumber.trim(),
        department: employeeForm.department.trim() || null,
        jobTitle: employeeForm.jobTitle.trim() || null,
        managerEmployeeId: employeeForm.managerEmployeeId.trim() || null,
        startDate: employeeForm.startDate || null,
      };
      updateMutation.mutate({ tenantId, employeeId: editingEmployee.id, request });
    }
  }

  function handleStatusSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!tenantId || !statusEmployee || !canManageStatus) return;
    statusMutation.mutate({
      tenantId,
      employeeId: statusEmployee.id,
      status: nextStatus,
    });
  }

  if (activeMemberships.length === 0) {
    return (
      <EmptyState
        description="Your account does not currently have an active workspace membership."
        title="No active workspace"
      />
    );
  }

  if (tenantSelectionInvalid || !selectedMembership) {
    return (
      <ErrorState
        description="Select a workspace where you have an active membership to manage employees."
        title="Workspace unavailable"
      />
    );
  }

  if (!canRead) {
    return (
      <ErrorState
        description="Your current workspace membership does not include EMPLOYEE_READ access."
        title="Access denied"
      />
    );
  }

  if (employeesQuery.isPending) return <EmployeesSkeleton />;

  if (employeesQuery.isError) {
    const response = getApiErrorResponse(employeesQuery.error);
    return (
      <ErrorState
        description={getEmployeeErrorMessage(
          employeesQuery.error,
          "The employee directory could not be loaded. Try again.",
        )}
        onRetry={() => void employeesQuery.refetch()}
        title={response?.status === 403 ? "Access denied" : "Employee directory unavailable"}
      />
    );
  }

  const totalElements = employeesQuery.data.totalElements;
  const totalPages = employeesQuery.data.totalPages;
  const firstRecord = totalElements === 0 ? 0 : page * pageSize + 1;
  const lastRecord = Math.min((page + 1) * pageSize, totalElements);
  const employeeMutationError =
    employeeDialogMode === "create" ? createMutation.error : updateMutation.error;
  const employeeMutationPending =
    employeeDialogMode === "create" ? createMutation.isPending : updateMutation.isPending;
  const membershipListError = membershipsQuery.isError
    ? getEmployeeErrorMessage(
        membershipsQuery.error,
        "Membership names and roles could not be loaded.",
      )
    : undefined;

  return (
    <div className="mx-auto w-full max-w-7xl space-y-6">
      <div aria-live="polite" className="sr-only">{announcement}</div>
      <header className="flex flex-col gap-5 border-b border-border-subtle pb-6 sm:flex-row sm:items-end sm:justify-between">
        <div className="max-w-2xl">
          <p className="text-sm font-medium text-accent-primary">Workspace directory</p>
          <h1 className="mt-2 text-3xl font-semibold tracking-tight text-text-primary">Employees</h1>
          <p className="mt-2 text-sm leading-6 text-text-secondary">
            Manage employee records and their workspace membership context.
          </p>
          <p className="mt-2 text-sm text-text-muted">
            {selectedMembership.tenantName}
          </p>
        </div>
        <div className="flex flex-col gap-3 sm:items-end">
          {activeMemberships.length > 1 && (
            <Select
              aria-label="Workspace"
              label="Workspace"
              onChange={(event) => handleTenantChange(event.target.value)}
              options={activeMemberships.map((membership) => ({
                label: membership.tenantName,
                value: membership.tenantId,
              }))}
              value={selectedMembership.tenantId}
            />
          )}
          {canCreate && (
            <Button onClick={openCreateDialog}>
              <span aria-hidden="true">+</span>
              Add employee
            </Button>
          )}
        </div>
      </header>

      <section
        aria-label="Employee directory summary"
        className="flex flex-col gap-3 rounded-panel border border-border-subtle bg-surface p-5 shadow-card sm:flex-row sm:items-center sm:justify-between"
      >
        <div>
          <p className="text-sm font-medium text-text-secondary">Employee records</p>
          <p className="mt-1 text-2xl font-semibold tabular-nums text-text-primary">{totalElements}</p>
        </div>
        <p className="text-sm text-text-muted">
          Showing {firstRecord}–{lastRecord} of {totalElements}
        </p>
      </section>

      <form
        aria-label="Filter employees"
        className="grid gap-4 rounded-panel border border-border-subtle bg-surface p-5 shadow-card sm:grid-cols-2 xl:grid-cols-5"
        onSubmit={handleApplyFilters}
      >
        <Input
          label="Search"
          maxLength={100}
          onChange={(event) => setFilters({ ...filters, search: event.target.value })}
          placeholder="Employee number, department, or job title"
          value={filters.search}
        />
        <Input
          label="Department"
          maxLength={120}
          onChange={(event) => setFilters({ ...filters, department: event.target.value })}
          placeholder="Exact department"
          value={filters.department}
        />
        <Select
          label="Employment status"
          onChange={(event) =>
            setFilters({ ...filters, status: event.target.value as EmploymentStatus | "" })
          }
          options={[
            { label: "All statuses", value: "" },
            ...employmentStatuses.map((status) => ({
              label: statusLabel(status),
              value: status,
            })),
          ]}
          value={filters.status}
        />
        <Select
          label="Sort by"
          onChange={(event) =>
            setFilters({ ...filters, sort: event.target.value as EmployeeSortField })
          }
          options={sortFields}
          value={filters.sort}
        />
        <Select
          label="Direction"
          onChange={(event) =>
            setFilters({ ...filters, direction: event.target.value as SortDirection })
          }
          options={[
            { label: "Ascending", value: "asc" },
            { label: "Descending", value: "desc" },
          ]}
          value={filters.direction}
        />
        <div className="flex flex-wrap gap-2 sm:col-span-2 xl:col-span-5">
          <Button type="submit" variant="secondary">Apply filters</Button>
          <Button onClick={handleClearFilters} type="button" variant="ghost">Clear</Button>
        </div>
      </form>

      {membershipListError && (
        <div
          className="flex flex-col gap-3 rounded-control border border-warning-border bg-warning-surface px-4 py-3 text-sm text-warning-text sm:flex-row sm:items-center sm:justify-between"
          role="status"
        >
          <span>{membershipListError} Employee records remain available.</span>
          <Button
            className="self-start sm:self-auto"
            onClick={() => void membershipsQuery.refetch()}
            size="sm"
            variant="secondary"
          >
            Retry membership lookup
          </Button>
        </div>
      )}

      <section aria-label="Employee records" className="space-y-3">
        {employees.length === 0 ? (
          <div className="rounded-panel border border-border-subtle bg-surface">
            <EmptyState
              description={
                totalElements === 0 && !appliedFilters.search && !appliedFilters.department && !appliedFilters.status
                  ? canCreate
                    ? "Create an employee record to begin organizing your workspace directory."
                    : "No employee records are available in this workspace yet."
                  : "No employee records match these filters. Try changing or clearing the search criteria."
              }
              title={totalElements === 0 ? "No employees yet" : "No matching employees"}
            />
            {totalElements === 0 && canCreate && (
              <div className="pb-8 text-center">
                <Button onClick={openCreateDialog}>Add employee</Button>
              </div>
            )}
          </div>
        ) : (
          <>
            <div className="space-y-3 xl:hidden">
              {employees.map((employee) => {
                const membership = membershipDetails.get(employee.membershipId);
                const membershipIsLoading =
                  (canReadMemberships && membershipsQuery.isPending) ||
                  membershipDetailsPendingIds.has(employee.membershipId);
                const membershipIsUnavailable =
                  (canReadMemberships && membershipsQuery.isError) ||
                  missingMembershipQueries.some(
                    (query, index) =>
                      membershipIdsForLookup[index] === employee.membershipId && query.isError,
                  );

                return (
                  <article
                    aria-label={`Employee ${employee.employeeNumber}`}
                    className="rounded-panel border border-border-subtle bg-surface p-4 shadow-card"
                    key={employee.id}
                  >
                    <div className="flex items-start justify-between gap-3">
                      <div className="min-w-0">
                        <p className="break-words font-medium text-text-primary">
                          {membership?.displayName || `Employee ${employee.employeeNumber}`}
                        </p>
                        <p className="mt-1 break-all text-xs text-text-muted">
                          {membership?.email || "Membership email unavailable"}
                        </p>
                        <p className="mt-1 text-xs text-text-muted">
                          Employee no. {employee.employeeNumber}
                        </p>
                      </div>
                      <Badge tone={statusTone(employee.employmentStatus)}>
                        {statusLabel(employee.employmentStatus)}
                      </Badge>
                    </div>

                    <dl className="mt-4 grid grid-cols-2 gap-3 border-t border-border-subtle pt-4 text-sm">
                      <div className="min-w-0">
                        <dt className="text-xs font-medium text-text-muted">Department</dt>
                        <dd className="mt-1 break-words text-text-primary">
                          {employee.department || "—"}
                        </dd>
                      </div>
                      <div className="min-w-0">
                        <dt className="text-xs font-medium text-text-muted">Job title</dt>
                        <dd className="mt-1 break-words text-text-primary">
                          {employee.jobTitle || "—"}
                        </dd>
                      </div>
                      <div>
                        <dt className="text-xs font-medium text-text-muted">Start date</dt>
                        <dd className="mt-1 text-text-primary">{formatDate(employee.startDate)}</dd>
                      </div>
                      <div className="min-w-0">
                        <dt className="text-xs font-medium text-text-muted">Manager</dt>
                        <dd className="mt-1 break-all font-mono text-xs text-text-secondary">
                          {employee.managerEmployeeId || "—"}
                        </dd>
                      </div>
                      <div className="col-span-2 min-w-0">
                        <dt className="text-xs font-medium text-text-muted">Workspace membership</dt>
                        <dd className="mt-1 break-all font-mono text-xs text-text-secondary">
                          {employee.membershipId}
                        </dd>
                      </div>
                    </dl>

                    <div className="mt-4 border-t border-border-subtle pt-4">
                      <p className="text-xs font-medium text-text-muted">Membership access</p>
                      {membership ? (
                        <div className="mt-2 space-y-2">
                          <Badge tone={membership.status === "ACTIVE" ? "green" : "neutral"}>
                            {statusLabel(membership.status)}
                          </Badge>
                          <div className="flex flex-wrap gap-1">
                            {membership.roles.length > 0 ? (
                              membership.roles.map((role) => (
                                <Badge className="max-w-full break-all" key={role} tone="neutral">
                                  {role}
                                </Badge>
                              ))
                            ) : (
                              <span className="text-xs text-text-muted">No roles assigned</span>
                            )}
                          </div>
                        </div>
                      ) : (
                        <p className="mt-2 text-xs text-text-muted">
                          {membershipIsLoading
                            ? "Loading membership…"
                            : membershipIsUnavailable
                              ? "Membership details unavailable"
                              : canReadMemberships
                                ? "No membership details returned"
                                : "Details restricted"}
                        </p>
                      )}
                    </div>

                    {(canUpdate || canManageStatus) && (
                      <div className="mt-4 flex flex-wrap gap-2 border-t border-border-subtle pt-4">
                        {canUpdate && (
                          <Button
                            aria-label={`Edit ${employee.employeeNumber}`}
                            onClick={() => openEditDialog(employee)}
                            size="sm"
                            variant="secondary"
                          >
                            Edit
                          </Button>
                        )}
                        {canManageStatus && (
                          <Button
                            aria-label={`Change status for ${employee.employeeNumber}`}
                            onClick={() => openStatusDialog(employee)}
                            size="sm"
                            variant="ghost"
                          >
                            Status
                          </Button>
                        )}
                      </div>
                    )}
                  </article>
                );
              })}
            </div>

            <div className="hidden overflow-x-auto rounded-panel border border-border-subtle bg-surface shadow-card xl:block">
              <table className="min-w-[900px] divide-y divide-border-subtle text-left text-sm">
                <thead className="bg-surface-raised text-xs font-semibold uppercase tracking-wide text-text-muted">
                  <tr>
                    <th className="px-5 py-3" scope="col">Employee</th>
                    <th className="px-5 py-3" scope="col">Department / title</th>
                    <th className="px-5 py-3" scope="col">Membership</th>
                    <th className="px-5 py-3" scope="col">Employment</th>
                    <th className="px-5 py-3" scope="col">Start date</th>
                    <th className="px-5 py-3" scope="col">Manager</th>
                    <th className="px-5 py-3" scope="col"><span className="sr-only">Actions</span></th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-border-subtle">
                  {employees.map((employee) => {
                    const membership = membershipDetails.get(employee.membershipId);
                    const membershipIsLoading =
                      (canReadMemberships && membershipsQuery.isPending) ||
                      membershipDetailsPendingIds.has(employee.membershipId);
                    const membershipIsUnavailable =
                      (canReadMemberships && membershipsQuery.isError) ||
                      missingMembershipQueries.some(
                        (query, index) =>
                          membershipIdsForLookup[index] === employee.membershipId && query.isError,
                      );
                    return (
                      <tr
                        className="transition-colors hover:bg-surface-hover"
                        key={employee.id}
                      >
                        <td className="px-5 py-4">
                          <p className="font-medium text-text-primary">
                            {membership?.displayName || `Employee ${employee.employeeNumber}`}
                          </p>
                          <p className="mt-1 text-xs text-text-muted">
                            {membership?.email || "Membership email unavailable"}
                          </p>
                          <p className="mt-1 text-xs text-text-muted">
                            Employee no. {employee.employeeNumber}
                          </p>
                          <p className="mt-1 break-all font-mono text-[11px] text-text-muted">
                            {employee.membershipId}
                          </p>
                        </td>
                        <td className="px-5 py-4">
                          <p className="text-text-primary">{employee.department || "—"}</p>
                          <p className="mt-1 text-xs text-text-muted">{employee.jobTitle || "—"}</p>
                        </td>
                        <td className="max-w-64 px-5 py-4">
                          {membership ? (
                            <div className="space-y-2">
                              <Badge tone={membership.status === "ACTIVE" ? "green" : "neutral"}>
                                {statusLabel(membership.status)}
                              </Badge>
                              <div className="flex flex-wrap gap-1">
                                {membership.roles.length > 0 ? (
                                  membership.roles.map((role) => (
                                    <Badge className="max-w-full break-all" key={role} tone="neutral">
                                      {role}
                                    </Badge>
                                  ))
                                ) : (
                                  <span className="text-xs text-text-muted">No roles assigned</span>
                                )}
                              </div>
                            </div>
                          ) : (
                            <span className="text-xs text-text-muted">
                              {membershipIsLoading
                                ? "Loading membership…"
                                : membershipIsUnavailable
                                  ? "Membership details unavailable"
                                  : canReadMemberships
                                    ? "No membership details returned"
                                    : "Details restricted"}
                            </span>
                          )}
                        </td>
                        <td className="px-5 py-4">
                          <Badge tone={statusTone(employee.employmentStatus)}>
                            {statusLabel(employee.employmentStatus)}
                          </Badge>
                        </td>
                        <td className="whitespace-nowrap px-5 py-4 text-text-secondary">
                          {formatDate(employee.startDate)}
                        </td>
                        <td className="px-5 py-4">
                          {employee.managerEmployeeId ? (
                            <span className="break-all font-mono text-xs text-text-secondary">
                              {employee.managerEmployeeId}
                            </span>
                          ) : (
                            <span className="text-text-muted">—</span>
                          )}
                        </td>
                        <td className="px-5 py-4">
                          <div className="flex justify-end gap-2">
                            {canUpdate && (
                              <Button
                                aria-label={`Edit ${employee.employeeNumber}`}
                                onClick={() => openEditDialog(employee)}
                                size="sm"
                                variant="secondary"
                              >
                                Edit
                              </Button>
                            )}
                            {canManageStatus && (
                              <Button
                                aria-label={`Change status for ${employee.employeeNumber}`}
                                onClick={() => openStatusDialog(employee)}
                                size="sm"
                                variant="ghost"
                              >
                                Status
                              </Button>
                            )}
                            {!canUpdate && !canManageStatus && (
                              <span className="text-xs text-text-muted">No actions</span>
                            )}
                          </div>
                        </td>
                      </tr>
                    );
                  })}
                </tbody>
              </table>
            </div>

            <div className="flex flex-col gap-3 rounded-panel border border-border-subtle bg-surface px-4 py-3 sm:flex-row sm:items-center sm:justify-between">
              <p aria-live="polite" className="text-sm text-text-secondary">
                Showing {firstRecord}–{lastRecord} of {totalElements}
              </p>
              <div className="flex items-center gap-2">
                <Button
                  disabled={page === 0 || employeesQuery.isFetching}
                  onClick={() => setPage((currentPage) => Math.max(0, currentPage - 1))}
                  size="sm"
                  variant="secondary"
                >
                  Previous
                </Button>
                <span className="px-2 text-sm text-text-muted">
                  Page {page + 1} of {Math.max(totalPages, 1)}
                </span>
                <Button
                  disabled={page + 1 >= totalPages || employeesQuery.isFetching}
                  onClick={() => setPage((currentPage) => currentPage + 1)}
                  size="sm"
                  variant="secondary"
                >
                  Next
                </Button>
              </div>
            </div>
          </>
        )}
      </section>

      <Dialog
        description={
          employeeDialogMode === "create"
            ? "Create a directory record for an existing workspace membership."
            : "Update the fields supported by the employee service."
        }
        onClose={() => {
          if (!employeeMutationPending) setEmployeeDialogMode(null);
        }}
        open={employeeDialogMode !== null}
        title={employeeDialogMode === "create" ? "Add employee" : "Edit employee"}
      >
        <form className="space-y-4" onSubmit={handleEmployeeSubmit}>
          {employeeMutationError && (
            <p className="rounded-control border border-danger-border bg-danger-surface px-3 py-2 text-sm text-danger-text" role="alert">
              {getEmployeeErrorMessage(
                employeeMutationError,
                "The employee could not be saved. Review the details and try again.",
              )}
            </p>
          )}
          {employeeDialogMode === "create" && (
            <Input
              autoComplete="off"
              error={getEmployeeFieldError(employeeMutationError, "membershipId")}
              label="Workspace membership ID"
              maxLength={36}
              name="membershipId"
              onChange={(event) => setEmployeeForm({ ...employeeForm, membershipId: event.target.value })}
              placeholder="UUID of an existing membership"
              required
              value={employeeForm.membershipId}
            />
          )}
          <Input
            error={getEmployeeFieldError(employeeMutationError, "employeeNumber")}
            label="Employee number"
            maxLength={60}
            name="employeeNumber"
            onChange={(event) => setEmployeeForm({ ...employeeForm, employeeNumber: event.target.value })}
            required
            value={employeeForm.employeeNumber}
          />
          <div className="grid gap-4 sm:grid-cols-2">
            <Input
              error={getEmployeeFieldError(employeeMutationError, "department")}
              label="Department"
              maxLength={120}
              name="department"
              onChange={(event) => setEmployeeForm({ ...employeeForm, department: event.target.value })}
              value={employeeForm.department}
            />
            <Input
              error={getEmployeeFieldError(employeeMutationError, "jobTitle")}
              label="Job title"
              maxLength={120}
              name="jobTitle"
              onChange={(event) => setEmployeeForm({ ...employeeForm, jobTitle: event.target.value })}
              value={employeeForm.jobTitle}
            />
          </div>
          <Input
            error={getEmployeeFieldError(employeeMutationError, "managerEmployeeId")}
            hint="Optional employee record ID for the manager."
            label="Manager employee ID"
            maxLength={36}
            name="managerEmployeeId"
            onChange={(event) => setEmployeeForm({ ...employeeForm, managerEmployeeId: event.target.value })}
            value={employeeForm.managerEmployeeId}
          />
          <Input
            error={getEmployeeFieldError(employeeMutationError, "startDate")}
            label="Start date"
            name="startDate"
            onChange={(event) => setEmployeeForm({ ...employeeForm, startDate: event.target.value })}
            type="date"
            value={employeeForm.startDate}
          />
          <div className="flex flex-wrap justify-end gap-2 pt-2">
            <Button
              disabled={employeeMutationPending}
              onClick={() => setEmployeeDialogMode(null)}
              type="button"
              variant="ghost"
            >
              Cancel
            </Button>
            <Button disabled={employeeMutationPending} type="submit">
              {employeeMutationPending
                ? "Saving…"
                : employeeDialogMode === "create"
                  ? "Create employee"
                  : "Save changes"}
            </Button>
          </div>
        </form>
      </Dialog>

      <Dialog
        description={
          statusEmployee
            ? `Update the employment status for employee ${statusEmployee.employeeNumber}.`
            : undefined
        }
        onClose={() => {
          if (!statusMutation.isPending) setStatusEmployee(null);
        }}
        open={statusEmployee !== null}
        title="Change employment status"
      >
        <form className="space-y-4" onSubmit={handleStatusSubmit}>
          {statusMutation.error && (
            <p className="rounded-control border border-danger-border bg-danger-surface px-3 py-2 text-sm text-danger-text" role="alert">
              {getEmployeeErrorMessage(
                statusMutation.error,
                "The employment status could not be updated. Try again.",
              )}
            </p>
          )}
          <Select
            label="Employment status"
            onChange={(event) => setNextStatus(event.target.value as EmploymentStatus)}
            options={employmentStatuses.map((status) => ({
              label: statusLabel(status),
              value: status,
            }))}
            value={nextStatus}
          />
          <div className="flex flex-wrap justify-end gap-2 pt-2">
            <Button
              disabled={statusMutation.isPending}
              onClick={() => setStatusEmployee(null)}
              type="button"
              variant="ghost"
            >
              Cancel
            </Button>
            <Button
              disabled={
                statusMutation.isPending ||
                !statusEmployee ||
                nextStatus === statusEmployee.employmentStatus
              }
              type="submit"
            >
              {statusMutation.isPending ? "Updating…" : "Update status"}
            </Button>
          </div>
        </form>
      </Dialog>
    </div>
  );
}

function toMembershipDetails(membership: MembershipRecord): MembershipDetails {
  return {
    displayName: membership.displayName,
    email: membership.email,
    status: membership.status,
    roles: membership.roles,
  };
}
