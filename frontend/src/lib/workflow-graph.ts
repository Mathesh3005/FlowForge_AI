import {
  MarkerType,
  type Edge,
  type Node,
  type XYPosition,
} from "@xyflow/react";
import type {
  WorkflowDefinitionUpdateRequest,
  WorkflowStepType,
  WorkflowVersionDetail,
} from "./workflow-api";

export interface WorkflowCanvasNodeData {
  [key: string]: unknown;
  stepKey: string;
  name: string;
  stepType: WorkflowStepType;
  configuration: Record<string, unknown>;
}

export interface WorkflowCanvasEdgeData {
  [key: string]: unknown;
  sourceStepKey: string;
  targetStepKey: string;
  condition: Record<string, unknown> | null;
  priority: number;
}

export type WorkflowCanvasNode = Node<WorkflowCanvasNodeData, "workflowStep">;
export type WorkflowCanvasEdge = Edge<WorkflowCanvasEdgeData>;

const conditionOperators = new Set([
  "EQUALS",
  "NOT_EQUALS",
  "GREATER_THAN",
  "GREATER_THAN_OR_EQUAL",
  "LESS_THAN",
  "LESS_THAN_OR_EQUAL",
  "CONTAINS",
  "EXISTS",
]);

export function isWorkflowCondition(
  value: unknown,
): value is Record<string, unknown> {
  if (
    typeof value !== "object" ||
    value === null ||
    Array.isArray(value)
  ) {
    return false;
  }
  const condition = value as Record<string, unknown>;
  const { path, operator } = condition;
  if (
    typeof path !== "string" ||
    path.length > 200 ||
    !/^[A-Za-z][A-Za-z0-9_]*(\.[A-Za-z][A-Za-z0-9_]*)*$/.test(path) ||
    typeof operator !== "string" ||
    !conditionOperators.has(operator)
  ) {
    return false;
  }
  const expectedKeys = operator === "EXISTS" ? ["path", "operator"] : ["path", "operator", "value"];
  if (
    Object.keys(condition).length !== expectedKeys.length ||
    !expectedKeys.every((key) =>
      Object.prototype.hasOwnProperty.call(condition, key),
    )
  ) {
    return false;
  }
  if (operator === "EXISTS") return true;
  const conditionValue = condition.value;
  return (
    typeof conditionValue === "string" ||
    typeof conditionValue === "number" ||
    typeof conditionValue === "boolean"
  );
}

function defaultConfiguration(
  type: WorkflowStepType,
): Record<string, unknown> {
  if (type === "TASK") return { key: "contextKey", value: "" };
  if (type === "APPROVAL") {
    return {
      assigneeStrategy: "REQUESTER_MANAGER",
      selfApprovalAllowed: false,
    };
  }
  return {};
}

function defaultName(type: WorkflowStepType): string {
  if (type === "START") return "Start";
  if (type === "TASK") return "New task";
  if (type === "CONDITION") return "New condition";
  if (type === "APPROVAL") return "New approval";
  return "End";
}

function edgeLabel(
  condition: Record<string, unknown> | null,
): string | undefined {
  if (!condition) return undefined;
  const path = typeof condition.path === "string" ? condition.path : "Condition";
  const operator =
    typeof condition.operator === "string" ? condition.operator : "";
  return `${path} ${operator}`.trim();
}

export function workflowVersionToGraph(version: WorkflowVersionDetail): {
  nodes: WorkflowCanvasNode[];
  edges: WorkflowCanvasEdge[];
} {
  const stepIds = new Map<string, string>();
  const nodes = version.steps.map((step, index) => {
    const id = `canvas-node-${index + 1}`;
    stepIds.set(step.stepKey, id);
    return {
      id,
      type: "workflowStep" as const,
      position: {
        x: step.positionX ?? 120 + (index % 3) * 260,
        y: step.positionY ?? 100 + Math.floor(index / 3) * 180,
      },
      data: {
        stepKey: step.stepKey,
        name: step.name,
        stepType: step.type,
        configuration: step.configuration,
      },
    };
  });
  const edges = version.transitions.map((transition, index) => ({
    id: `canvas-edge-${transition.id || index + 1}`,
    source: stepIds.get(transition.sourceStepKey ?? "") ??
      `missing-source-${transition.sourceStepKey ?? index}`,
    target: stepIds.get(transition.targetStepKey ?? "") ??
      `missing-target-${transition.targetStepKey ?? index}`,
    type: "smoothstep",
    markerEnd: { type: MarkerType.ArrowClosed },
    label: edgeLabel(transition.condition),
    data: {
      sourceStepKey: transition.sourceStepKey ?? "",
      targetStepKey: transition.targetStepKey ?? "",
      condition: transition.condition,
      priority: transition.priority,
    },
  }));
  return { nodes, edges };
}

