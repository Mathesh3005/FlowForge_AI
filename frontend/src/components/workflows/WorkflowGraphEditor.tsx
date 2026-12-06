import {
  Background,
  BackgroundVariant,
  Controls,
  Handle,
  MarkerType,
  MiniMap,
  Position,
  ReactFlow,
  ReactFlowProvider,
  useReactFlow,
  type Connection,
  type NodeProps,
  type OnEdgesChange,
  type OnNodesChange,
  type XYPosition,
} from "@xyflow/react";
import {
  useCallback,
  useEffect,
  useMemo,
  useState,
  type DragEvent,
} from "react";
import { Link } from "react-router-dom";
import { Badge, Button, Dialog, Input, Select } from "../ui";
import {
  createWorkflowCanvasEdge,
  createWorkflowCanvasNode,
  isWorkflowCondition,
  removeWorkflowCanvasSelection,
  serializeWorkflowGraph,
  updateWorkflowCanvasNode,
  workflowVersionToGraph,
  type WorkflowCanvasEdge,
  type WorkflowCanvasEdgeData,
  type WorkflowCanvasNode,
  type WorkflowCanvasNodeData,
} from "../../lib/workflow-graph";
import type {
  WorkflowStepType,
  WorkflowValidationResponse,
  WorkflowVersionDetail,
} from "../../lib/workflow-api";
import { getWorkflowErrorMessage } from "../../lib/workflow-errors";
import "@xyflow/react/dist/style.css";

interface WorkflowGraphEditorProps {
  version: WorkflowVersionDetail;
  workflowName: string;
  workflowHref: string;
  canEdit: boolean;
  canPublish: boolean;
  editRestriction: string;
  isSaving: boolean;
  onSave: (definition: ReturnType<typeof serializeWorkflowGraph>) => Promise<void>;
  onValidate: () => Promise<WorkflowValidationResponse>;
  onPublish: () => Promise<void>;
}

const nodeTypes = ["START", "TASK", "CONDITION", "APPROVAL", "END"] as const;
const conditionOperatorOptions = [
  { label: "Equals", value: "EQUALS" },
  { label: "Does not equal", value: "NOT_EQUALS" },
  { label: "Greater than", value: "GREATER_THAN" },
  { label: "Greater than or equal", value: "GREATER_THAN_OR_EQUAL" },
  { label: "Less than", value: "LESS_THAN" },
  { label: "Less than or equal", value: "LESS_THAN_OR_EQUAL" },
  { label: "Contains", value: "CONTAINS" },
  { label: "Exists", value: "EXISTS" },
];
const stepTypeOptions = nodeTypes.map((type) => ({
  label: type,
  value: type,
}));
const scalarTypeOptions = [
  { label: "String", value: "string" },
  { label: "Number", value: "number" },
  { label: "Boolean", value: "boolean" },
  { label: "Null", value: "null" },
];

function stepTone(type: WorkflowStepType) {
  if (type === "START") return "bg-emerald-50 text-emerald-800";
  if (type === "END") return "bg-slate-100 text-slate-700";
  if (type === "CONDITION") return "bg-violet-50 text-violet-800";
  if (type === "APPROVAL") return "bg-amber-50 text-amber-800";
  return "bg-blue-50 text-blue-800";
}

function stepColor(type: unknown) {
  if (type === "START") return "#059669";
  if (type === "END") return "#64748b";
  if (type === "CONDITION") return "#7c3aed";
  if (type === "APPROVAL") return "#d97706";
  return "#2563eb";
}

function isStepType(value: string): value is WorkflowStepType {
  return nodeTypes.some((type) => type === value);
}

