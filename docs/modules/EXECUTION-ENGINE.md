# Execution Engine

**Status: IN_PROGRESS — Phase 4.1 foundation verified.** Runtime entities and tenant-scoped repositories now map the existing V5 `workflow_instances`, `step_executions`, and `step_attempts` tables. V10 adds persisted object-shaped `context_data` and a unique nullable lease token for fencing; runtime status enums and application-level transition guards are implemented. The foundation has PostgreSQL persistence and tenant-scope coverage.

Not yet implemented: start/read/list/cancel APIs, input-schema validation, dispatcher/worker execution, handler registry, condition routing, bounded retries, lease recovery, approval orchestration, and end-to-end lifecycle tests. No arbitrary code execution, parallel fan-out, or join synchronization is supported or planned for the MVP. See `../database/MIGRATION-HISTORY.md` and `../testing/TEST-RESULTS.md` for verified migration/test evidence.
