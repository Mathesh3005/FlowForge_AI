import { useQuery } from "@tanstack/react-query";
import { useMemo, useState } from "react";
import { useSessionMutation } from "../../app/session-mutation";
import { Button, ErrorState, LoadingState } from "../ui";
import { getWorkflowErrorMessage } from "../../lib/workflow-errors";
import {
  getWorkflowAnalytics,
  optimizeWorkflow,
  type WorkflowAnalyticsParams,
  type WorkflowAnalyticsResponse,
  type WorkflowVersionSummary,
} from "../../lib/workflow-api";

interface Props {
  tenantId: string;
  workflowId: string;
  versions: WorkflowVersionSummary[];
  canReadAnalytics: boolean;
}

function defaultDates() {
  const end = new Date();
  end.setUTCHours(0, 0, 0, 0);
  const start = new Date(end);
  start.setUTCDate(start.getUTCDate() - 29);
  return { from: start.toISOString().slice(0, 10), to: end.toISOString().slice(0, 10) };
}

function analyticsParams(from: string, to: string, versionId: string, page: number): WorkflowAnalyticsParams {
  const exclusiveEnd = new Date(`${to}T00:00:00.000Z`);
  exclusiveEnd.setUTCDate(exclusiveEnd.getUTCDate() + 1);
  return {
    from: `${from}T00:00:00.000Z`,
    to: exclusiveEnd.toISOString(),
    ...(versionId ? { versionId } : {}),
    page,
    size: 20,
  };
}

function duration(ms: number | null) {
  if (ms === null) return "—";
  return ms < 60_000 ? `${(ms / 1_000).toFixed(1)} s` : `${(ms / 60_000).toFixed(1)} min`;
}

function Metric({ label, value, note }: { label: string; value: string; note?: string }) {
  return <div className="rounded-control border border-slate-200 bg-slate-50 p-3">
    <dt className="text-xs font-medium uppercase tracking-wide text-slate-500">{label}</dt>
    <dd className="mt-1 text-lg font-semibold text-slate-900">{value}</dd>
    {note ? <p className="mt-1 text-xs text-slate-500">{note}</p> : null}
  </div>;
}

