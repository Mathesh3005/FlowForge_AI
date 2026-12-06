ALTER TABLE step_attempts
    DROP CONSTRAINT chk_step_attempts_status;

ALTER TABLE step_attempts
    ADD CONSTRAINT chk_step_attempts_status
        CHECK (status IN ('RUNNING', 'SUCCEEDED', 'FAILED', 'TIMED_OUT', 'CANCELLED'));
