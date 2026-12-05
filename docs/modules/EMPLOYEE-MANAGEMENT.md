# Employee Management

**Status: VERIFIED** for implemented directory operations; formal security review remains `IN_PROGRESS`.

## Architecture and persistence

Implemented by `employee/controller/EmployeeController`, create/update/status/response DTOs, `Employee`/`EmploymentStatus`, tenant-scoped `EmployeeRepository`, and transactional `EmployeeService`. Uses V3 `employees` and V2 `tenant_memberships`; shared tenant authorization and RBAC protect tenant-level operations. No JPA entity is returned directly.

## Business rules, validation, and security

Create requires an active membership in the same tenant; employee number is trimmed, upper-cased, and unique per tenant. A manager must be a different active employee in the same tenant; validation walks ancestors to reject cycles and rejects inactive manager memberships/employees. Employee status can be changed through the status endpoint. Tenant-specific repository methods prevent cross-tenant profile lookup. Users need `EMPLOYEE_READ` to list/search; an active member may read their own profile, while profile writes/status changes require their respective permissions.

List supports pagination, sort field/direction allowlists, free-text search (max 100 characters), exact department filtering, and employment-status filtering. Page defaults to 0/20 and size is limited to 1–100. Request DTO validation enforces field lengths and required IDs; errors use centralized structured responses. Writes are transactional; reads are read-only.

## API

- `POST /api/v1/tenants/{tenantId}/employees` — create (201).
- `GET /api/v1/tenants/{tenantId}/employees/{employeeId}` — get profile.
- `GET /api/v1/tenants/{tenantId}/employees?search=&department=&status=&page=&size=&sort=&direction=` — filtered/sorted page.
- `PUT /api/v1/tenants/{tenantId}/employees/{employeeId}` — update profile/manager.
- `PATCH /api/v1/tenants/{tenantId}/employees/{employeeId}/status` — activate/deactivate.

## Tests and limitations

`EmployeeServiceTest` passes (1 unit case); PostgreSQL-backed `EmployeeManagementIntegrationTest` passes both cases covering create, duplicate employee number, invalid/cross-tenant/circular managers, status, filtering, search, pagination, and authorization. Create/update/status writes are transactional; reads are read-only. Employee history remains stored if a membership later becomes suspended or removed; employee status is not automatically cascaded. Formal security review remains pending.
