package com.flowforge.backend.audit.service;

import com.flowforge.backend.audit.dto.AuditEventResponse;
import com.flowforge.backend.audit.entity.AuditEvent;
import com.flowforge.backend.audit.repository.AuditEventRepository;
import com.flowforge.backend.common.CorrelationIds;
import com.flowforge.backend.common.dto.PageResponse;
import com.flowforge.backend.common.exception.ApiException;
import com.flowforge.backend.common.exception.ApiErrors;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.data.domain.PageRequest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

@Service
public class AuditEventService {

    private static final Pattern SAFE_CODE = Pattern.compile("[A-Z0-9_]{1,120}");
    private final AuditEventRepository auditEventRepository;

    public AuditEventService(AuditEventRepository auditEventRepository) {
        this.auditEventRepository = auditEventRepository;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void recordUserEvent(UUID tenantId, UUID actorUserId, UUID actorMembershipId, String eventType,
                                String targetType, UUID targetId, Map<String, ?> metadata) {
        if (tenantId == null || actorUserId == null || actorMembershipId == null
                || targetType == null || targetId == null) {
            throw new IllegalArgumentException("Tenant-scoped audit events require actor and target identifiers.");
        }
        persist(tenantId, actorUserId, actorMembershipId, "USER", eventType, targetType, targetId, metadata);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void recordSystemEvent(UUID tenantId, String eventType, String targetType, UUID targetId,
                                  Map<String, ?> metadata) {
        if (tenantId == null || targetType == null || targetId == null) {
            throw new IllegalArgumentException("Tenant-scoped system audit events require tenant and target identifiers.");
        }
        persist(tenantId, null, null, "SYSTEM", eventType, targetType, targetId, metadata);
    }

    private void persist(UUID tenantId, UUID actorUserId, UUID actorMembershipId, String actorType,
                         String eventType, String targetType, UUID targetId, Map<String, ?> metadata) {
        if (eventType == null || !SAFE_CODE.matcher(eventType).matches() || eventType.length() > 120
                || !SAFE_CODE.matcher(targetType).matches() || targetType.length() > 80) {
            throw new IllegalArgumentException("Audit event and target types must be stable uppercase codes.");
        }
        try {
            auditEventRepository.saveAndFlush(new AuditEvent(tenantId, actorUserId, actorMembershipId, actorType,
                    eventType,
                    targetType, targetId, currentCorrelationId(), sanitizeMetadata(metadata), Instant.now()));
        } catch (DataIntegrityViolationException exception) {
            throw new AuditEventWriteException(exception);
        }
    }

    @Transactional(readOnly = true)
    public PageResponse<AuditEventResponse> listTenantEvents(UUID tenantId, int page, int size) {
        if (page < 0 || size < 1 || size > 100) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_PAGE",
                    "Page must be non-negative and size must be between 1 and 100.");
        }
        return PageResponse.from(auditEventRepository.findByTenantIdOrderByOccurredAtDescIdDesc(tenantId,
                        PageRequest.of(page, size))
                .map(AuditEventService::toResponse));
    }

    static Map<String, Object> sanitizeMetadata(Map<String, ?> metadata) {
        if (metadata == null || metadata.isEmpty()) {
            return Map.of();
        }
        Map<String, Object> safe = new LinkedHashMap<>();
        metadata.forEach((key, value) -> {
            Object sanitized = sanitizeValue(key, value);
            if (sanitized != null) {
                safe.put(key, sanitized);
            }
        });
        return Map.copyOf(safe);
    }

    private static Object sanitizeValue(String key, Object value) {
        if (value == null) {
            return null;
        }
        return switch (key) {
            case "status", "membershipStatus", "previousStatus", "newStatus", "roleCode" -> safeCode(value);
            case "permissionCodes" -> safeCodes(value);
            case "versionNumber" -> value instanceof Integer number && number > 0 ? number : null;
            case "decision" -> Set.of("APPROVED", "REJECTED").contains(value) ? value : null;
            case "outcome" -> Set.of("SUCCEEDED", "FAILED").contains(value) ? value : null;
            case "accessType" -> "PAYLOAD_READ".equals(value) ? value : null;
            default -> null;
        };
    }

    private static String safeCode(Object value) {
        if (value instanceof String code && SAFE_CODE.matcher(code).matches()) {
            return code;
        }
        return null;
    }

    private static List<String> safeCodes(Object value) {
        if (!(value instanceof Iterable<?> values)) {
            return null;
        }
        List<String> codes = new ArrayList<>();
        for (Object candidate : values) {
            String code = safeCode(candidate);
            if (code == null) {
                return null;
            }
            codes.add(code);
        }
        return codes.stream().distinct().sorted().toList();
    }

    private static UUID currentCorrelationId() {
        if (!(RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attributes)) {
            return null;
        }
        HttpServletRequest request = attributes.getRequest();
        Object attribute = request.getAttribute(ApiErrors.CORRELATION_ID_ATTRIBUTE);
        String candidate = attribute instanceof String value ? value : request.getHeader("X-Correlation-ID");
        String normalized = CorrelationIds.normalizeIfValid(candidate);
        return normalized == null ? null : UUID.fromString(normalized);
    }

    private static AuditEventResponse toResponse(AuditEvent event) {
        return new AuditEventResponse(event.getId(), event.getTenantId(), event.getActorUserId(),
                event.getActorType(), event.getActorMembershipId(), event.getEventType(), event.getTargetType(),
                event.getTargetId(), event.getOccurredAt(), event.getMetadata(), event.getCorrelationId());
    }
}