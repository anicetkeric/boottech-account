/*
 * Copyright (c) 2026 BootTech Solutions. All rights reserved.
 */
package com.boottech.account.starter;

import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.boot.context.properties.ConfigurationProperties;

import lombok.Getter;
import lombok.Setter;

/**
 * {@code boottech.account.*}. The library ships no business default: every process key and its token lifetime come from
 * the product. The signing keys are never printed by {@link #toString()}.
 */
@Getter
@Setter
@ConfigurationProperties(prefix = AccountProperties.PREFIX)
public class AccountProperties {

    public static final String PREFIX = "boottech.account";

    /** HS512 signing key of the link token, at least 64 bytes, from the product's secret store. */
    private String signingKey;

    /** Previous signing key, accepted for validation only during a rotation. */
    private String previousSigningKey;

    /** Settings per process key (open string key, for example OWNER_REGISTRATION). */
    private Map<String, Process> processes = new LinkedHashMap<>();

    private Resend resend = new Resend();

    private Attempts attempts = new Attempts();

    private Counters counters = new Counters();

    private Events events = new Events();

    @Getter
    @Setter
    public static class Process {

        /** Lifetime of the link token, required. */
        private Duration tokenLifetime;

        /** Age after which a never-verified record is cleaned up; required only by the cleanup. */
        private Duration unverifiedTtl;
    }

    /** Resend limit, checked before any lookup. */
    @Getter
    @Setter
    public static class Resend {

        private int maxPerWindow = 5;

        private Duration window = Duration.ofHours(1);

        /** Successive lock durations; the last one repeats. */
        private List<Duration> lockDurations =
                new ArrayList<>(List.of(Duration.ofMinutes(1), Duration.ofMinutes(5), Duration.ofMinutes(15)));
    }

    /** Failed-attempt limit of accept-invitation. */
    @Getter
    @Setter
    public static class Attempts {

        private int maxFailed = 5;

        private Duration lockDuration = Duration.ofMinutes(15);
    }

    @Getter
    @Setter
    public static class Counters {

        /** Prefix of the Redis keys of the counters. */
        private String keyPrefix = "boottech:account:";
    }

    @Getter
    @Setter
    public static class Events {

        /**
         * Redis channel of the CloudEvents {@code AccountVerified} / {@code InvitationAccepted}. When absent, the
         * events are published as Spring application events only.
         */
        private String channel;

        /** CloudEvent {@code source} attribute. */
        private String source = "/boottech-account";
    }

    @Override
    public String toString() {
        return "AccountProperties[processes=" + processes.keySet() + "]";
    }
}
