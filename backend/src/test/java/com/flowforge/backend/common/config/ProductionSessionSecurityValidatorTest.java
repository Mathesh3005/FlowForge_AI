package com.flowforge.backend.common.config;

import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ProductionSessionSecurityValidatorTest {

    @Test
    void localDevelopmentDoesNotRequireProductionTlsSettings() {
        MockEnvironment environment = new MockEnvironment()
                .withProperty("server.servlet.session.cookie.secure", "false")
                .withProperty("flowforge.security.https-termination", "");
        environment.setActiveProfiles("local");

        assertDoesNotThrow(() -> new ProductionSessionSecurityValidator(environment));
    }

    @Test
    void productionRejectsInsecureSessionCookie() {
        MockEnvironment environment = directHttpsEnvironment()
                .withProperty("server.servlet.session.cookie.secure", "false");
        environment.setActiveProfiles("prod");

        assertThrows(IllegalStateException.class, () -> new ProductionSessionSecurityValidator(environment));
    }

    @Test
    void productionRejectsNonHttpOnlySessionCookie() {
        MockEnvironment environment = directHttpsEnvironment()
                .withProperty("server.servlet.session.cookie.http-only", "false");
        environment.setActiveProfiles("prod");

        assertThrows(IllegalStateException.class, () -> new ProductionSessionSecurityValidator(environment));
    }

    @Test
    void productionRejectsSameSiteNoneSessionCookie() {
        MockEnvironment environment = directHttpsEnvironment()
                .withProperty("server.servlet.session.cookie.same-site", "none");
        environment.setActiveProfiles("prod");

        assertThrows(IllegalStateException.class, () -> new ProductionSessionSecurityValidator(environment));
    }

    @Test
    void productionRequiresAnExplicitHttpsTerminationMode() {
        MockEnvironment environment = new MockEnvironment()
                .withProperty("server.servlet.session.cookie.secure", "true");
        environment.setActiveProfiles("production");

        assertThrows(IllegalStateException.class, () -> new ProductionSessionSecurityValidator(environment));
    }

    @Test
    void directHttpsRequiresServerTls() {
        MockEnvironment environment = new MockEnvironment()
                .withProperty("server.servlet.session.cookie.secure", "true")
                .withProperty("flowforge.security.https-termination", "direct")
                .withProperty("server.ssl.enabled", "false");
        environment.setActiveProfiles("prod");

        assertThrows(IllegalStateException.class, () -> new ProductionSessionSecurityValidator(environment));
    }

    @Test
    void acceptsDirectHttpsWithSecureCookies() {
        MockEnvironment environment = directHttpsEnvironment();
        environment.setActiveProfiles("prod");

        assertDoesNotThrow(() -> new ProductionSessionSecurityValidator(environment));
    }

    @Test
    void proxyHttpsRequiresNativeForwardingAndExplicitTrustedProxyAllowlist() {
        MockEnvironment missingAllowlist = new MockEnvironment()
                .withProperty("server.servlet.session.cookie.secure", "true")
                .withProperty("flowforge.security.https-termination", "proxy")
                .withProperty("server.forward-headers-strategy", "native");
        missingAllowlist.setActiveProfiles("prod");

        assertThrows(IllegalStateException.class,
                () -> new ProductionSessionSecurityValidator(missingAllowlist));
    }

    @Test
    void acceptsProxyHttpsWithNativeForwardingAndAllowlist() {
        MockEnvironment environment = new MockEnvironment()
                .withProperty("server.servlet.session.cookie.secure", "true")
                .withProperty("flowforge.security.https-termination", "proxy")
                .withProperty("server.forward-headers-strategy", "native")
                .withProperty("server.tomcat.remoteip.internal-proxies", "10\\.20\\.30\\.\\d+");
        environment.setActiveProfiles("production");

        assertDoesNotThrow(() -> new ProductionSessionSecurityValidator(environment));
    }

    @Test
    void productionRejectsWildcardTrustedProxyPatterns() {
        MockEnvironment environment = new MockEnvironment()
                .withProperty("server.servlet.session.cookie.secure", "true")
                .withProperty("flowforge.security.https-termination", "proxy")
                .withProperty("server.forward-headers-strategy", "native")
                .withProperty("server.tomcat.remoteip.internal-proxies", ".*");
        environment.setActiveProfiles("prod");

        assertThrows(IllegalStateException.class, () -> new ProductionSessionSecurityValidator(environment));
    }

    @Test
    void productionRejectsInvalidOrExcessiveSessionIdleTimeouts() {
        for (String timeout : new String[]{"PT0S", "PT13H", "not-a-duration"}) {
            MockEnvironment environment = directHttpsEnvironment()
                    .withProperty("server.servlet.session.timeout", timeout);
            environment.setActiveProfiles("prod");

            assertThrows(IllegalStateException.class, () -> new ProductionSessionSecurityValidator(environment));
        }
    }

    private static MockEnvironment directHttpsEnvironment() {
        return new MockEnvironment()
                .withProperty("server.servlet.session.cookie.secure", "true")
                .withProperty("flowforge.security.https-termination", "direct")
                .withProperty("server.ssl.enabled", "true");
    }
}
