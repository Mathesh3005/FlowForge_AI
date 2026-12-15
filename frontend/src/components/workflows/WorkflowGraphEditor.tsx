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
  ArrowLeft,
  CircleAlert,
  GitBranch,
  ListChecks,
  Play,
  ShieldCheck,
  Square,
  type LucideIcon,
} from "lucide-react";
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
const stepTypeDetails: Record<
  WorkflowStepType,
  { description: string; icon: LucideIcon }
> = {
  START: { description: "Workflow entry point.", icon: Play },
  TASK: { description: "Set a value in workflow context.", icon: ListChecks },
  CONDITION: {
    description: "Branch on a supported condition.",
    icon: GitBranch,
  },
  APPROVAL: {
    description: "Request review using a supported assignee strategy.",
    icon: ShieldCheck,
  },
  END: { description: "Workflow completion point.", icon: Square },
};
const scalarTypeOptions = [
  { label: "String", value: "string" },
  { label: "Number", value: "number" },
  { label: "Boolean", value: "boolean" },
  { label: "Null", value: "null" },
];

function stepTone(type: WorkflowStepType) {
  if (type === "START") return "border-emerald-200 bg-emerald-50 text-emerald-800";
  if (type === "END") return "border-slate-200 bg-slate-100 text-slate-700";
  if (type === "CONDITION") return "border-violet-200 bg-violet-50 text-violet-800";
  if (type === "APPROVAL") return "border-amber-200 bg-amber-50 text-amber-800";
  return "border-blue-200 bg-blue-50 text-blue-800";
}

function stepColor(type: unknown) {
  if (type === "START") return "rgb(var(--color-success-text-rgb))";
  if (type === "END") return "rgb(var(--color-text-muted-readable-rgb))";
  if (type === "CONDITION") return "rgb(var(--color-accent-primary-rgb))";
  if (type === "APPROVAL") return "rgb(var(--color-warning-text-rgb))";
  return "rgb(var(--color-info-text-rgb))";
}

function isStepType(value: string): value is WorkflowStepType {
  return nodeTypes.some((type) => type === value);
}

