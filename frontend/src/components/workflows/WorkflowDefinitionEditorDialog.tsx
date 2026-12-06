import { useEffect, useState, type FormEvent } from "react";
import { Button, Dialog } from "../ui";
import type {
  WorkflowDefinitionUpdateRequest,
  WorkflowStepDefinition,
  WorkflowStepType,
  WorkflowTransitionDefinition,
  WorkflowVersionDetail,
} from "../../lib/workflow-api";
import { getWorkflowErrorMessage } from "../../lib/workflow-errors";

interface WorkflowDefinitionEditorDialogProps {
  open: boolean;
  version: WorkflowVersionDetail;
  isSubmitting: boolean;
  onClose: () => void;
  onSave: (request: WorkflowDefinitionUpdateRequest) => Promise<void>;
}

const stepTypes: WorkflowStepType[] = [
  "START",
  "TASK",
  "CONDITION",
  "APPROVAL",
  "END",
];

function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === "object" && value !== null && !Array.isArray(value);
}

function isWorkflowStepType(value: unknown): value is WorkflowStepType {
  return stepTypes.some((stepType) => stepType === value);
}

function isCoordinate(value: unknown): value is number | null {
  return (
    value === null ||
    (typeof value === "number" &&
      Number.isFinite(value) &&
      Math.abs(value) < 100_000_000 &&
      Math.round(value * 100) === value * 100)
  );
}

function parseJson(value: string, label: string): unknown {
  try {
    return JSON.parse(value) as unknown;
  } catch {
    throw new Error(`${label} must contain valid JSON.`);
  }
}

function parseSteps(value: unknown): WorkflowStepDefinition[] {
  if (!Array.isArray(value) || value.length > 500) {
    throw new Error("Steps must be a JSON array with at most 500 entries.");
  }
  return value.map((item, index) => {
    if (!isRecord(item)) {
      throw new Error(`Step ${index + 1} must be a JSON object.`);
    }
    const { stepKey, name, type, configuration } = item;
    const positionX = item.positionX === undefined ? null : item.positionX;
    const positionY = item.positionY === undefined ? null : item.positionY;
    if (
      typeof stepKey !== "string" ||
      !stepKey.trim() ||
      stepKey.length > 100 ||
      typeof name !== "string" ||
      !name.trim() ||
      name.length > 160
    ) {
      throw new Error(
        `Step ${index + 1} needs a nonblank key (up to 100 characters) and name (up to 160 characters).`,
      );
    }
    if (!isWorkflowStepType(type)) {
      throw new Error(`Step ${index + 1} has an unsupported type.`);
    }
    if (!isRecord(configuration)) {
      throw new Error(`Step ${index + 1} configuration must be a JSON object.`);
    }
    if (!isCoordinate(positionX) || !isCoordinate(positionY)) {
      throw new Error(
        `Step ${index + 1} positions must be numbers with at most two decimal places or null.`,
      );
    }
    return {
      stepKey,
      name,
      type,
      configuration,
      positionX,
      positionY,
    };
  });
}

function parseTransitions(value: unknown): WorkflowTransitionDefinition[] {
  if (!Array.isArray(value) || value.length > 1000) {
    throw new Error(
      "Transitions must be a JSON array with at most 1,000 entries.",
    );
  }
  return value.map((item, index) => {
    if (!isRecord(item)) {
      throw new Error(`Transition ${index + 1} must be a JSON object.`);
    }
    const { sourceStepKey, targetStepKey, condition, priority } = item;
    if (
      typeof sourceStepKey !== "string" ||
      !sourceStepKey.trim() ||
      sourceStepKey.length > 100 ||
      typeof targetStepKey !== "string" ||
      !targetStepKey.trim() ||
      targetStepKey.length > 100
    ) {
      throw new Error(
        `Transition ${index + 1} needs source and target step keys up to 100 characters.`,
      );
    }
    if (
      condition !== undefined &&
      condition !== null &&
      !isRecord(condition)
    ) {
      throw new Error(
        `Transition ${index + 1} condition must be a JSON object or null.`,
      );
    }
    if (
      typeof priority !== "number" ||
      !Number.isInteger(priority) ||
      priority < -2_147_483_648 ||
      priority > 2_147_483_647
    ) {
      throw new Error(`Transition ${index + 1} priority must be an integer.`);
    }
    return {
      sourceStepKey,
      targetStepKey,
      condition: isRecord(condition) ? condition : null,
      priority,
    };
  });
}

function initialJson(value: unknown) {
  return JSON.stringify(value, null, 2);
}

