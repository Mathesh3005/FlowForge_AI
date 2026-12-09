package com.flowforge.backend.identity.service;

public interface IdentityVerificationEmailSender {

    void sendVerificationEmail(String recipient, String verificationLink);
}
