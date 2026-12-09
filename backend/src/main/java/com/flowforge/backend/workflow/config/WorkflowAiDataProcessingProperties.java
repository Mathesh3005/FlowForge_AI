package com.flowforge.backend.workflow.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.ArrayList;
import java.util.List;

@ConfigurationProperties(prefix = "flowforge.ai-service.data-processing")
public class WorkflowAiDataProcessingProperties {

    private boolean enabled;
    private List<String> additionalExcludedFields = new ArrayList<>();

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public List<String> getAdditionalExcludedFields() {
        return additionalExcludedFields;
    }

    public void setAdditionalExcludedFields(List<String> additionalExcludedFields) {
        this.additionalExcludedFields = additionalExcludedFields == null
                ? new ArrayList<>()
                : additionalExcludedFields.stream().filter(field -> field != null && !field.isBlank())
                        .map(String::trim).toList();
    }
}