function Metrics({ data }: { data: WorkflowAnalyticsResponse }) {
  const durationMetrics = data.workflowDuration;
  return <div className="space-y-5">
    <div className="grid grid-cols-1 gap-3 sm:grid-cols-2 xl:grid-cols-4">
      <Metric label="Average completed duration" value={duration(durationMetrics.averageMs)} note={`${durationMetrics.sampleCount} completed samples`} />
      <Metric label="Minimum / maximum" value={`${duration(durationMetrics.minimumMs)} / ${duration(durationMetrics.maximumMs)}`} />
      <Metric label="Completion rate" value={data.outcomeRates.completionRate === null ? "—" : `${(data.outcomeRates.completionRate * 100).toFixed(1)}%`} note={`${data.sampleCounts.completed} completed · ${data.outcomeRates.terminalCount} terminal`} />
      <Metric label="Failure rate" value={data.outcomeRates.failureRate === null ? "—" : `${(data.outcomeRates.failureRate * 100).toFixed(1)}%`} note={`${data.sampleCounts.failed} failed · ${data.sampleCounts.cancelled} cancelled`} />
    </div>
    <div className="grid grid-cols-2 gap-3 sm:grid-cols-4">
      <Metric label="Executions" value={String(data.sampleCounts.totalExecutions)} />
      <Metric label="Active executions" value={String(data.sampleCounts.active)} />
      <Metric label="Approval decision wait" value={duration(data.approvalMetrics.averageDecisionWaitMs)} note={`${data.approvalMetrics.decisionCount} decisions; cancelled excluded`} />
      <Metric label="Pending approval age" value={duration(data.approvalMetrics.averagePendingAgeMs)} note={`${data.approvalMetrics.pendingCount} pending; censored`} />
    </div>
    {data.sampleCounts.totalExecutions === 0 ? <p className="rounded-control bg-slate-50 p-4 text-sm text-slate-600" role="status">No executions match these filters.</p> : null}
    {data.sampleCounts.totalExecutions > 0 && data.sampleCounts.totalExecutions < 3 ? <p className="rounded-control border border-amber-200 bg-amber-50 p-4 text-sm text-amber-900" role="status">Insufficient sample: AI analysis is withheld until at least three executions are available.</p> : null}
    <div>
      <h4 className="text-sm font-semibold text-slate-900">Step performance by pinned version</h4>
      {data.stepMetrics.content.length === 0 ? <p className="mt-2 text-sm text-slate-500">No step metrics are available.</p> :
        <div className="mt-3 overflow-x-auto rounded-control border border-slate-200">
          <table className="min-w-[900px] w-full divide-y divide-slate-200 text-left text-sm">
            <thead className="bg-slate-50 text-xs uppercase text-slate-500"><tr>
              <th className="px-3 py-2">Version / step</th><th className="px-3 py-2">Elapsed</th><th className="px-3 py-2">Attempt processing</th><th className="px-3 py-2">Failed / timed out</th><th className="px-3 py-2">Retries</th><th className="px-3 py-2">Approval wait</th>
            </tr></thead>
            <tbody className="divide-y divide-slate-100">{data.stepMetrics.content.map((step) => <tr key={step.metricId}>
              <th className="px-3 py-3 font-medium text-slate-800"><span className="block text-xs text-slate-500">Version {step.versionNumber}</span><span className="block">{step.stepName}</span><code className="text-xs text-slate-500">{step.stepKey} · {step.stepType}</code></th>
              <td className="px-3 py-3">{duration(step.averageLogicalElapsedMs)} ({step.logicalElapsedSampleCount})</td>
              <td className="px-3 py-3">{duration(step.averageAttemptProcessingMs)} ({step.attemptProcessingSampleCount})</td>
              <td className="px-3 py-3">{step.failedAttemptCount} / {step.timedOutAttemptCount}</td>
              <td className="px-3 py-3">{step.retryCount}</td>
              <td className="px-3 py-3">{duration(step.averageApprovalDecisionWaitMs)} ({step.pendingApprovalCount} pending)</td>
            </tr>)}</tbody>
          </table>
        </div>}
    </div>
    <div>
      <h4 className="text-sm font-semibold text-slate-900">Execution trends · {data.window.trendInterval} buckets</h4>
      {data.executionTrends.length === 0 ? <p className="mt-2 text-sm text-slate-500">No trend buckets are available.</p> :
        <ul className="mt-2 grid grid-cols-1 gap-2 sm:grid-cols-2 xl:grid-cols-3">{data.executionTrends.map((bucket) => <li className="rounded-control border border-slate-200 p-3 text-sm" key={bucket.metricId}>
          <p className="font-medium">{new Date(bucket.bucketStart).toLocaleDateString()}</p>
          <p className="text-slate-600">{bucket.launched} launched · {bucket.completed} completed · {bucket.failed} failed · {bucket.cancelled} cancelled · {bucket.active} active</p>
        </li>)}</ul>}
    </div>
    <ul className="list-disc space-y-1 pl-5 text-xs text-slate-500">{data.limitations.map((limitation) => <li key={limitation}>{limitation}</li>)}</ul>
  </div>;
}

