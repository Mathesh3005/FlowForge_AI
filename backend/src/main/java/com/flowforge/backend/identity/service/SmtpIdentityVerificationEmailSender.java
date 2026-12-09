package com.flowforge.backend.identity.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Component;

@Component
public class SmtpIdentityVerificationEmailSender implements IdentityVerificationEmailSender {

    private final JavaMailSender mailSender;
    private final String fromAddress;

    public SmtpIdentityVerificationEmailSender(JavaMailSender mailSender,
                                               @Value("${flowforge.identity.email-from:no-reply@flowforge.local}")
                                               String fromAddress) {
        this.mailSender = mailSender;
        this.fromAddress = fromAddress;
    }

    @Override
    public void sendVerificationEmail(String recipient, String verificationLink) {
        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom(fromAddress);
        message.setTo(recipient);
        message.setSubject("Verify your FlowForge AI account");
        message.setText("Open this link to verify your email address. The link expires after the configured verification period:\n\n"
                + verificationLink + "\n\nIf you did not request this account, you can ignore this message.");
        mailSender.send(message);
    }
}
