package com.flowforge.backend.workflow.service;

import com.flowforge.backend.common.exception.ApiErrorResponse;
import com.flowforge.backend.common.exception.ApiException;
import com.flowforge.backend.workflow.dto.WorkflowDefinitionUpdateRequest;
import com.flowforge.backend.workflow.dto.WorkflowStepDefinitionRequest;
import com.flowforge.backend.workflow.dto.WorkflowValidationIssue;
import com.flowforge.backend.workflow.entity.WorkflowStepType;
import com.flowforge.backend.workflow.config.WorkflowAiProperties;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import tools.jackson.core.StreamReadFeature;
import tools.jackson.core.json.JsonFactory;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Component
public class WorkflowAiCandidateValidator {

    private static final ObjectMapper STRICT_MAPPER = JsonMapper.builder(JsonFactory.builder()
                    .enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
                    .build())
            .enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES,
                    DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
            .build();

    private final WorkflowGraphValidator graphValidator;
    private final Validator beanValidator;
    private final WorkflowAiProperties properties;

    public WorkflowAiCandidateValidator(WorkflowGraphValidator graphValidator, Validator beanValidator,
                                        WorkflowAiProperties properties) {
        this.graphValidator = graphValidator;
        this.beanValidator = beanValidator;
        this.properties = properties;
    }

    public WorkflowDefinitionUpdateRequest parseAndValidate(String json, String authorizedRoleCode) {
        if (json == null || json.isBlank()
                || json.getBytes(StandardCharsets.UTF_8).length > properties.getMaxResponseBytes()) {
            throw invalid(List.of(new WorkflowValidationIssue("INVALID_JSON", "definition",
                    "Generated definition is invalid.")));
        }

        WorkflowDefinitionUpdateRequest candidate;
        try {
            candidate = STRICT_MAPPER.readValue(json, WorkflowDefinitionUpdateRequest.class);
        } catch (RuntimeException exception) {
            throw invalid(List.of(new WorkflowValidationIssue("INVALID_JSON", "definition",
                    "Generated definition is invalid.")));
        }
        if (candidate == null) {
            throw invalid(List.of(new WorkflowValidationIssue("INVALID_JSON", "definition",
                    "Generated definition is invalid.")));
        }

        List<WorkflowValidationIssue> issues = new ArrayList<>();
        Set<ConstraintViolation<WorkflowDefinitionUpdateRequest>> violations = beanValidator.validate(candidate);
        for (ConstraintViolation<WorkflowDefinitionUpdateRequest> violation : violations) {
            issues.add(new WorkflowValidationIssue("INVALID_DEFINITION",
                    safePath(violation.getPropertyPath().toString()),
                    "Generated definition is invalid."));
        }
        if (!"MANUAL".equals(candidate.triggerType())) {
            issues.add(new WorkflowValidationIssue("UNSUPPORTED_TRIGGER_TYPE", "triggerType",
                    "Generated definition is invalid."));
        }
        if (candidate.definitionMetadata() != null && !candidate.definitionMetadata().isEmpty()) {
            issues.add(new WorkflowValidationIssue("UNSUPPORTED_DEFINITION_METADATA", "definitionMetadata",
                    "Generated definition is invalid."));
        }
        try {
            WorkflowInputValidator.validateSchema(candidate.inputSchema());
        } catch (ApiException exception) {
            issues.add(new WorkflowValidationIssue(exception.getCode(), "inputSchema",
                    "Generated definition is invalid."));
        }

        issues.addAll(graphValidator.validate(candidate.steps(), candidate.transitions()).issues());
        validateApprovalRoles(candidate.steps(), authorizedRoleCode, issues);
        if (!issues.isEmpty()) {
            throw invalid(issues);
        }
        return candidate;
    }

    private static void validateApprovalRoles(List<WorkflowStepDefinitionRequest> steps, String authorizedRoleCode,
                                             List<WorkflowValidationIssue> issues) {
        if (steps == null) {
            return;
        }
        for (int i = 0; i < steps.size(); i++) {
            WorkflowStepDefinitionRequest step = steps.get(i);
            if (step == null || step.type() != WorkflowStepType.APPROVAL || step.configuration() == null
                    || !"ROLE".equals(step.configuration().get("assigneeStrategy"))) {
                continue;
            }
            Object roleCode = step.configuration().get("roleCode");
            if (authorizedRoleCode == null || !authorizedRoleCode.equals(roleCode)) {
                issues.add(new WorkflowValidationIssue("UNAUTHORIZED_APPROVAL_ROLE",
                        "steps[" + i + "].configuration.roleCode", "Generated definition is invalid."));
            }
        }
    }

    private static ApiException invalid(List<WorkflowValidationIssue> issues) {
        List<ApiErrorResponse.FieldError> fieldErrors = issues.stream()
                .map(issue -> new ApiErrorResponse.FieldError(safePath(issue.path()), issue.code(),
                        "Generated workflow is invalid."))
                .toList();
        return new ApiException(HttpStatus.BAD_GATEWAY, "AI_GENERATION_INVALID_OUTPUT",
                "The generated workflow did not pass validation.", fieldErrors);
    }

    private static String safePath(String path) {
        return path != null && path.startsWith("steps.") ? "steps" : path;
    }
}
