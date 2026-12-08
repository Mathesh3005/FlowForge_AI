package com.flowforge.backend.workflow.dto;

import java.util.List;

public record WorkflowAiFailureExplanationResponse(WorkflowExecutionEvidenceResponse evidence,
                                                   String explanation, List<String> confirmedFacts,
                                                   List<String> possibleCauses,
                                                   List<String> correctiveSuggestions,
                                                   List<String> referencedEvidenceIds,
                                                   List<String> limitations) {
    public WorkflowAiFailureExplanationResponse {
        confirmedFacts = List.copyOf(confirmedFacts);
        possibleCauses = List.copyOf(possibleCauses);
        correctiveSuggestions = List.copyOf(correctiveSuggestions);
        referencedEvidenceIds = List.copyOf(referencedEvidenceIds);
        limitations = List.copyOf(limitations);
    }
}
