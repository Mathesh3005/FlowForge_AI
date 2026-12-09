# External AI Data Processing Policy

External AI processing is disabled by default. The backend sends no workflow generation, assistant, failure-explanation, or optimization request to the AI service until an operator explicitly sets `FLOWFORGE_AI_DATA_PROCESSING_ENABLED=true` after reviewing the provider, applicable data-processing terms, tenant notice/consent requirements, and the data classification of the deployment.

When enabled, all four outbound workflow AI operations pass through the same backend policy before HTTP serialization. It removes common credential and personal-data fields, omits task configuration and transition-condition values, redacts common credentials, email addresses, phone numbers, Social Security numbers, payment-card-like digit sequences, and URL query strings from free text, and keeps only a bounded serialized context. Deployment-specific field names and paths can be added with the comma-separated `FLOWFORGE_AI_DATA_PROCESSING_ADDITIONAL_EXCLUDED_FIELDS` setting; entries may name a field or a dotted path.

The built-in filters are data minimization, not a guarantee that arbitrary prose is free of sensitive information. Do not enable external processing for confidential, regulated, or otherwise restricted data unless an approved provider agreement and data-handling review permit it; configure additional exclusions or keep processing disabled. The setting is global to the backend deployment, not a per-tenant consent mechanism.

The backend and AI service do not log request bodies, prompts, contexts, provider credentials, or provider exception messages. AI-service request logs are limited to correlation ID, HTTP method/path/status, duration, and exception type. This controls application logging only; external-provider retention, training, review, and jurisdiction are governed by the selected provider configuration and contract.

AI output remains advisory. Spring Boot continues to authorize requests, validate structured responses, and own workflow persistence, publication, and execution; disabling external processing does not disable ordinary workflow execution.