export function WorkflowDefinitionEditorDialog({
  open,
  version,
  isSubmitting,
  onClose,
  onSave,
}: WorkflowDefinitionEditorDialogProps) {
  const [inputSchema, setInputSchema] = useState("");
  const [definitionMetadata, setDefinitionMetadata] = useState("");
  const [steps, setSteps] = useState("");
  const [transitions, setTransitions] = useState("");
  const [formError, setFormError] = useState("");
  const [submissionError, setSubmissionError] = useState<unknown>();
  const [isSubmittingForm, setIsSubmittingForm] = useState(false);

  useEffect(() => {
    if (open) {
      setInputSchema(initialJson(version.inputSchema));
      setDefinitionMetadata(initialJson(version.definitionMetadata));
      setSteps(
        initialJson(
          version.steps.map(
            ({ stepKey, name, type, configuration, positionX, positionY }) => ({
              stepKey,
              name,
              type,
              configuration,
              positionX,
              positionY,
            }),
          ),
        ),
      );
      setTransitions(
        initialJson(
          version.transitions.map(
            ({ sourceStepKey, targetStepKey, condition, priority }) => ({
              sourceStepKey,
              targetStepKey,
              condition,
              priority,
            }),
          ),
        ),
      );
      setFormError("");
      setSubmissionError(undefined);
    }
  }, [open, version]);

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setFormError("");
    setSubmissionError(undefined);
    let request: WorkflowDefinitionUpdateRequest;
    try {
      const parsedInputSchema = parseJson(inputSchema, "Input schema");
      const parsedMetadata = parseJson(definitionMetadata, "Definition metadata");
      if (!isRecord(parsedInputSchema)) {
        throw new Error("Input schema must be a JSON object.");
      }
      if (!isRecord(parsedMetadata)) {
        throw new Error("Definition metadata must be a JSON object.");
      }
      request = {
        triggerType: version.triggerType,
        inputSchema: parsedInputSchema,
        definitionMetadata: parsedMetadata,
        steps: parseSteps(parseJson(steps, "Steps")),
        transitions: parseTransitions(parseJson(transitions, "Transitions")),
      };
    } catch (error) {
      setFormError(
        error instanceof Error ? error.message : "The definition is invalid.",
      );
      return;
    }

    setIsSubmittingForm(true);
    try {
      await onSave(request);
    } catch (error) {
      setSubmissionError(error);
    } finally {
      setIsSubmittingForm(false);
    }
  }

  const busy = isSubmitting || isSubmittingForm;
  const textareaClass =
    "min-h-32 w-full rounded-control border border-slate-300 bg-white px-3 py-2 font-mono text-xs text-slate-900 shadow-sm outline-none focus:border-brand-500 focus:ring-2 focus:ring-brand-100 disabled:bg-slate-100";

  return (
    <Dialog
      description={`Edit draft version ${version.versionNumber}. Published and retired versions are immutable.`}
      onClose={onClose}
      open={open}
      title="Edit draft definition"
    >
      <form
        className="max-h-[70vh] space-y-4 overflow-y-auto pr-1"
        onSubmit={(event) => void handleSubmit(event)}
      >
        <p className="text-sm text-slate-600">
          Trigger type: <span className="font-medium">{version.triggerType}</span>
        </p>
        {[
          {
            label: "Input schema (JSON object)",
            value: inputSchema,
            setValue: setInputSchema,
          },
          {
            label: "Definition metadata (JSON object)",
            value: definitionMetadata,
            setValue: setDefinitionMetadata,
          },
          {
            label: "Steps (JSON array)",
            value: steps,
            setValue: setSteps,
            hint: "Each step uses stepKey, name, type, configuration, positionX, and positionY.",
          },
          {
            label: "Transitions (JSON array)",
            value: transitions,
            setValue: setTransitions,
            hint: "Each transition uses sourceStepKey, targetStepKey, condition, and priority.",
          },
        ].map((field) => (
          <div className="space-y-1.5" key={field.label}>
            <label className="block text-sm font-medium text-slate-700">
              {field.label}
              <textarea
                className={`${textareaClass} mt-1.5`}
                disabled={busy}
                onChange={(event) => field.setValue(event.target.value)}
                spellCheck={false}
                value={field.value}
              />
            </label>
            {"hint" in field && (
              <p className="text-xs text-slate-500">{field.hint}</p>
            )}
          </div>
        ))}
        {formError && (
          <p className="text-sm text-red-700" role="alert">
            {formError}
          </p>
        )}
        {submissionError !== undefined && (
          <p className="text-sm text-red-700" role="alert">
            {getWorkflowErrorMessage(
              submissionError,
              "The draft could not be saved. Try again.",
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
            {busy ? "Saving…" : "Save draft"}
          </Button>
        </div>
      </form>
    </Dialog>
  );
}