function WorkflowStepNode({ data, selected }: NodeProps<WorkflowCanvasNode>) {
  return (
    <div
      className={`min-w-52 rounded-panel border bg-white shadow-card ${
        selected ? "border-brand-500 ring-2 ring-brand-100" : "border-slate-200"
      }`}
    >
      {data.stepType !== "START" && (
        <Handle
          className="!h-2.5 !w-2.5 !border-2 !border-white !bg-slate-500"
          position={Position.Top}
          type="target"
        />
      )}
      <div className="space-y-2 px-4 py-3">
        <div className="flex items-center justify-between gap-3">
          <span
            className={`rounded-full px-2 py-0.5 text-[10px] font-semibold tracking-wide ${stepTone(data.stepType)}`}
          >
            {data.stepType}
          </span>
          <span className="max-w-28 truncate font-mono text-[10px] text-slate-400">
            {data.stepKey}
          </span>
        </div>
        <p className="max-w-48 truncate text-sm font-semibold text-slate-900">
          {data.name}
        </p>
        {data.stepType === "TASK" &&
          typeof data.configuration.key === "string" && (
            <p className="truncate text-xs text-slate-500">
              Sets {data.configuration.key}
            </p>
          )}
        {data.stepType === "APPROVAL" &&
          typeof data.configuration.assigneeStrategy === "string" && (
            <p className="truncate text-xs text-slate-500">
              {data.configuration.assigneeStrategy === "ROLE" &&
              typeof data.configuration.roleCode === "string"
                ? `Role: ${data.configuration.roleCode}`
                : data.configuration.assigneeStrategy.replaceAll("_", " ")}
            </p>
          )}
      </div>
      {data.stepType !== "END" && (
        <Handle
          className="!h-2.5 !w-2.5 !border-2 !border-white !bg-brand-600"
          position={Position.Bottom}
          type="source"
        />
      )}
    </div>
  );
}

const customNodeTypes = { workflowStep: WorkflowStepNode };

function defaultConfiguration(type: WorkflowStepType) {
  if (type === "TASK") return { key: "contextKey", value: "" };
  if (type === "APPROVAL") {
    return {
      assigneeStrategy: "REQUESTER_MANAGER",
      selfApprovalAllowed: false,
    };
  }
  return {};
}

function scalarType(
  value: unknown,
): "string" | "number" | "boolean" | "null" {
  if (value === null) return "null";
  if (typeof value === "number") return "number";
  if (typeof value === "boolean") return "boolean";
  return "string";
}

function scalarValue(value: unknown): string | number | boolean | null {
  if (
    value === null ||
    typeof value === "string" ||
    typeof value === "number" ||
    typeof value === "boolean"
  ) {
    return value;
  }
  return "";
}

function ScalarValueEditor({
  label,
  value,
  disabled,
  allowNull = true,
  onChange,
}: {
  label: string;
  value: unknown;
  disabled: boolean;
  allowNull?: boolean;
  onChange: (value: string | number | boolean | null) => void;
}) {
  const parsedType = scalarType(value);
  const type = !allowNull && parsedType === "null" ? "string" : parsedType;
  return (
    <div className="space-y-3">
      <Select
        disabled={disabled}
        label={`${label} type`}
        onChange={(event) => {
          const nextType = event.target.value;
          if (nextType === "null") {
            onChange(null);
          } else if (nextType === "boolean") {
            onChange(typeof value === "boolean" ? value : false);
          } else if (nextType === "number") {
            const numberValue =
              typeof value === "number"
                ? value
                : typeof value === "string" && value.trim()
                  ? Number(value)
                  : 0;
            onChange(Number.isFinite(numberValue) ? numberValue : 0);
          } else {
            onChange(
              typeof value === "string"
                ? value
                : value === null
                  ? ""
                  : String(value),
            );
          }
        }}
        options={
          allowNull
            ? scalarTypeOptions
            : scalarTypeOptions.filter((option) => option.value !== "null")
        }
        value={type}
      />
      {type === "string" && (
        <Input
          disabled={disabled}
          label={label}
          onChange={(event) => onChange(event.target.value)}
          value={typeof value === "string" ? value : ""}
        />
      )}
      {type === "number" && (
        <Input
          disabled={disabled}
          label={label}
          onChange={(event) => {
            const nextValue = Number(event.target.value);
            if (Number.isFinite(nextValue)) onChange(nextValue);
          }}
          step="any"
          type="number"
          value={typeof value === "number" ? value : ""}
        />
      )}
      {type === "boolean" && (
        <Select
          disabled={disabled}
          label={label}
          onChange={(event) => onChange(event.target.value === "true")}
          options={[
            { label: "True", value: "true" },
            { label: "False", value: "false" },
          ]}
          value={String(value === true)}
        />
      )}
      {type === "null" && (
        <p className="text-xs text-slate-500">{label} is null.</p>
      )}
    </div>
  );
}

function conditionRecord(edge: WorkflowCanvasEdge) {
  const condition = edge.data?.condition;
  if (
    typeof condition === "object" &&
    condition !== null &&
    !Array.isArray(condition)
  ) {
    return condition;
  }
  return null;
}

