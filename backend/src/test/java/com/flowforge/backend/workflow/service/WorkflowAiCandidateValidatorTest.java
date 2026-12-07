package com.flowforge.backend.workflow.service;

import com.flowforge.backend.common.exception.ApiException;
import com.flowforge.backend.workflow.config.WorkflowAiProperties;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WorkflowAiCandidateValidatorTest {

    private final Validator beanValidator = Validation.buildDefaultValidatorFactory().getValidator();
    private final WorkflowAiCandidateValidator candidateValidator = new WorkflowAiCandidateValidator(
            new WorkflowGraphValidator(), beanValidator, new WorkflowAiProperties());

    @Test
    void parsesAValidWorkflowDefinition() {
        var candidate = candidateValidator.parseAndValidate(validDefinition(), null);

        assertEquals("MANUAL", candidate.triggerType());
        assertEquals(3, candidate.steps().size());
        assertTrue(candidate.definitionMetadata().isEmpty());
    }

    @Test
    void rejectsDuplicateKeysUnknownFieldsAndTrailingJson() {
        assertInvalid("null");
        assertInvalid("""
                {"triggerType":"MANUAL","triggerType":"MANUAL"}
                """);
        assertInvalid(validDefinition().replace("\"triggerType\":\"MANUAL\"",
                "\"triggerType\":\"MANUAL\",\"tenantId\":\"attacker-controlled\""));
        assertInvalid(validDefinition() + " {}");
    }

    @Test
    void rejectsUnsupportedGraphRoutesAndNonEmptyMetadata() {
        assertInvalid(validDefinition().replace("\"definitionMetadata\":{}",
                "\"definitionMetadata\":{\"custom\":true}"));
        assertInvalid(validDefinition().replace(
                "{\"sourceStepKey\":\"task\",\"targetStepKey\":\"end\",\"priority\":0}", "{}"));
    }

    @Test
    void doesNotEchoGeneratedStepKeysInValidationPaths() {
        String invalidDefinition = """
                {"triggerType":"MANUAL","inputSchema":{"type":"object"},"definitionMetadata":{},
                 "steps":[
                   {"stepKey":"start","name":"Start","type":"START","configuration":{}},
                   {"stepKey":"prompt-secret-content","name":"Internal","type":"TASK","configuration":{"key":"status","value":"ready"}},
                   {"stepKey":"end","name":"End","type":"END","configuration":{}}],
                 "transitions":[
                   {"sourceStepKey":"start","targetStepKey":"prompt-secret-content","priority":0}]}
                """;

        ApiException exception = assertThrows(ApiException.class,
                () -> candidateValidator.parseAndValidate(invalidDefinition, null));

        assertTrue(exception.getFieldErrors().stream()
                .noneMatch(error -> error.field().contains("prompt-secret-content")));
    }

    @Test
    void permitsRoleApprovalOnlyForTheTenantRoleSuppliedBySpring() {
        String roleDefinition = """
                {"triggerType":"MANUAL","inputSchema":{"type":"object"},"definitionMetadata":{},
                 "steps":[
                   {"stepKey":"start","name":"Start","type":"START","configuration":{}},
                   {"stepKey":"approval","name":"Approval","type":"APPROVAL","configuration":{"assigneeStrategy":"ROLE","roleCode":"MANAGER"}},
                   {"stepKey":"end","name":"End","type":"END","configuration":{}}],
                 "transitions":[
                   {"sourceStepKey":"start","targetStepKey":"approval","priority":0},
                   {"sourceStepKey":"approval","targetStepKey":"end","priority":0}]}
                """;

        assertInvalid(roleDefinition, null);
        assertInvalid(roleDefinition, "OTHER_ROLE");
        assertEquals("APPROVAL", candidateValidator.parseAndValidate(roleDefinition, "MANAGER")
                .steps().get(1).type().name());
    }

    private void assertInvalid(String json) {
        assertInvalid(json, null);
    }

    private void assertInvalid(String json, String allowedRoleCode) {
        ApiException exception = assertThrows(ApiException.class,
                () -> candidateValidator.parseAndValidate(json, allowedRoleCode));
        assertEquals(502, exception.getStatus().value());
        assertEquals("AI_GENERATION_INVALID_OUTPUT", exception.getCode());
        assertTrue(exception.getFieldErrors().stream()
                .allMatch(error -> "Generated workflow is invalid.".equals(error.message())));
    }

    private static String validDefinition() {
        return """
                {"triggerType":"MANUAL","inputSchema":{"type":"object"},"definitionMetadata":{},
                 "steps":[
                   {"stepKey":"start","name":"Start","type":"START","configuration":{}},
                   {"stepKey":"task","name":"Set status","type":"TASK","configuration":{"key":"status","value":"ready"}},
                   {"stepKey":"end","name":"End","type":"END","configuration":{}}],
                 "transitions":[
                   {"sourceStepKey":"start","targetStepKey":"task","priority":0},
                   {"sourceStepKey":"task","targetStepKey":"end","priority":0}]}
                """;
    }
}