export function createWorkflowCanvasNode(
  type: WorkflowStepType,
  nodes: WorkflowCanvasNode[],
  position?: XYPosition,
): WorkflowCanvasNode {
  let suffix = nodes.length + 1;
  while (
    nodes.some(
      (node) =>
        node.data.stepKey === `step-${suffix}` ||
        node.id === `canvas-node-${suffix}`,
    )
  ) {
    suffix += 1;
  }
  return {
    id: `canvas-node-${suffix}`,
    type: "workflowStep",
    position:
      position ?? {
        x: 120 + ((suffix - 1) % 3) * 260,
        y: 100 + Math.floor((suffix - 1) / 3) * 180,
      },
    data: {
      stepKey: `step-${suffix}`,
      name: defaultName(type),
      stepType: type,
      configuration: defaultConfiguration(type),
    },
  };
}

export function createWorkflowCanvasEdge(
  nodes: WorkflowCanvasNode[],
  edges: WorkflowCanvasEdge[],
  source: string,
  target: string,
): { edge?: WorkflowCanvasEdge; error?: string } {
  const sourceNode = nodes.find((node) => node.id === source);
  const targetNode = nodes.find((node) => node.id === target);
  if (!sourceNode || !targetNode) {
    return { error: "Select two existing steps to create a transition." };
  }
  if (source === target) {
    return { error: "A step cannot transition to itself." };
  }
  if (sourceNode.data.stepType === "END") {
    return { error: "END steps cannot have outgoing transitions." };
  }
  if (targetNode.data.stepType === "START") {
    return { error: "The START step cannot have incoming transitions." };
  }
  if (
    sourceNode.data.stepType !== "CONDITION" &&
    edges.some((edge) => edge.source === source)
  ) {
    return {
      error: "Only CONDITION steps can have multiple outgoing transitions.",
    };
  }
  if (
    edges.some((edge) => edge.source === source && edge.target === target)
  ) {
    return { error: "A transition already connects these steps." };
  }

  const sourceEdges = edges.filter((edge) => edge.source === source);
  const priority =
    sourceEdges.length === 0
      ? 0
      : Math.max(...sourceEdges.map((edge) => edge.data?.priority ?? -1)) + 1;
  const edge: WorkflowCanvasEdge = {
    id: `canvas-edge-${source}-${target}-${edges.length + 1}`,
    source,
    target,
    type: "smoothstep",
    markerEnd: { type: MarkerType.ArrowClosed },
    data: {
      sourceStepKey: sourceNode.data.stepKey,
      targetStepKey: targetNode.data.stepKey,
      condition: null,
      priority,
    },
  };
  return { edge };
}

export function removeWorkflowCanvasSelection(
  nodes: WorkflowCanvasNode[],
  edges: WorkflowCanvasEdge[],
  selectedNodeId: string | null,
  selectedEdgeId: string | null,
): { nodes: WorkflowCanvasNode[]; edges: WorkflowCanvasEdge[] } {
  if (selectedNodeId) {
    return {
      nodes: nodes.filter((node) => node.id !== selectedNodeId),
      edges: edges.filter(
        (edge) =>
          edge.source !== selectedNodeId && edge.target !== selectedNodeId,
      ),
    };
  }
  if (selectedEdgeId) {
    return {
      nodes,
      edges: edges.filter((edge) => edge.id !== selectedEdgeId),
    };
  }
  return { nodes, edges };
}

export function updateWorkflowCanvasNode(
  nodes: WorkflowCanvasNode[],
  nodeId: string,
  update: (node: WorkflowCanvasNode) => WorkflowCanvasNode,
): WorkflowCanvasNode[] {
  return nodes.map((node) => (node.id === nodeId ? update(node) : node));
}

export function serializeWorkflowGraph(
  version: WorkflowVersionDetail,
  nodes: WorkflowCanvasNode[],
  edges: WorkflowCanvasEdge[],
): WorkflowDefinitionUpdateRequest {
  const stepKeysById = new Map(
    nodes.map((node) => [node.id, node.data.stepKey]),
  );
  return {
    triggerType: version.triggerType,
    inputSchema: version.inputSchema,
    definitionMetadata: version.definitionMetadata,
    steps: nodes.map((node) => ({
      stepKey: node.data.stepKey,
      name: node.data.name,
      type: node.data.stepType,
      configuration: node.data.configuration,
      positionX: Math.round(node.position.x * 100) / 100,
      positionY: Math.round(node.position.y * 100) / 100,
    })),
    transitions: edges.map((edge) => ({
      sourceStepKey:
        stepKeysById.get(edge.source) ?? edge.data?.sourceStepKey ?? "",
      targetStepKey:
        stepKeysById.get(edge.target) ?? edge.data?.targetStepKey ?? "",
      condition: edge.data?.condition ?? null,
      priority: edge.data?.priority ?? 0,
    })),
  };
}