function WorkflowStepNode({ data, selected }: NodeProps<WorkflowCanvasNode>) {
  const Icon = stepTypeDetails[data.stepType].icon;
  const validationIssueCount =
    typeof data.validationIssueCount === "number"
      ? data.validationIssueCount
      : 0;
  return (
    <div
      className={`w-60 rounded-panel border bg-surface shadow-card transition-shadow ${
        selected
          ? "border-brand-500 ring-2 ring-brand-100 shadow-popover"
          : validationIssueCount > 0
            ? "border-red-500"
            : "border-border-subtle"
      }`}
    >
      {data.stepType !== "START" && (
        <Handle
          className="!h-3 !w-3 !border-2 !border-surface !bg-accent-secondary"
          position={Position.Top}
          type="target"
        />
      )}
      <div className="space-y-3 p-3.5">
        <div className="flex items-center justify-between gap-3">
          <div className="flex min-w-0 items-center gap-2">
            <span
              className={`grid size-7 shrink-0 place-items-center rounded-control border ${stepTone(data.stepType)}`}
            >
              <Icon aria-hidden="true" size={14} strokeWidth={2} />
            </span>
            <span
              className={`truncate rounded-full border px-2 py-0.5 text-[10px] font-semibold tracking-wide ${stepTone(data.stepType)}`}
            >
              {data.stepType}
            </span>
          </div>
          <span className="max-w-24 truncate font-mono text-[10px] text-text-muted">
            {data.stepKey}
          </span>
          {validationIssueCount > 0 && (
            <CircleAlert
              aria-label={`${validationIssueCount} validation ${
                validationIssueCount === 1 ? "issue" : "issues"
              }`}
              className="shrink-0 text-red-600"
              role="img"
              size={15}
            />
          )}
        </div>
        <p className="truncate text-sm font-semibold text-text-primary">
          {data.name}
        </p>
        {data.stepType === "TASK" &&
          typeof data.configuration.key === "string" && (
            <p className="truncate text-xs text-text-secondary">
              Sets {data.configuration.key}
            </p>
          )}
        {data.stepType === "APPROVAL" &&
          typeof data.configuration.assigneeStrategy === "string" && (
            <p className="truncate text-xs text-text-secondary">
              {data.configuration.assigneeStrategy === "ROLE" &&
              typeof data.configuration.roleCode === "string"
                ? `Role: ${data.configuration.roleCode}`
                : data.configuration.assigneeStrategy.replaceAll("_", " ")}
            </p>
          )}
      </div>
      {data.stepType !== "END" && (
        <Handle
          className="!h-3 !w-3 !border-2 !border-surface !bg-accent-primary"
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

function validationStepIndex(path: string): number | null {
  const match = /^steps\[(\d+)\](?:\.|$)/.exec(path);
  if (!match) return null;
  const index = Number(match[1]);
  return Number.isInteger(index) ? index : null;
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
  const nodeValidationCounts = useMemo(
    () =>
      nodes.map(
        (_, nodeIndex) =>
          validationResult?.issues.filter(
            (issue) => validationStepIndex(issue.path) === nodeIndex,
          ).length ?? 0,
      ),
    [nodes, validationResult],
  );
  const canvasNodes = useMemo(
    () =>
      nodes.map((node, index) => ({
        ...node,
        selected: node.id === selectedNodeId,
        data: {
          ...node.data,
          validationIssueCount: nodeValidationCounts[index] ?? 0,
        },
      })),
    [nodes, nodeValidationCounts, selectedNodeId],
  );
  const selectedNodeIndex = selectedNode
    ? nodes.findIndex((node) => node.id === selectedNode.id)
    : -1;
  const selectedNodeValidationIssues =
    selectedNodeIndex >= 0
      ? validationResult?.issues.filter(
          (issue) => validationStepIndex(issue.path) === selectedNodeIndex,
        ) ?? []
      : [];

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
      <header className="flex flex-col gap-4 rounded-shell border border-border-subtle bg-surface p-4 shadow-card sm:p-5 xl:flex-row xl:items-center xl:justify-between">
        <div className="min-w-0 space-y-2">
          <Link
            className="inline-flex min-h-8 items-center gap-2 rounded-control px-2 text-sm font-medium text-brand-700 transition-colors hover:bg-surface-hover focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-brand-500"
            to={workflowHref}
          >
            <ArrowLeft aria-hidden="true" size={15} />
            Back to {workflowName}
          </Link>
          <div className="flex flex-wrap items-center gap-2 pt-1">
            <h1 className="text-xl font-semibold tracking-tight text-text-primary sm:text-2xl">
              Workflow designer
            </h1>
            <Badge tone={version.status === "DRAFT" ? "amber" : "green"}>
              Version {version.versionNumber} · {version.status}
            </Badge>
            {isDirty && <Badge tone="amber">Unsaved changes</Badge>}
          </div>
          <p className="truncate text-sm font-medium text-text-secondary">
            {workflowName}
          </p>
          <p className="text-sm text-text-muted">
            Build with supported steps and connect them into a validated workflow.
          </p>
        </div>
        <div className="flex flex-col gap-3 xl:items-end">
          {canEdit && (
            <p
              aria-live="polite"
              className={`flex items-center gap-2 text-xs font-medium ${
                isDirty ? "text-amber-700" : "text-text-muted"
              }`}
              role="status"
            >
              <span
                aria-hidden="true"
                className={`size-2 rounded-full ${
                  isDirty ? "bg-amber-500" : "bg-emerald-500"
                }`}
              />
              {isSaving
                ? "Saving draft…"
                : isDirty
                  ? "Unsaved changes"
                  : "All changes saved"}
            </p>
          )}
          <div className="flex flex-wrap gap-2">
            <Button
              disabled={!canEdit || isSaving || !isDirty}
              onClick={() => void saveDraft()}
              variant="secondary"
            >
              {isSaving ? "Saving…" : "Save draft"}
            </Button>
            <Button
              disabled={isValidating || isPublishing || isDirty}
              onClick={() => void validateGraph()}
              title={isDirty ? "Save your changes before validation." : undefined}
              variant="secondary"
            >
              {isValidating && !isPublishing ? "Validating…" : "Validate"}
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
            <ul className="mt-3 space-y-2 text-sm">
              {validationResult.issues.map((issue, index) => {
                const stepIndex = validationStepIndex(issue.path);
                const targetNode =
                  stepIndex === null ? undefined : nodes[stepIndex];
                return (
                  <li
                    className="flex flex-col gap-2 rounded-control border border-red-200/70 bg-surface px-3 py-2 sm:flex-row sm:items-center sm:justify-between"
                    key={`${issue.code}-${issue.path}-${index}`}
                  >
                    <p>
                      <span className="font-medium">{issue.path}:</span>{" "}
                      {issue.message}
                    </p>
                    {targetNode && (
                      <Button
                        aria-label={`Inspect step ${targetNode.data.stepKey}`}
                        className="shrink-0"
                        onClick={() => {
                          setSelectedNodeId(targetNode.id);
                          setSelectedEdgeId(null);
                        }}
                        size="sm"
                        variant="secondary"
                      >
                        Inspect step
                      </Button>
                    )}
                  </li>
                );
              })}
            </ul>
          )}
        </div>
      )}

      {!canEdit && version.status !== "DRAFT" && (
        <p
          className="rounded-control border border-border-subtle bg-surface-raised px-4 py-3 text-sm text-text-secondary"
          role="note"
        >
          Published and retired workflow definitions are immutable.
        </p>
      )}

      <div className="grid gap-4 lg:grid-cols-[14rem_minmax(0,1fr)] xl:grid-cols-[15rem_minmax(0,1fr)_21rem]">
        <aside
          aria-label="Node palette"
          className="rounded-panel border border-border-subtle bg-surface p-4 shadow-card sm:p-5"
        >
          <div className="mb-4">
            <h3 className="text-sm font-semibold text-text-primary">
              Step palette
            </h3>
            <p className="mt-1 text-xs leading-5 text-text-muted">
              Choose a step to add it, or drag it onto the canvas.
            </p>
          </div>
          <div className="grid grid-cols-2 gap-2 sm:grid-cols-5 lg:grid-cols-1">
            {nodeTypes.map((type) => {
              const { description, icon: Icon } = stepTypeDetails[type];
              const startAlreadyExists =
                type === "START" &&
                nodes.some((node) => node.data.stepType === "START");
              return (
                <Button
                  aria-describedby={`palette-description-${type}`}
                  aria-label={type}
                  className="h-full min-h-24 flex-col items-start justify-start gap-2 whitespace-normal px-3 py-3 text-left"
                  disabled={!canEdit || startAlreadyExists}
                  draggable={canEdit && !startAlreadyExists}
                  key={type}
                  onClick={() => addNode(type)}
                  onDragStart={(event) => {
                    event.dataTransfer.setData(
                      "application/flowforge-step",
                      type,
                    );
                    event.dataTransfer.effectAllowed = "move";
                  }}
                  title={description}
                  variant="secondary"
                >
                  <span className="flex items-center gap-2">
                    <span
                      className={`grid size-7 shrink-0 place-items-center rounded-control border ${stepTone(type)}`}
                    >
                      <Icon aria-hidden="true" size={14} />
                    </span>
                    <span className="text-xs font-semibold">{type}</span>
                  </span>
                  <span
                    className="text-left text-[11px] font-normal leading-4 text-text-muted"
                    id={`palette-description-${type}`}
                  >
                    {description}
                  </span>
                </Button>
              );
            })}
          </div>
        </aside>

        <section
          aria-label="Workflow canvas"
          className="min-w-0 overflow-hidden rounded-panel border border-border-subtle bg-surface shadow-card"
          onDragOver={(event) => event.preventDefault()}
          onDrop={handleDrop}
        >
          <div className="flex flex-wrap items-center justify-between gap-3 border-b border-border-subtle px-4 py-3">
            <div>
              <h3 className="text-sm font-semibold text-text-primary">
                Canvas
              </h3>
              <p className="mt-0.5 text-xs text-text-muted">
                Connect steps to define the workflow path.
              </p>
            </div>
            <div className="flex items-center gap-3">
              <p className="hidden text-xs text-text-muted sm:block">
                {nodes.length} steps · {edges.length} transitions
              </p>
              <Button
                disabled={!canEdit || !canRemoveSelection}
                onClick={deleteSelection}
                size="sm"
                variant="danger"
              >
                Delete selected
              </Button>
            </div>
          </div>
          <div className="h-[58vh] min-h-[360px] sm:min-h-[420px] xl:h-[72vh]">
            <ReactFlow<WorkflowCanvasNode, WorkflowCanvasEdge>
              className="workflow-designer-flow"
              defaultEdgeOptions={{
                type: "smoothstep",
                markerEnd: {
                  type: MarkerType.ArrowClosed,
                  color: "rgb(var(--color-accent-primary-rgb))",
                },
                style: {
                  stroke: "rgb(var(--color-border-strong-rgb))",
                  strokeWidth: 1.75,
                },
              }}
              deleteKeyCode={canEdit ? ["Backspace", "Delete"] : null}
              edges={edges}
              fitView
              fitViewOptions={{ padding: 0.2 }}
              minZoom={0.25}
              maxZoom={2}
              nodes={canvasNodes}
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
                color="rgb(var(--color-border-strong-rgb) / 0.55)"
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

        <aside
          aria-label="Properties inspector"
          className="min-w-0 rounded-panel border border-border-subtle bg-surface p-4 shadow-card lg:col-span-2 xl:col-span-1"
          id="workflow-properties"
        >
          <div className="flex items-center justify-between gap-3 border-b border-border-subtle pb-3">
            <h3 className="text-sm font-semibold text-text-primary">
              Properties
            </h3>
            {selectedNode && (
              <Badge tone="neutral">
                {selectedNode.data.stepType}
              </Badge>
            )}
            {selectedEdge && <Badge tone="blue">Transition</Badge>}
          </div>
          {selectedNode ? (
            <div className="mt-4">
              {selectedNodeValidationIssues.length > 0 && (
                <div
                  className="mb-4 rounded-control border border-red-200 bg-red-50 px-3 py-2 text-xs text-red-800"
                  role="alert"
                >
                  <p className="font-semibold">
                    Backend validation for this step
                  </p>
                  <ul className="mt-2 list-disc space-y-1 pl-4">
                    {selectedNodeValidationIssues.map((issue, index) => (
                      <li key={`${issue.code}-${issue.path}-${index}`}>
                        {issue.message}
                      </li>
                    ))}
                  </ul>
                </div>
              )}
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
            <div className="mt-4 rounded-control border border-dashed border-border-strong bg-surface-raised px-4 py-5 text-center">
              <p className="text-sm font-medium text-text-secondary">
                Nothing selected
              </p>
              <p className="mt-1 text-xs leading-5 text-text-muted">
                Select a step or transition on the canvas to inspect its
                properties.
              </p>
            </div>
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
