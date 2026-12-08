import { useEffect, useState, type FormEvent } from "react";
import { Button, Dialog, Select } from "../ui";
import {
  WORKFLOW_AI_PROMPT_MAX_LENGTH,
  type WorkflowAiGenerationRequest,
} from "../../lib/workflow-api";

interface WorkflowAiGenerationDialogProps {
  open: boolean;
  roleCodes: string[];
  roleCatalogLoading?: boolean;
  roleCatalogUnavailable?: boolean;
  isSubmitting: boolean;
  error?: string;
  onClose: () => void;
  onSubmit: (request: WorkflowAiGenerationRequest) => Promise<void>;
}

export function WorkflowAiGenerationDialog({
  open,
  roleCodes,
  roleCatalogLoading = false,
  roleCatalogUnavailable = false,
  isSubmitting,
  error,
  onClose,
  onSubmit,
}: WorkflowAiGenerationDialogProps) {
  const [prompt, setPrompt] = useState("");
  const [approvalRoleCode, setApprovalRoleCode] = useState("");
  const roleOptions = [...new Set(roleCodes)].sort().map((roleCode) => ({
    label: roleCode,
    value: roleCode,
  }));

  useEffect(() => {
    if (!open) {
      setPrompt("");
      setApprovalRoleCode("");
    }
  }, [open]);

  function closeDialog() {
    if (!isSubmitting) onClose();
  }

  function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!prompt.trim() || isSubmitting) return;
    void onSubmit({
      prompt: prompt.trim(),
      ...(approvalRoleCode ? { approvalRoleCode } : {}),
    }).catch(() => undefined);
  }

  return (
    <Dialog
      description="Your prompt is sent to the configured Gemini provider. Use only information you are permitted to share. This creates a draft and does not publish or execute it."
      onClose={closeDialog}
      open={open}
      title="Generate workflow draft"
    >
      <form className="space-y-4" onSubmit={handleSubmit}>
        <div className="space-y-1.5">
          <label
            className="block text-sm font-medium text-slate-700"
            htmlFor="workflow-ai-prompt"
          >
            Describe the workflow
          </label>
          <textarea
            aria-describedby="workflow-ai-prompt-hint"
            className="min-h-36 w-full rounded-control border border-slate-300 bg-white px-3 py-2 text-sm text-slate-900 shadow-sm outline-none transition placeholder:text-slate-400 focus:border-brand-500 focus:ring-2 focus:ring-brand-100 disabled:bg-slate-100"
            id="workflow-ai-prompt"
            maxLength={WORKFLOW_AI_PROMPT_MAX_LENGTH}
            onChange={(event) => setPrompt(event.target.value)}
            placeholder="Explain the trigger, information to collect, decisions, and outcomes."
            required
            value={prompt}
          />
          <p
            className="text-xs text-slate-500"
            id="workflow-ai-prompt-hint"
          >
            {prompt.length.toLocaleString()} / {WORKFLOW_AI_PROMPT_MAX_LENGTH.toLocaleString()} characters
          </p>
        </div>

        {roleOptions.length > 0 && (
          <Select
            label="Approval role (optional)"
            onChange={(event) => setApprovalRoleCode(event.target.value)}
            options={roleOptions}
            placeholder="Do not request role-based approval"
            value={approvalRoleCode}
          />
        )}

        {roleCatalogLoading && (
          <p className="text-sm text-slate-500" role="status">
            Loading tenant approval roles…
          </p>
        )}

        {roleCatalogUnavailable && (
          <p className="text-sm text-amber-700" role="status">
            Approval roles are unavailable. You can still generate a draft without assigning a role.
          </p>
        )}

        {error && (
          <p className="text-sm text-red-700" role="alert">
            {error}
          </p>
        )}

        <div className="flex justify-end gap-3">
          <Button
            disabled={isSubmitting}
            onClick={closeDialog}
            variant="secondary"
          >
            Cancel
          </Button>
          <Button
            disabled={isSubmitting || !prompt.trim()}
            type="submit"
          >
            {isSubmitting ? "Generating draft…" : "Generate draft"}
          </Button>
        </div>
      </form>
    </Dialog>
  );
}
