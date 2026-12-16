import { useEffect, useState, type FormEvent } from "react";
import { Button, Dialog, Input } from "../ui";
import type { WorkflowMetadataRequest } from "../../lib/workflow-api";
import {
  getWorkflowErrorMessage,
  getWorkflowFieldError,
} from "../../lib/workflow-errors";

interface WorkflowMetadataDialogProps {
  open: boolean;
  mode: "create" | "edit";
  initialName?: string;
  initialDescription?: string | null;
  isSubmitting: boolean;
  onClose: () => void;
  onSubmit: (request: WorkflowMetadataRequest) => Promise<void>;
}

export function WorkflowMetadataDialog({
  open,
  mode,
  initialName = "",
  initialDescription = "",
  isSubmitting,
  onClose,
  onSubmit,
}: WorkflowMetadataDialogProps) {
  const [name, setName] = useState(initialName);
  const [description, setDescription] = useState(initialDescription ?? "");
  const [localErrors, setLocalErrors] = useState<
    Partial<Record<"name" | "description", string>>
  >({});
  const [submissionError, setSubmissionError] = useState<unknown>();
  const [isSubmittingForm, setIsSubmittingForm] = useState(false);

  useEffect(() => {
    if (open) {
      setName(initialName);
      setDescription(initialDescription ?? "");
      setLocalErrors({});
      setSubmissionError(undefined);
    }
  }, [initialDescription, initialName, open]);

  const title =
    mode === "create" ? "Create workflow" : "Edit workflow details";

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const trimmedName = name.trim();
    const trimmedDescription = description.trim();
    const errors: Partial<Record<"name" | "description", string>> = {};
    if (!trimmedName) errors.name = "Enter a workflow name.";
    else if (trimmedName.length > 180) {
      errors.name = "Workflow names must be 180 characters or fewer.";
    }
    if (trimmedDescription.length > 4000) {
      errors.description = "Descriptions must be 4,000 characters or fewer.";
    }
    setLocalErrors(errors);
    setSubmissionError(undefined);
    if (Object.keys(errors).length > 0) return;

    setIsSubmittingForm(true);
    try {
      await onSubmit({
        name: trimmedName,
        description: trimmedDescription || null,
      });
    } catch (error) {
      setSubmissionError(error);
    } finally {
      setIsSubmittingForm(false);
    }
  }

  const busy = isSubmitting || isSubmittingForm;
  const serverNameError = getWorkflowFieldError(submissionError, "name");
  const serverDescriptionError = getWorkflowFieldError(
    submissionError,
    "description",
  );

  return (
    <Dialog
      description={
        mode === "create"
          ? "A new workflow is created with an empty MANUAL draft version."
          : "This updates workflow metadata, not the contents of a published version."
      }
      onClose={onClose}
      open={open}
      title={title}
    >
      <form
        className="space-y-4"
        noValidate
        onSubmit={(event) => void handleSubmit(event)}
      >
        <Input
          autoFocus
          disabled={busy}
          error={localErrors.name ?? serverNameError}
          label="Workflow name"
          maxLength={180}
          name="name"
          onChange={(event) => {
            setName(event.target.value);
            setSubmissionError(undefined);
          }}
          required
          value={name}
        />
        <div className="space-y-1.5">
          <label
            className="block text-sm font-medium text-text-secondary"
            htmlFor="workflow-description"
          >
            Description
          </label>
          <textarea
            className="min-h-28 w-full rounded-control border border-border-subtle bg-surface-raised px-3 py-2 text-sm text-text-primary shadow-sm outline-none transition placeholder:text-text-muted focus:border-brand-500 focus:ring-2 focus:ring-brand-100 disabled:bg-surface-hover"
            disabled={busy}
            id="workflow-description"
            maxLength={4000}
            name="description"
            onChange={(event) => {
              setDescription(event.target.value);
              setSubmissionError(undefined);
            }}
            value={description}
          />
          {(localErrors.description || serverDescriptionError) && (
            <p className="text-xs text-red-600" id="workflow-description-error">
              {localErrors.description ?? serverDescriptionError}
            </p>
          )}
        </div>
        {mode === "create" && (
          <p className="rounded-control border border-border-subtle bg-surface-raised px-3 py-2 text-sm text-text-secondary">
            Trigger type: <span className="font-medium">MANUAL</span>
          </p>
        )}
        {submissionError !== undefined && (
          <p className="text-sm text-red-700" role="alert">
            {getWorkflowErrorMessage(
              submissionError,
              "The workflow could not be saved. Try again.",
            )}
          </p>
        )}
        <div className="flex justify-end gap-3 pt-2">
          <Button
            disabled={busy}
            onClick={onClose}
            type="button"
            variant="secondary"
          >
            Cancel
          </Button>
          <Button disabled={busy} type="submit">
            {busy
              ? "Saving…"
              : mode === "create"
                ? "Create workflow"
                : "Save details"}
          </Button>
        </div>
      </form>
    </Dialog>
  );
}
