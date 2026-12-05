/*
 * Copyright (c) 2026 BootTech Solutions. All rights reserved.
 */
package com.boottech.account.web;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;

import com.boottech.account.core.model.IssuedLink;

import static org.assertj.core.api.Assertions.assertThat;

/** Rule 12 through the routes and the product's advice: no log line holds a token, a password or an email. */
class AccountWebLogSafetyTest {

    private static final String PASSWORD = "Sup3r-secret-pw";

    private ListAppender<ILoggingEvent> appender;
    private Logger root;
    private Level previous;

    @BeforeEach
    void attach() {
        root = (Logger) LoggerFactory.getLogger(Logger.ROOT_LOGGER_NAME);
        previous = root.getLevel();
        root.setLevel(Level.TRACE);
        appender = new ListAppender<>();
        appender.start();
        root.addAppender(appender);
    }

    @AfterEach
    void detach() {
        root.detachAppender(appender);
        root.setLevel(previous);
    }

    @Test
    void noLogLineHoldsATokenAPasswordOrAnEmail() {
        List<String> secrets = new ArrayList<>(List.of(PASSWORD, "short-pw", "@example.com", "not-an-email@example"));
        new AccountVerificationControllerTest().runWithWeb(web -> {
            IssuedLink owner = web.pending("log-owner", "OWNER");
            IssuedLink invitation = web.pending("log-invite", "INVITE");
            secrets.add(owner.token());
            secrets.add(invitation.token());

            web.post("/accounts/verify-email", "{\"token\":\"" + owner.token() + "\"}");
            web.post("/accounts/verify-email", "{\"token\":\"" + invitation.token() + "\"}");
            web.post("/accounts/verify-email", "{\"token\":\"forged." + owner.token() + "\"}");
            for (int i = 0; i < 7; i++) {
                web.post("/accounts/resend-verification", "{\"email\":\"log-owner@example.com\"}");
            }
            web.post("/accounts/resend-verification", "{\"email\":\"not-an-email@example\"}");
            web.post(
                    "/accounts/accept-invitation",
                    "{\"token\":\"" + invitation.token() + "\",\"newPassword\":\"short-pw\"}");
            web.post(
                    "/accounts/accept-invitation",
                    "{\"token\":\"" + invitation.token() + "\",\"newPassword\":\"" + PASSWORD + "\"}");
            web.post(
                    "/accounts/accept-invitation",
                    "{\"token\":\"" + owner.token() + "\",\"newPassword\":\"" + PASSWORD + "\"}");
        });

        assertThat(appender.list).isNotEmpty();
        for (ILoggingEvent event : appender.list) {
            String line = event.getFormattedMessage()
                    + " "
                    + (event.getThrowableProxy() == null
                            ? ""
                            : event.getThrowableProxy().getMessage());
            for (String secret : secrets) {
                assertThat(line)
                        .as("log line %s %s", event.getLevel(), event.getLoggerName())
                        .doesNotContainIgnoringCase(secret);
            }
        }
    }
}
