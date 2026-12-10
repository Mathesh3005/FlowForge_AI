package com.flowforge.backend.identity;

import com.flowforge.backend.identity.entity.User;
import com.flowforge.backend.identity.repository.UserRepository;
import com.flowforge.backend.identity.service.EmailVerificationService;
import com.flowforge.backend.identity.service.IdentityService;
import com.flowforge.backend.identity.service.IdentityVerificationEmailSender;
import com.flowforge.backend.integration.PostgresIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.net.URI;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.verify;

@SpringBootTest
class EmailVerificationLockOrderIntegrationTest extends PostgresIntegrationTest {

    private static final int RACE_ITERATIONS = 20;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private EmailVerificationService emailVerificationService;

    @Autowired
    private IdentityService identityService;

    @MockitoBean
    private IdentityVerificationEmailSender emailSender;

    @Test
    void concurrentVerificationAndResendUseAConsistentLockOrder() throws Exception {
        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            for (int iteration = 0; iteration < RACE_ITERATIONS; iteration++) {
                String email = "verification-lock-" + UUID.randomUUID() + "@example.com";
                User user = userRepository.saveAndFlush(
                        User.pendingVerification(email, "unused-test-hash", "Lock Order Test"));
                emailVerificationService.issue(user);
                org.mockito.ArgumentCaptor<String> linkCaptor = org.mockito.ArgumentCaptor.forClass(String.class);
                verify(emailSender).sendVerificationEmail(eq(email), linkCaptor.capture());
                String token = URI.create(linkCaptor.getValue()).getFragment().substring("token=".length());
                clearInvocations(emailSender);

                CountDownLatch ready = new CountDownLatch(2);
                CountDownLatch start = new CountDownLatch(1);
                String remoteAddress = "198.51.100." + (iteration + 1);
                Future<?> verification = executor.submit(() -> {
                    awaitBarrier(ready, start);
                    emailVerificationService.verify(token);
                });
                Future<?> resend = executor.submit(() -> {
                    awaitBarrier(ready, start);
                    identityService.requestEmailVerification(email, remoteAddress);
                });

                assertTrue(ready.await(10, TimeUnit.SECONDS));
                start.countDown();
                verification.get(15, TimeUnit.SECONDS);
                resend.get(15, TimeUnit.SECONDS);
                assertTrue(userRepository.findById(user.getId()).orElseThrow().isEmailVerified());
            }
        } finally {
            executor.shutdownNow();
        }
    }

    private static void awaitBarrier(CountDownLatch ready, CountDownLatch start) {
        ready.countDown();
        try {
            if (!start.await(10, TimeUnit.SECONDS)) {
                throw new IllegalStateException("Concurrent verification test did not start.");
            }
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Concurrent verification test was interrupted.", exception);
        }
    }
}
