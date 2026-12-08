package com.flowforge.backend.workflow.dto;

import java.util.List;

public record WorkflowAiOptimizationResponse(WorkflowAnalyticsResponse metrics, OptimizationAi ai) {
    public record OptimizationAi(String summary, List<Bottleneck> bottlenecks, List<Hypothesis> hypotheses,
                                 List<Recommendation> recommendations, List<String> limitations) {
        public OptimizationAi {
            bottlenecks = List.copyOf(bottlenecks);
            hypotheses = List.copyOf(hypotheses);
            recommendations = List.copyOf(recommendations);
            limitations = List.copyOf(limitations);
        }
    }

    public record Bottleneck(String observation, List<String> metricRefs) {
        public Bottleneck { metricRefs = List.copyOf(metricRefs); }
    }

    public record Hypothesis(String hypothesis, List<String> metricRefs) {
        public Hypothesis { metricRefs = List.copyOf(metricRefs); }
    }

    public record Recommendation(String suggestion, List<String> metricRefs, List<String> limitations) {
        public Recommendation {
            metricRefs = List.copyOf(metricRefs);
            limitations = List.copyOf(limitations);
        }
    }
}
