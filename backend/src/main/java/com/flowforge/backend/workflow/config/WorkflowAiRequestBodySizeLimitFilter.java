package com.flowforge.backend.workflow.config;

import com.flowforge.backend.common.exception.ApiErrors;
import com.flowforge.backend.common.exception.ApiErrorResponse;
import tools.jackson.databind.ObjectMapper;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ReadListener;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletInputStream;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.regex.Pattern;

@Component
@Order(Ordered.LOWEST_PRECEDENCE)
public class WorkflowAiRequestBodySizeLimitFilter extends OncePerRequestFilter {

    private static final Pattern AI_REQUEST_PATH = Pattern.compile(
            "/api/v1/tenants/[^/]+/(?:workflows/[^/]+/(?:ai-drafts|ai-assistant/messages|ai-optimization)|"
                    + "workflow-instances/[^/]+/ai-failure-explanation)");
    private static final String TOO_LARGE_CODE = "REQUEST_TOO_LARGE";
    private static final String TOO_LARGE_DETAIL = "The request body exceeds the allowed size.";

    private final WorkflowAiGenerationProperties properties;
    private final ObjectMapper objectMapper;

    public WorkflowAiRequestBodySizeLimitFilter(WorkflowAiGenerationProperties properties,
                                                 ObjectMapper objectMapper) {
        this.properties = properties;
        this.objectMapper = objectMapper;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = request.getRequestURI().substring(request.getContextPath().length());
        return !"POST".equalsIgnoreCase(request.getMethod()) || !AI_REQUEST_PATH.matcher(path).matches();
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        int maxBytes = properties.getMaxRequestBodyBytes();
        if (request.getContentLengthLong() > maxBytes) {
            writeTooLarge(request, response);
            return;
        }

        try {
            filterChain.doFilter(new LimitedRequest(request, maxBytes), response);
        } catch (RequestBodyTooLargeException exception) {
            writeTooLarge(request, response);
        }
    }

    private void writeTooLarge(HttpServletRequest request, HttpServletResponse response) throws IOException {
        if (response.isCommitted()) {
            return;
        }
        response.resetBuffer();
        response.setStatus(HttpStatus.PAYLOAD_TOO_LARGE.value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        ApiErrorResponse error = ApiErrors.create(request, HttpStatus.PAYLOAD_TOO_LARGE.value(), TOO_LARGE_CODE,
                TOO_LARGE_DETAIL, java.util.List.of());
        response.setHeader("X-Correlation-ID", error.correlationId());
        objectMapper.writeValue(response.getOutputStream(), error);
    }

    public static final class RequestBodyTooLargeException extends IOException {
        public RequestBodyTooLargeException() {
            super("Request body exceeds the configured limit.");
        }
    }

    private static final class LimitedRequest extends HttpServletRequestWrapper {

        private final ServletInputStream inputStream;

        private LimitedRequest(HttpServletRequest request, int maxBytes) throws IOException {
            super(request);
            inputStream = new LimitedInputStream(request.getInputStream(), maxBytes);
        }

        @Override
        public ServletInputStream getInputStream() {
            return inputStream;
        }

        @Override
        public BufferedReader getReader() throws IOException {
            String encoding = getCharacterEncoding();
            return new BufferedReader(new InputStreamReader(inputStream,
                    encoding == null ? StandardCharsets.UTF_8 : java.nio.charset.Charset.forName(encoding)));
        }
    }

    private static final class LimitedInputStream extends ServletInputStream {

        private final ServletInputStream delegate;
        private final long maxBytes;
        private long bytesRead;

        private LimitedInputStream(ServletInputStream delegate, long maxBytes) {
            this.delegate = delegate;
            this.maxBytes = maxBytes;
        }

        @Override
        public int read() throws IOException {
            if (bytesRead == maxBytes) {
                if (delegate.read() == -1) {
                    return -1;
                }
                throw new RequestBodyTooLargeException();
            }
            int value = delegate.read();
            if (value != -1) {
                bytesRead++;
            }
            return value;
        }

        @Override
        public int read(byte[] bytes, int offset, int length) throws IOException {
            if (length == 0) {
                return 0;
            }
            long remaining = maxBytes - bytesRead;
            if (remaining == 0) {
                if (delegate.read() == -1) {
                    return -1;
                }
                throw new RequestBodyTooLargeException();
            }
            int allowedLength = (int) Math.min(length, remaining);
            int count = delegate.read(bytes, offset, allowedLength);
            if (count > 0) {
                bytesRead += count;
            }
            return count;
        }

        @Override
        public boolean isFinished() {
            return delegate.isFinished();
        }

        @Override
        public boolean isReady() {
            return delegate.isReady();
        }

        @Override
        public void setReadListener(ReadListener readListener) {
            delegate.setReadListener(readListener);
        }
    }
}
