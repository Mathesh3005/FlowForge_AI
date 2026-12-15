import { useRef, useState, type FormEvent } from "react";
import { Button } from "../ui";
import {
  askWorkflowAiAssistant,
  type WorkflowAiAssistantResponse,
} from "../../lib/workflow-api";
import { getWorkflowErrorMessage } from "../../lib/workflow-errors";

interface WorkflowAiAssistantProps {
  tenantId: string;
  workflowId: string;
  workflowName: string;
  versionId: string;
  versionNumber: number;
}

interface ConversationMessage {
  id: number;
  question: string;
  response: WorkflowAiAssistantResponse | null;
}

export function WorkflowAiAssistant({
  tenantId,
  workflowId,
  workflowName,
  versionId,
  versionNumber,
}: WorkflowAiAssistantProps) {
  const [isOpen, setIsOpen] = useState(false);
  const [question, setQuestion] = useState("");
  const [messages, setMessages] = useState<ConversationMessage[]>([]);
  const [isPending, setIsPending] = useState(false);
  const [errorMessage, setErrorMessage] = useState<string>();
  const messageSequence = useRef(0);
  const pendingRequest = useRef(false);

  async function submitQuestion(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const submittedQuestion = question.trim();
    if (!submittedQuestion || pendingRequest.current) return;

    pendingRequest.current = true;
    const messageId = messageSequence.current++;
    setMessages((current) => [
      ...current,
      { id: messageId, question: submittedQuestion, response: null },
    ]);
    setQuestion("");
    setErrorMessage(undefined);
    setIsPending(true);

    try {
      const response = await askWorkflowAiAssistant(tenantId, workflowId, {
        question: submittedQuestion,
        versionId,
      });
      setMessages((current) =>
        current.map((message) =>
          message.id === messageId ? { ...message, response } : message,
        ),
      );
    } catch (error) {
      setQuestion(submittedQuestion);
      setErrorMessage(
        getWorkflowErrorMessage(
          error,
          "The AI assistant could not answer right now. Try again shortly.",
        ),
      );
    } finally {
      pendingRequest.current = false;
      setIsPending(false);
    }
  }

  return (
    <section className="rounded-panel border border-slate-200 bg-white p-5 shadow-card sm:p-6">
      <div className="flex flex-col gap-3 sm:flex-row sm:items-center sm:justify-between">
        <div>
          <h3 className="text-base font-semibold text-slate-900">AI Assistant</h3>
          <p className="mt-1 text-sm text-slate-600">
            Ask about {workflowName}, version {versionNumber}.
          </p>
        </div>
        <Button
          aria-controls="workflow-ai-assistant-panel"
          aria-expanded={isOpen}
          onClick={() => setIsOpen((open) => !open)}
          variant="secondary"
        >
          {isOpen ? "Close assistant" : "Ask AI Assistant"}
        </Button>
      </div>

      {isOpen && (
        <div
          className="mt-5 space-y-4 border-t border-slate-200 pt-5"
          id="workflow-ai-assistant-panel"
        >
          <p className="rounded-control bg-slate-50 px-4 py-3 text-sm text-slate-600" role="note">
            Answers are AI-generated using the selected workflow definition only. Runtime history, execution
            results, and completed approvals are not available to the assistant.
          </p>

          {messages.length === 0 ? (
            <p className="text-sm text-slate-500">
              Ask a question about the steps or transitions in this version.
            </p>
          ) : (
            <ol aria-label="AI Assistant conversation" className="space-y-4">
              {messages.map((message) => (
                <li
                  className="space-y-3 rounded-control border border-slate-200 p-4"
                  key={message.id}
                >
                  <div>
                    <p className="text-xs font-semibold uppercase tracking-wide text-slate-500">
                      You
                    </p>
                    <p className="mt-1 whitespace-pre-wrap text-sm text-slate-800">
                      {message.question}
                    </p>
                  </div>
                  {message.response ? (
                    <AssistantAnswer response={message.response} />
                  ) : isPending && message.id === messageSequence.current - 1 ? (
                    <p className="text-sm text-slate-500" role="status">
                      Thinking about version {versionNumber}…
                    </p>
                  ) : null}
                </li>
              ))}
            </ol>
          )}

          {errorMessage && (
            <p className="text-sm text-red-700" role="alert">
              {errorMessage}
            </p>
          )}

          <form className="space-y-3" onSubmit={(event) => void submitQuestion(event)}>
            <label
              className="block text-sm font-medium text-slate-700"
              htmlFor="workflow-ai-assistant-question"
            >
              Your question
            </label>
            <textarea
              className="min-h-24 w-full rounded-control border border-slate-300 px-3 py-2 text-sm text-slate-900 focus:border-brand-500 focus:outline-none focus:ring-2 focus:ring-brand-100 disabled:bg-slate-50"
              disabled={isPending}
              id="workflow-ai-assistant-question"
              maxLength={4000}
              onChange={(event) => setQuestion(event.target.value)}
              placeholder="What happens if the approval is rejected?"
              value={question}
            />
            <div className="flex flex-col gap-2 sm:flex-row sm:items-center sm:justify-between">
              <p className="text-xs text-slate-500">Questions are limited to 4,000 characters.</p>
              <Button disabled={isPending || !question.trim()} type="submit">
                {isPending ? "Sending…" : "Ask assistant"}
              </Button>
            </div>
          </form>
        </div>
      )}
    </section>
  );
}

function AssistantAnswer({ response }: { response: WorkflowAiAssistantResponse }) {
  return (
    <div className="space-y-3 border-l-2 border-border-subtle pl-3">
      <div>
        <p className="text-xs font-semibold uppercase tracking-wide text-brand-700">
          AI Assistant
        </p>
        <p className="mt-1 whitespace-pre-wrap text-sm text-slate-800">{response.answer}</p>
      </div>
      {response.keyPoints.length > 0 && (
        <div>
          <p className="text-xs font-semibold uppercase tracking-wide text-slate-500">
            Key points
          </p>
          <ul className="mt-1 list-disc space-y-1 pl-5 text-sm text-slate-700">
            {response.keyPoints.map((point, index) => (
              <li key={`${point}-${index}`}>{point}</li>
            ))}
          </ul>
        </div>
      )}
      {response.referencedStepKeys.length > 0 && (
        <div className="flex flex-wrap items-center gap-2 text-xs text-slate-500">
          <span>Referenced steps:</span>
          {response.referencedStepKeys.map((stepKey) => (
            <code
              className="rounded bg-slate-100 px-2 py-1 font-mono text-slate-700"
              key={stepKey}
            >
              {stepKey}
            </code>
          ))}
        </div>
      )}
      {response.limitations.length > 0 && (
        <div className="text-xs text-slate-500">
          <p className="font-medium">Limitations</p>
          <ul className="mt-1 list-disc space-y-1 pl-5">
            {response.limitations.map((limitation, index) => (
              <li key={`${limitation}-${index}`}>{limitation}</li>
            ))}
          </ul>
        </div>
      )}
    </div>
  );
}