function NodeProperties({
  node,
  disabled,
  onChange,
}: {
  node: WorkflowCanvasNode;
  disabled: boolean;
  onChange: (patch: Partial<WorkflowCanvasNodeData>) => void;
}) {
  const { configuration } = node.data;
  const strategy =
    configuration.assigneeStrategy === "ROLE" ? "ROLE" : "REQUESTER_MANAGER";
  const roleCode =
    typeof configuration.roleCode === "string" ? configuration.roleCode : "";

  function updateConfiguration(patch: Record<string, unknown>) {
    onChange({ configuration: { ...configuration, ...patch } });
  }

  return (
    <div className="space-y-4">
      <Input
        disabled={disabled}
        label="Step name"
        maxLength={160}
        onChange={(event) => onChange({ name: event.target.value })}
        value={node.data.name}
      />
      <Input
        disabled={disabled}
        label="Step key"
        maxLength={100}
        onChange={(event) => onChange({ stepKey: event.target.value })}
        value={node.data.stepKey}
      />
      <Select
        disabled={disabled}
        label="Step type"
        onChange={(event) => {
          const type = event.target.value;
          if (!isStepType(type)) return;
          onChange({
            stepType: type,
            configuration: defaultConfiguration(type),
          });
        }}
        options={stepTypeOptions}
        value={node.data.stepType}
      />
      {node.data.stepType === "TASK" && (
        <>
          <Input
            disabled={disabled}
            label="Context key"
            maxLength={100}
            onChange={(event) =>
              updateConfiguration({ key: event.target.value })
            }
            value={
              typeof configuration.key === "string" ? configuration.key : ""
            }
          />
          <ScalarValueEditor
            disabled={disabled}
            label="Context value"
            onChange={(value) => updateConfiguration({ value })}
            value={configuration.value}
          />
          <p className="text-xs text-slate-500">
            TASK steps support the backend SET_CONTEXT_VALUE handler.
          </p>
        </>
      )}
      {node.data.stepType === "APPROVAL" && (
        <>
          <Select
            disabled={disabled}
            label="Assignee strategy"
            onChange={(event) => {
              const nextStrategy = event.target.value;
              if (nextStrategy === "ROLE") {
                updateConfiguration({
                  assigneeStrategy: "ROLE",
                  roleCode,
                });
              } else {
                const next = { ...configuration };
                delete next.roleCode;
                onChange({
                  configuration: {
                    ...next,
                    assigneeStrategy: "REQUESTER_MANAGER",
                  },
                });
              }
            }}
            options={[
              { label: "Requester manager", value: "REQUESTER_MANAGER" },
              { label: "Role", value: "ROLE" },
            ]}
            value={strategy}
          />
          {strategy === "ROLE" && (
            <Input
              disabled={disabled}
              label="Role code"
              maxLength={80}
              onChange={(event) =>
                updateConfiguration({ roleCode: event.target.value })
              }
              value={roleCode}
            />
          )}
          <label className="flex items-center gap-2 text-sm text-slate-700">
            <input
              checked={configuration.selfApprovalAllowed === true}
              disabled={disabled}
              onChange={(event) =>
                updateConfiguration({
                  selfApprovalAllowed: event.target.checked,
                })
              }
              type="checkbox"
            />
            Allow requester self-approval
          </label>
        </>
      )}
      {node.data.stepType !== "TASK" &&
        node.data.stepType !== "APPROVAL" && (
          <p className="text-xs text-slate-500">
            This step type does not accept configuration fields.
          </p>
        )}
    </div>
  );
}

