import { useMutation } from "@tanstack/react-query";
import type {
  DefaultError,
  UseMutationOptions,
  UseMutationResult,
} from "@tanstack/react-query";
import { useRef } from "react";
import {
  getSessionGeneration,
  isSessionGenerationCurrent,
} from "./session-cache";

export function useSessionMutation<
  TData = unknown,
  TError = DefaultError,
  TVariables = void,
  TContext = unknown,
>(
  options: UseMutationOptions<
    TData,
    TError,
    TVariables,
    TContext
  >,
): UseMutationResult<TData, TError, TVariables, TContext> {
  const sessionGeneration = useRef(getSessionGeneration()).current;

  return useMutation<TData, TError, TVariables, TContext>({
    ...options,
    onSuccess: (...args) => {
      if (isSessionGenerationCurrent(sessionGeneration)) {
        return options.onSuccess?.(...args);
      }
    },
    onError: (...args) => {
      if (isSessionGenerationCurrent(sessionGeneration)) {
        return options.onError?.(...args);
      }
    },
    onSettled: (...args) => {
      if (isSessionGenerationCurrent(sessionGeneration)) {
        return options.onSettled?.(...args);
      }
    },
  });
}
