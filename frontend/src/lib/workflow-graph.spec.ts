import { describe, expect, it } from "vitest";
import type { WorkflowVersionDetail } from "./workflow-api";
import {
  createWorkflowCanvasEdge,
  createWorkflowCanvasNode,
  isWorkflowCondition,
  removeWorkflowCanvasSelection,
  serializeWorkflowGraph,
  updateWorkflowCanvasNode,
  workflowVersionToGraph,
} from "./workflow-graph";

const draft: WorkflowVersionDetail = {
  id: "version-1",
  workflowId: "workflow-1",
  versionNumber: 1,
  status: "DRAFT",
  triggerType: "MANUAL",
  inputSchema: { type: "object" },
  definitionMetadata: { source: "test" },
  createdByMembershipId: "membership-1",
  publishedByMembershipId: null,
  publishedAt: null,
  createdAt: "2025-01-01T00:00:00Z",
  steps: [
    {
      id: "step-start-id",
      stepKey: "start",
      name: "Start",
      type: "START",
      configuration: {},
      positionX: 120,
      positionY: 100,
      createdAt: "2025-01-01T00:00:00Z",
    },
    {
      id: "step-end-id",
      stepKey: "end",
      name: "End",
      type: "END",
      configuration: {},
      positionX: 120,
      positionY: 340,
      createdAt: "2025-01-01T00:00:00Z",
    },
  ],
  transitions: [
    {
      id: "transition-1",
      sourceStepId: "step-start-id",
      sourceStepKey: "start",
      targetStepId: "step-end-id",
      targetStepKey: "end",
      condition: null,
      priority: 0,
      createdAt: "2025-01-01T00:00:00Z",
    },
  ],
};

describe("workflow graph serialization", () => {
  it("loads existing draft nodes and transitions into the canvas model", () => {
    const graph = workflowVersionToGraph(draft);

    expect(graph.nodes).toHaveLength(2);
    expect(graph.nodes[0]).toMatchObject({
      data: { stepKey: "start", stepType: "START" },
      position: { x: 120, y: 100 },
    });
    expect(graph.edges[0]).toMatchObject({
      source: graph.nodes[0].id,
      target: graph.nodes[1].id,
      data: {
        sourceStepKey: "start",
        targetStepKey: "end",
        condition: null,
        priority: 0,
      },
    });
  });

  it("creates supported nodes and rejects connections the backend cannot accept", () => {
    const start = createWorkflowCanvasNode("START", []);
    const task = createWorkflowCanvasNode("TASK", [start]);
    const end = createWorkflowCanvasNode("END", [start, task]);

    expect(task.data.configuration).toEqual({ key: "contextKey", value: "" });
    expect(
      createWorkflowCanvasEdge([start, task, end], [], start.id, start.id)
        .error,
    ).toBe("A step cannot transition to itself.");
    expect(
      createWorkflowCanvasEdge([start, task, end], [], end.id, task.id).error,
    ).toBe("END steps cannot have outgoing transitions.");

    const startToTask = createWorkflowCanvasEdge(
      [start, task, end],
      [],
      start.id,
      task.id,
    );
    expect(startToTask.edge?.data).toMatchObject({
      sourceStepKey: start.data.stepKey,
      targetStepKey: task.data.stepKey,
      priority: 0,
    });
  });

  it("updates node properties, removes connected transitions, and serializes the backend shape", () => {
    const graph = workflowVersionToGraph(draft);
    const condition = createWorkflowCanvasNode("CONDITION", graph.nodes);
    const nodes = [...graph.nodes, condition];
    const updatedNodes = updateWorkflowCanvasNode(
      nodes,
      condition.id,
      (node) => ({
        ...node,
        position: { x: 260.126, y: 160.257 },
        data: {
          ...node.data,
          name: "Check amount",
          stepKey: "checkAmount",
        },
      }),
    );
    const serialized = serializeWorkflowGraph(draft, updatedNodes, graph.edges);

    expect(serialized).toMatchObject({
      triggerType: "MANUAL",
      inputSchema: { type: "object" },
      definitionMetadata: { source: "test" },
      transitions: [
        {
          sourceStepKey: "start",
          targetStepKey: "end",
          condition: null,
          priority: 0,
        },
      ],
    });
    expect(serialized.steps).toContainEqual(
      expect.objectContaining({
        stepKey: "checkAmount",
        name: "Check amount",
        type: "CONDITION",
        positionX: 260.13,
        positionY: 160.26,
      }),
    );

    const connected = removeWorkflowCanvasSelection(
      updatedNodes,
      graph.edges,
      graph.nodes[0].id,
      null,
    );
    expect(connected.nodes).not.toContainEqual(graph.nodes[0]);
    expect(connected.edges).toHaveLength(0);
  });

  it("connects multiple routes only from condition steps and assigns unique priorities", () => {
    const condition = createWorkflowCanvasNode("CONDITION", []);
    const first = createWorkflowCanvasNode("TASK", [condition]);
    const second = createWorkflowCanvasNode("END", [condition, first]);
    const nodes = [condition, first, second];
    const firstRoute = createWorkflowCanvasEdge(
      nodes,
      [],
      condition.id,
      first.id,
    );
    const secondRoute = createWorkflowCanvasEdge(
      nodes,
      firstRoute.edge ? [firstRoute.edge] : [],
      condition.id,
      second.id,
    );

    expect(firstRoute.edge?.data?.priority).toBe(0);
    expect(secondRoute.edge?.data?.priority).toBe(1);
    const taskRoute = createWorkflowCanvasEdge(
      nodes,
      [],
      first.id,
      second.id,
    );
    const anotherEnd = createWorkflowCanvasNode("END", [...nodes, second]);
    expect(
      createWorkflowCanvasEdge(
        [...nodes, anotherEnd],
        taskRoute.edge ? [taskRoute.edge] : [],
        first.id,
        anotherEnd.id,
      ).error,
    ).toBe("Only CONDITION steps can have multiple outgoing transitions.");
  });

  it("accepts only backend-compatible condition objects", () => {
    expect(
      isWorkflowCondition({
        path: "request.amount",
        operator: "GREATER_THAN",
        value: 100,
      }),
    ).toBe(true);
    expect(isWorkflowCondition({ path: "request.amount", operator: "EXISTS" })).toBe(
      true,
    );
    expect(
      isWorkflowCondition({
        path: "request.amount",
        operator: "EXISTS",
        value: true,
      }),
    ).toBe(false);
    expect(
      isWorkflowCondition({
        path: "request.amount",
        operator: "UNKNOWN",
        value: 1,
      }),
    ).toBe(false);
  });

  it("serializes conditional routes with the backend condition contract", () => {
    const graph = workflowVersionToGraph(draft);
    const initialEdge = graph.edges[0];
    if (!initialEdge?.data) {
      throw new Error("The draft transition did not load onto the graph.");
    }
    const conditionalEdge = {
      ...initialEdge,
      data: {
        ...initialEdge.data,
        condition: {
          path: "request.status",
          operator: "EQUALS",
          value: "READY",
        },
        priority: 2,
      },
    };

    expect(
      serializeWorkflowGraph(draft, graph.nodes, [conditionalEdge]).transitions,
    ).toEqual([
      {
        sourceStepKey: "start",
        targetStepKey: "end",
        condition: {
          path: "request.status",
          operator: "EQUALS",
          value: "READY",
        },
        priority: 2,
      },
    ]);
  });
});