function TransitionProperties({
  edge,
  sourceNode,
  disabled,
  onChange,
}: {
  edge: WorkflowCanvasEdge;
  sourceNode: WorkflowCanvasNode | undefined;
  disabled: boolean;
  onChange: (patch: Partial<WorkflowCanvasEdgeData>) => void;
}) {
  const condition = conditionRecord(edge);
  const sourceSupportsConditions = sourceNode?.data.stepType === "CONDITION";
  const operator =
    typeof condition?.operator === "string" &&
    conditionOperatorOptions.some(
      (option) => option.value === condition.operator,
    )
      ? condition.operator
      : "EQUALS";

  function updateCondition(
    nextOperator: string,
    path: string,
    value: string | number | boolean | null,
  ) {
    onChange({
      condition:
        nextOperator === "EXISTS"
          ? { path, operator: nextOperator }
          : { path, operator: nextOperator, value },
    });
  }

  return (
    <div className="space-y-4">
      <div className="rounded-control bg-slate-50 px-3 py-2 text-xs text-slate-600">
        {sourceNode?.data.name ?? edge.data?.sourceStepKey} →{" "}
        {edge.data?.targetStepKey}
      </div>
      <Input
        disabled={disabled}
        label="Priority"
        max={2147483647}
        min={-2147483648}
        onChange={(event) => {
          const priority = Number(event.target.value);
          if (Number.isInteger(priority)) onChange({ priority });
        }}
        step={1}
        type="number"
        value={edge.data?.priority ?? 0}
      />
      {sourceSupportsConditions ? (
        <>
          <label className="flex items-center gap-2 text-sm text-slate-700">
            <input
              checked={condition !== null}
              disabled={disabled}
              onChange={(event) => {
                if (event.target.checked) {
                  updateCondition("EQUALS", "", "");
                } else {
                  onChange({ condition: null });
                }
              }}
              type="checkbox"
            />
            Conditional transition
          </label>
          {condition && (
            <>
              <Input
                disabled={disabled}
                label="Input path"
                maxLength={200}
                onChange={(event) =>
                  updateCondition(
                    operator,
                    event.target.value,
                    scalarValue(condition.value) ?? "",
                  )
                }
                value={
                  typeof condition.path === "string" ? condition.path : ""
                }
              />
              <Select
                disabled={disabled}
                label="Operator"
                onChange={(event) =>
                  updateCondition(
                    event.target.value,
                    typeof condition.path === "string" ? condition.path : "",
                    scalarValue(condition.value) ?? "",
                  )
                }
                options={conditionOperatorOptions}
                value={operator}
              />
              {operator !== "EXISTS" && (
                <ScalarValueEditor
                  allowNull={false}
                  disabled={disabled}
                  label="Comparison value"
                  onChange={(value) =>
                    updateCondition(
                      operator,
                      typeof condition.path === "string" ? condition.path : "",
                      value,
                    )
                  }
                  value={condition.value}
                />
              )}
              {!isWorkflowCondition(condition) && (
                <p className="text-xs text-amber-700" role="note">
                  Complete this condition using the backend-supported path,
                  operator, and scalar value format.
                </p>
              )}
            </>
          )}
          <p className="text-xs text-slate-500">
            Multiple outgoing routes are supported only on CONDITION steps.
            Add at most one default route without a condition.
          </p>
        </>
      ) : (
        <div className="space-y-2">
          <p className="text-xs text-slate-500">
            Conditional routes can only leave CONDITION steps.
          </p>
          {condition && (
            <Button
              disabled={disabled}
              onClick={() => onChange({ condition: null })}
              size="sm"
              variant="secondary"
            >
              Remove unsupported condition
            </Button>
          )}
        </div>
      )}
    </div>
  );
}

