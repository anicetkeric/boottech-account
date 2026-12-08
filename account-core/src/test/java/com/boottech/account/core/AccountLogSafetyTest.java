/*
 * Copyright (c) 2026 BootTech Solutions. All rights reserved.
 */
package com.boottech.account.core;

import java.time.Duration;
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
import com.boottech.account.core.support.Fixture;

import static org.assertj.core.api.Assertions.assertThat;

/** Rule 12: no log line holds a token, a password or an email. */
class AccountLogSafetyTest {

    private static final String PASSWORD = "Sup3r-secret-pw";

    private ListAppender<ILoggingEvent> appender;
    private Logger root;
    private Level previousLevel;

    @BeforeEach
    void attach() {
        root = (Logger) LoggerFactory.getLogger(Logger.ROOT_LOGGER_NAME);
        previousLevel = root.getLevel();
        root.setLevel(Level.TRACE);
        appender = new ListAppender<>();
        appender.start();
        root.addAppender(appender);
    }

    @AfterEach
    void detach() {
        root.detachAppender(appender);
        root.setLevel(previousLevel);
    }

    private static void quietly(Runnable action) {
        try {
            action.run();
        } catch (RuntimeException expected) {
            // refusals are part of the scenario
        }
    }

    @Test
    void noLogLineHoldsATokenAPasswordOrAnEmail() {
        Fixture f = new Fixture();
        List<String> secrets = new ArrayList<>(
                List.of(PASSWORD, Fixture.EMAIL, Fixture.EMAIL.toLowerCase(), "ana.owner", "invited@example.com"));

        IssuedLink owner = f.pendingOwner();
        IssuedLink invitation = f.pendingInvitation();
        secrets.add(owner.token());
        secrets.add(invitation.token());

        // every failure path that logs
        f.mail.failVerification = true;
        quietly(() -> f.service.deliver(owner));
        quietly(() -> f.service.resendPublic(Fixture.EMAIL));
        quietly(() -> f.service.resendForUser("u2"));
        f.mail.failVerification = false;
        f.mail.failWelcome = true;
        f.provisioning.fail = true;
        quietly(() -> f.service.verify(owner.token(), Fixture.OWNER));
        quietly(() -> f.service.acceptInvitation(invitation.token(), "short", Fixture.INVITATION));
        quietly(() -> f.service.acceptInvitation(invitation.token(), PASSWORD, Fixture.INVITATION));
        quietly(() -> f.service.acceptInvitation("forged." + owner.token(), PASSWORD, Fixture.INVITATION));
        f.pending("old", "old@example.com", Fixture.OWNER);
        secrets.add("old@example.com");
        f.clock.advance(Duration.ofDays(8));
        f.directory.failDelete = true;
        quietly(() -> f.service.cleanupPending(Fixture.OWNER, null, 10));

        assertThat(appender.list).isNotEmpty();
        for (ILoggingEvent event : appender.list) {
            String line = event.getFormattedMessage()
                    + " "
                    + (event.getThrowableProxy() == null
                            ? ""
                            : event.getThrowableProxy().getMessage());
            for (String secret : secrets) {
                assertThat(line).as("log line %s", event.getLevel()).doesNotContainIgnoringCase(secret);
            }
        }
    }
}