export function WorkflowOptimizationPanel({ tenantId, workflowId, versions, canReadAnalytics }: Props) {
  const dates = useMemo(defaultDates, []);
  const [from, setFrom] = useState(dates.from);
  const [to, setTo] = useState(dates.to);
  const [versionId, setVersionId] = useState("");
  const [question, setQuestion] = useState("");
  const [lastQuestion, setLastQuestion] = useState("");
  const [analyses, setAnalyses] = useState<Array<{ question: string; result: Awaited<ReturnType<typeof optimizeWorkflow>> }>>([]);
  const [page, setPage] = useState(0);
  const params = useMemo(() => analyticsParams(from, to, versionId, page), [from, to, versionId, page]);
  const analyticsQuery = useQuery({
    queryKey: ["workflow-analytics", tenantId, workflowId, params],
    queryFn: () => getWorkflowAnalytics(tenantId, workflowId, params),
    enabled: canReadAnalytics,
    retry: false,
  });
  const aiMutation = useSessionMutation({
    mutationFn: (q: string) => optimizeWorkflow(tenantId, workflowId, { ...params, question: q }),
    onSuccess: (result, q) => { setAnalyses((current) => [...current, { question: q, result }]); setQuestion(""); setLastQuestion(""); },
    onError: (_error, q) => setLastQuestion(q),
  });
  function submit(q: string) {
    const normalized = q.trim();
    if (!normalized || aiMutation.isPending || !canReadAnalytics) return;
    setLastQuestion(normalized);
    aiMutation.mutate(normalized);
  }
  const queryError = analyticsQuery.isError ? getWorkflowErrorMessage(analyticsQuery.error, "Workflow analytics could not be loaded.") : "";
  const aiError = aiMutation.isError ? getWorkflowErrorMessage(aiMutation.error, "AI optimization is temporarily unavailable.") : "";

  return <section aria-labelledby="workflow-optimization-title" className="space-y-5 rounded-panel border border-slate-200 bg-white p-5 shadow-card sm:p-6">
    <div><h3 className="text-base font-semibold text-slate-900" id="workflow-optimization-title">Workflow optimization</h3>
      <p className="mt-1 text-sm text-slate-600">Measured metrics come from persisted records. AI observations and hypotheses are informational only; they cannot modify or execute workflows.</p></div>
    {!canReadAnalytics ? <p className="rounded-control border border-amber-200 bg-amber-50 px-4 py-3 text-sm text-amber-900" role="note">Workflow analytics require WORKFLOW_RUN_READ permission.</p> : <>
      <div className="grid grid-cols-1 gap-3 sm:grid-cols-3">
        <label className="text-sm font-medium text-slate-700">From<input aria-label="Analytics from date" className="mt-1 block w-full rounded-control border border-slate-300 px-3 py-2" type="date" value={from} onChange={(event) => { setFrom(event.target.value); setPage(0); }} /></label>
        <label className="text-sm font-medium text-slate-700">To<input aria-label="Analytics to date" className="mt-1 block w-full rounded-control border border-slate-300 px-3 py-2" type="date" value={to} onChange={(event) => { setTo(event.target.value); setPage(0); }} /></label>
        <label className="text-sm font-medium text-slate-700">Workflow version<select aria-label="Analytics version" className="mt-1 block w-full rounded-control border border-slate-300 bg-white px-3 py-2" value={versionId} onChange={(event) => { setVersionId(event.target.value); setPage(0); }}>
          <option value="">All pinned versions</option>{versions.map((version) => <option key={version.id} value={version.id}>Version {version.versionNumber} · {version.status}</option>)}
        </select></label>
      </div>
      {analyticsQuery.isPending ? <LoadingState label="Calculating workflow metrics…" /> : null}
      {analyticsQuery.isError ? <ErrorState description={queryError} onRetry={() => void analyticsQuery.refetch()} title="Analytics unavailable" /> : null}
      {analyticsQuery.data ? <Metrics data={analyticsQuery.data} /> : null}
      {analyticsQuery.data && analyticsQuery.data.stepMetrics.totalPages > 1 ? <div className="flex items-center justify-between border-t border-slate-200 pt-3 text-sm">
        <p>Page {page + 1} of {analyticsQuery.data.stepMetrics.totalPages}</p><div className="flex gap-2">
          <Button disabled={page === 0} onClick={() => setPage((value) => Math.max(0, value - 1))} variant="secondary">Previous</Button>
          <Button disabled={!analyticsQuery.data.stepMetrics.hasNext} onClick={() => setPage((value) => value + 1)} variant="secondary">Next</Button>
        </div></div> : null}
      {analyses.map(({ question: asked, result }, index) => <article className="space-y-3 rounded-control border border-border-subtle bg-brand-50 p-4" key={`${index}-${asked}`}>
        <h4 className="text-sm font-semibold text-accent-primary">AI optimization analysis</h4><p className="text-xs text-slate-500">Question: {asked}</p><p className="text-sm leading-6 text-slate-800">{result.ai.summary}</p>
        {result.ai.bottlenecks.length ? <div><h5 className="text-xs font-semibold uppercase text-slate-600">Observed bottlenecks · measured patterns</h5><ul className="mt-1 list-disc pl-5 text-sm">{result.ai.bottlenecks.map((item, i) => <li key={`${i}-${item.observation}`}>{item.observation}<Refs refs={item.metricRefs} /></li>)}</ul></div> : null}
        {result.ai.hypotheses.length ? <div><h5 className="text-xs font-semibold uppercase text-amber-800">Hypotheses · possible causes, not confirmed</h5><ul className="mt-1 list-disc pl-5 text-sm">{result.ai.hypotheses.map((item, i) => <li key={`${i}-${item.hypothesis}`}>{item.hypothesis}<Refs refs={item.metricRefs} /></li>)}</ul></div> : null}
        {result.ai.recommendations.length ? <div><h5 className="text-xs font-semibold uppercase text-slate-600">Recommendations · informational only</h5><ul className="mt-1 list-disc space-y-2 pl-5 text-sm">{result.ai.recommendations.map((item, i) => <li key={`${i}-${item.suggestion}`}>{item.suggestion}<Refs refs={item.metricRefs} />{item.limitations.length ? <span className="block text-xs text-slate-500">Limitations: {item.limitations.join("; ")}</span> : null}</li>)}</ul></div> : null}
        {result.ai.limitations.length ? <p className="text-xs text-slate-500">Limitations: {result.ai.limitations.join("; ")}</p> : null}
      </article>)}
      {aiError ? <div className="space-y-2" role="alert"><p className="text-sm text-red-700">{aiError}</p><Button disabled={aiMutation.isPending} onClick={() => submit(lastQuestion)} variant="secondary">Retry AI analysis</Button></div> : null}
      <form className="space-y-3 border-t border-slate-200 pt-4" onSubmit={(event) => { event.preventDefault(); submit(question); }}>
        <label className="block text-sm font-medium text-slate-800" htmlFor="workflow-optimization-question">Ask for an optimization analysis (optional)</label>
        <textarea className="min-h-20 w-full rounded-control border border-slate-300 px-3 py-2 text-sm text-slate-900 disabled:bg-slate-50" disabled={aiMutation.isPending} id="workflow-optimization-question" maxLength={2_000} value={question} onChange={(event) => setQuestion(event.target.value)} placeholder="Which step patterns should we investigate?" />
        <div className="flex flex-wrap items-center justify-between gap-3"><p className="text-xs text-slate-500">AI analysis uses aggregate metrics only and never changes or runs workflows.</p><Button disabled={aiMutation.isPending || !analyticsQuery.data || analyticsQuery.data.sampleCounts.totalExecutions < 3} type="submit">{aiMutation.isPending ? "Analyzing…" : "Analyze optimizations"}</Button></div>
      </form>
      {aiMutation.isPending ? <p className="text-sm text-slate-600" role="status">Preparing evidence-based recommendations…</p> : null}
    </>}
  </section>;
}

function Refs({ refs }: { refs: string[] }) {
  return refs.length ? <span className="mt-1 flex flex-wrap gap-1">{refs.map((ref) => <code className="rounded bg-white px-1.5 py-0.5 font-mono text-xs" key={ref}>{ref}</code>)}</span> : null;
}