function WorkflowGraphEditorContent({
  version,
  workflowName,
  workflowHref,
  canEdit,
  canPublish,
  editRestriction,
  isSaving,
  onSave,
  onValidate,
  onPublish,
}: WorkflowGraphEditorProps) {
  const { screenToFlowPosition } = useReactFlow();
  const initialGraph = useMemo(() => workflowVersionToGraph(version), [version]);
  const [nodes, setNodes] = useState(initialGraph.nodes);
  const [edges, setEdges] = useState(initialGraph.edges);
  const [isDirty, setIsDirty] = useState(false);
  const [selectedNodeId, setSelectedNodeId] = useState<string | null>(null);
  const [selectedEdgeId, setSelectedEdgeId] = useState<string | null>(null);
  const [connectionError, setConnectionError] = useState("");
  const [validationResult, setValidationResult] =
    useState<WorkflowValidationResponse | null>(null);
  const [actionError, setActionError] = useState("");
  const [isValidating, setIsValidating] = useState(false);
  const [isPublishing, setIsPublishing] = useState(false);
  const [publishConfirmationOpen, setPublishConfirmationOpen] =
    useState(false);

  useEffect(() => {
    const graph = workflowVersionToGraph(version);
    setNodes(graph.nodes);
    setEdges(graph.edges);
    setIsDirty(false);
    setSelectedNodeId(null);
    setSelectedEdgeId(null);
    setValidationResult(null);
    setActionError("");
    setConnectionError("");
  }, [version]);

  const selectedNode = nodes.find((node) => node.id === selectedNodeId);
  const selectedEdge = edges.find((edge) => edge.id === selectedEdgeId);
  const selectedEdgeSource = selectedEdge
    ? nodes.find((node) => node.id === selectedEdge.source)
    : undefined;

  const onNodesChange: OnNodesChange<WorkflowCanvasNode> = useCallback(
    (changes) => {
      setNodes((current) => changes.applyTo(current));
      if (
        changes.getByType("position").length > 0 ||
        changes.getByType("remove").length > 0 ||
        changes.getByType("replace").length > 0
      ) {
        setIsDirty(true);
        setValidationResult(null);
      }
      if (changes.getByType("remove").length > 0) {
        setSelectedNodeId(null);
      }
    },
    [],
  );

  const onEdgesChange: OnEdgesChange<WorkflowCanvasEdge> = useCallback(
    (changes) => {
      setEdges((current) => changes.applyTo(current));
      if (
        changes.getByType("remove").length > 0 ||
        changes.getByType("replace").length > 0
      ) {
        setIsDirty(true);
        setValidationResult(null);
        setSelectedEdgeId(null);
      }
    },
    [],
  );

  const handleConnect = useCallback(
    (connection: Connection) => {
      if (!connection.source || !connection.target || !canEdit) return;
      const result = createWorkflowCanvasEdge(
        nodes,
        edges,
        connection.source,
        connection.target,
      );
      setConnectionError(result.error ?? "");
      const newEdge = result.edge;
      if (newEdge) {
        setEdges((current) => [...current, newEdge]);
        setIsDirty(true);
        setValidationResult(null);
      }
    },
    [canEdit, edges, nodes],
  );

  function addNode(type: WorkflowStepType, position?: XYPosition) {
    const node = createWorkflowCanvasNode(type, nodes, position);
    setNodes((current) => [...current, node]);
    setSelectedNodeId(node.id);
    setSelectedEdgeId(null);
    setConnectionError("");
    setValidationResult(null);
    setIsDirty(true);
  }

  function updateNode(
    nodeId: string,
    patch: Partial<WorkflowCanvasNodeData>,
  ) {
    setNodes((current) =>
      updateWorkflowCanvasNode(current, nodeId, (node) => ({
        ...node,
        data: { ...node.data, ...patch },
      })),
    );
    setIsDirty(true);
    setValidationResult(null);
  }

  function updateEdge(
    edgeId: string,
    patch: Partial<WorkflowCanvasEdgeData>,
  ) {
    setEdges((current) =>
      current.map((edge) => {
        if (edge.id !== edgeId) return edge;
        const data: WorkflowCanvasEdgeData = {
          sourceStepKey: edge.data?.sourceStepKey ?? "",
          targetStepKey: edge.data?.targetStepKey ?? "",
          condition: edge.data?.condition ?? null,
          priority: edge.data?.priority ?? 0,
          ...patch,
        };
        const condition = data.condition;
        const label =
          condition &&
          typeof condition.path === "string" &&
          typeof condition.operator === "string"
            ? `${condition.path} ${condition.operator}`.trim()
            : undefined;
        return { ...edge, data, label };
      }),
    );
    setIsDirty(true);
    setValidationResult(null);
  }

  function deleteSelection() {
    const result = removeWorkflowCanvasSelection(
      nodes,
      edges,
      selectedNodeId,
      selectedEdgeId,
    );
    setNodes(result.nodes);
    setEdges(result.edges);
    setSelectedNodeId(null);
    setSelectedEdgeId(null);
    setIsDirty(true);
    setValidationResult(null);
  }

  function handleDrop(event: DragEvent<HTMLElement>) {
    event.preventDefault();
    const stepType = event.dataTransfer.getData("application/flowforge-step");
    if (!canEdit || !isStepType(stepType)) return;
    const position = screenToFlowPosition({
      x: event.clientX,
      y: event.clientY,
    });
    addNode(stepType, { x: position.x - 100, y: position.y - 36 });
  }

  async function saveDraft() {
    setActionError("");
    try {
      await onSave(serializeWorkflowGraph(version, nodes, edges));
      setIsDirty(false);
    } catch (error) {
      setActionError(
        getWorkflowErrorMessage(error, "The draft could not be saved."),
      );
    }
  }

  async function validateGraph() {
    setActionError("");
    setIsValidating(true);
    try {
      setValidationResult(await onValidate());
    } catch (error) {
      setActionError(
        getWorkflowErrorMessage(error, "The workflow could not be validated."),
      );
    } finally {
      setIsValidating(false);
    }
  }

  async function confirmPublish() {
    setActionError("");
    setIsValidating(true);
    try {
      const result = await onValidate();
      setValidationResult(result);
      if (!result.valid) {
        setPublishConfirmationOpen(false);
        return;
      }
      setIsValidating(false);
      setIsPublishing(true);
      await onPublish();
      setPublishConfirmationOpen(false);
    } catch (error) {
      setActionError(
        getWorkflowErrorMessage(error, "The version could not be published."),
      );
    } finally {
      setIsValidating(false);
      setIsPublishing(false);
    }
  }

  const canRemoveSelection = Boolean(selectedNode || selectedEdge);
  return (
    <section className="space-y-5">
      <header className="flex flex-col gap-3 sm:flex-row sm:items-end sm:justify-between">
        <div className="space-y-1">
          <Link
            className="text-sm font-medium text-brand-700 hover:text-brand-800"
            to={workflowHref}
          >
            ← Back to {workflowName}
          </Link>
          <div className="flex flex-wrap items-center gap-2 pt-1">
            <h2 className="text-xl font-semibold text-slate-900">
              Workflow designer
            </h2>
            <Badge tone={version.status === "DRAFT" ? "amber" : "green"}>
              Version {version.versionNumber} · {version.status}
            </Badge>
            {isDirty && <Badge tone="amber">Unsaved changes</Badge>}
          </div>
          <p className="text-sm text-slate-600">
            Arrange supported steps and connect them into a validated workflow.
          </p>
        </div>
        <div className="flex flex-wrap gap-2">
          <Button
            disabled={!canEdit || isSaving || !isDirty}
            onClick={() => void saveDraft()}
            variant="secondary"
          >
            {isSaving ? "Saving…" : "Save draft"}
          </Button>
          <Button
            disabled={isValidating || isDirty}
            onClick={() => void validateGraph()}
            variant="secondary"
          >
            {isValidating ? "Validating…" : "Validate"}
          </Button>
          {canPublish && (
            <Button
              disabled={isDirty || isSaving || isValidating || isPublishing}
              onClick={() => setPublishConfirmationOpen(true)}
            >
              Publish version
            </Button>
          )}
        </div>
      </header>

      {!canEdit && version.status === "DRAFT" && (
        <p
          className="rounded-control border border-amber-200 bg-amber-50 px-4 py-3 text-sm text-amber-900"
          role="note"
        >
          {editRestriction}
        </p>
      )}
      {actionError && (
        <p
          className="rounded-control border border-red-200 bg-red-50 px-4 py-3 text-sm text-red-800"
          role="alert"
        >
          {actionError}
        </p>
      )}
      {connectionError && (
        <p
          className="rounded-control border border-amber-200 bg-amber-50 px-4 py-3 text-sm text-amber-900"
          role="alert"
        >
          {connectionError}
        </p>
      )}
      {validationResult && (
        <div
          className={`rounded-control border px-4 py-3 ${
            validationResult.valid
              ? "border-emerald-200 bg-emerald-50 text-emerald-900"
              : "border-red-200 bg-red-50 text-red-900"
          }`}
          role={validationResult.valid ? "status" : "alert"}
        >
          <p className="text-sm font-semibold">
            {validationResult.valid
              ? "The workflow is valid."
              : "The workflow has validation issues."}
          </p>
          {validationResult.issues.length > 0 && (
            <ul className="mt-2 list-inside list-disc space-y-1 text-sm">
              {validationResult.issues.map((issue, index) => (
                <li key={`${issue.code}-${issue.path}-${index}`}>
                  <span className="font-medium">{issue.path}:</span>{" "}
                  {issue.message}
                </li>
              ))}
            </ul>
          )}
        </div>
      )}

      {!canEdit && version.status !== "DRAFT" && (
        <p
          className="rounded-control border border-slate-200 bg-slate-50 px-4 py-3 text-sm text-slate-700"
          role="note"
        >
          Published and retired workflow definitions are immutable.
        </p>
      )}

      <div className="grid gap-4 xl:grid-cols-[minmax(0,1fr)_20rem]">
        <section
          aria-label="Workflow canvas"
          className="overflow-hidden rounded-panel border border-slate-200 bg-white shadow-card"
          onDragOver={(event) => event.preventDefault()}
          onDrop={handleDrop}
        >
          <div className="flex flex-wrap items-center gap-2 border-b border-slate-200 px-4 py-3">
            <span className="mr-1 text-xs font-semibold uppercase tracking-wide text-slate-500">
              Add step
            </span>
            {nodeTypes.map((type) => (
              <Button
                disabled={
                  !canEdit ||
                  (type === "START" &&
                    nodes.some((node) => node.data.stepType === "START"))
                }
                key={type}
                onClick={() => addNode(type)}
                draggable={canEdit}
                onDragStart={(event) => {
                  event.dataTransfer.setData(
                    "application/flowforge-step",
                    type,
                  );
                  event.dataTransfer.effectAllowed = "move";
                }}
                size="sm"
                variant="secondary"
              >
                {type}
              </Button>
            ))}
            <Button
              className="ml-auto"
              disabled={!canEdit || !canRemoveSelection}
              onClick={deleteSelection}
              size="sm"
              variant="danger"
            >
              Delete selected
            </Button>
          </div>
          <div className="h-[68vh] min-h-[480px]">
            <ReactFlow<WorkflowCanvasNode, WorkflowCanvasEdge>
              defaultEdgeOptions={{
                type: "smoothstep",
                markerEnd: { type: MarkerType.ArrowClosed },
              }}
              deleteKeyCode={canEdit ? ["Backspace", "Delete"] : null}
              edges={edges}
              fitView
              fitViewOptions={{ padding: 0.2 }}
              minZoom={0.25}
              maxZoom={2}
              nodes={nodes}
              nodesConnectable={canEdit}
              nodesDraggable={canEdit}
              nodeTypes={customNodeTypes}
              onConnect={handleConnect}
              onEdgeClick={(_event, edge) => {
                setSelectedEdgeId(edge.id);
                setSelectedNodeId(null);
              }}
              onEdgesChange={onEdgesChange}
              onNodeClick={(_event, node) => {
                setSelectedNodeId(node.id);
                setSelectedEdgeId(null);
              }}
              onNodesChange={onNodesChange}
              onPaneClick={() => {
                setSelectedNodeId(null);
                setSelectedEdgeId(null);
              }}
            >
              <Background
                color="#cbd5e1"
                gap={24}
                size={1}
                variant={BackgroundVariant.Dots}
              />
              <Controls />
              <MiniMap
                nodeColor={(node) => stepColor(node.data.stepType)}
                pannable
                zoomable
              />
            </ReactFlow>
          </div>
        </section>

        <aside className="rounded-panel border border-slate-200 bg-white p-4 shadow-card">
          <h3 className="text-sm font-semibold text-slate-900">
            Properties
          </h3>
          {selectedNode ? (
            <div className="mt-4">
              <NodeProperties
                disabled={!canEdit}
                node={selectedNode}
                onChange={(patch) => updateNode(selectedNode.id, patch)}
              />
            </div>
          ) : selectedEdge ? (
            <div className="mt-4">
              <TransitionProperties
                disabled={!canEdit}
                edge={selectedEdge}
                onChange={(patch) => updateEdge(selectedEdge.id, patch)}
                sourceNode={selectedEdgeSource}
              />
            </div>
          ) : (
            <p className="mt-2 text-sm text-slate-500">
              Select a step or transition on the canvas to edit its properties.
            </p>
          )}
        </aside>
      </div>

      <Dialog
        description="The backend will validate the saved draft before publishing. Published versions are immutable."
        onClose={() => setPublishConfirmationOpen(false)}
        open={publishConfirmationOpen}
        title={`Publish version ${version.versionNumber}?`}
      >
        <div className="flex justify-end gap-3">
          <Button
            disabled={isValidating || isPublishing}
            onClick={() => setPublishConfirmationOpen(false)}
            variant="secondary"
          >
            Cancel
          </Button>
          <Button
            disabled={isValidating || isPublishing}
            onClick={() => void confirmPublish()}
          >
            {isValidating
              ? "Validating…"
              : isPublishing
                ? "Publishing…"
                : "Validate and publish"}
          </Button>
        </div>
      </Dialog>
    </section>
  );
}

export function WorkflowGraphEditor(props: WorkflowGraphEditorProps) {
  return (
    <ReactFlowProvider>
      <WorkflowGraphEditorContent {...props} />
    </ReactFlowProvider>
  );
}
