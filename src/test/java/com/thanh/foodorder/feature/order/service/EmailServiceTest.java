package com.thanh.foodorder.feature.order.service;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.util.ReflectionTestUtils;

import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;

@ExtendWith(MockitoExtension.class)
class EmailServiceTest {

    @Mock
    private JavaMailSender javaMailSender;

    private EmailService emailService;

    @BeforeEach
    void setUp() {
        emailService = new EmailService(javaMailSender);
        ReflectionTestUtils.setField(emailService, "fromEmail", "shop@example.com");
    }

    @Test
    void sendOrderInvoiceEmail_sendsMimeMessageSuccessfully() {
        MimeMessage mimeMessage = new MimeMessage((Session) null);
        when(javaMailSender.createMimeMessage()).thenReturn(mimeMessage);

        emailService.sendOrderInvoiceEmail("customer@example.com", "Invoice #1", "<p>Thanks</p>");

        verify(javaMailSender).send(mimeMessage);
    }

    @Test
    void sendOrderInvoiceEmail_whenSmtpFails_logsAndDoesNotPropagateException() {
        MimeMessage mimeMessage = new MimeMessage((Session) null);
        when(javaMailSender.createMimeMessage()).thenReturn(mimeMessage);
        doThrow(new MailSendException("SMTP timeout")).when(javaMailSender).send(mimeMessage);

        assertThatCode(() -> emailService.sendOrderInvoiceEmail(
                "customer@example.com",
                "Invoice #1",
                "<p>Thanks</p>")).doesNotThrowAnyException();
    }
}
