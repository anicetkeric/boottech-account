/*
 * Copyright (c) 2026 BootTech Solutions. All rights reserved.
 */
package com.boottech.account.web;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import com.boottech.account.core.model.AccountRecord;
import com.boottech.account.core.model.AccountStatus;
import com.boottech.account.core.model.AccountUser;
import com.boottech.account.core.model.VerificationMail;
import com.boottech.account.core.model.WelcomeMail;
import com.boottech.account.core.port.AccountTokenRepositoryPort;
import com.boottech.account.core.port.TenantProvisioningPort;
import com.boottech.account.core.port.UserDirectoryPort;
import com.boottech.account.core.port.VerificationMailPort;
import com.boottech.core.config.servlet.locale.Translator;
import com.boottech.web.exception.BaseControllerAdvice;

/** What a product brings: its ports, the boottech-core Translator and its BaseControllerAdvice. */
@Configuration(proxyBeanMethods = false)
@Import(Translator.class)
class WebTestProduct {

    @RestControllerAdvice
    static class ProductAdvice extends BaseControllerAdvice {}

    @Bean
    ProductAdvice productAdvice() {
        return new ProductAdvice();
    }

    @Bean
    ResourceBundleMessageSource resourceBundleMessageSource() {
        ResourceBundleMessageSource messages = new ResourceBundleMessageSource();
        messages.setBasename("messages");
        messages.setDefaultEncoding("UTF-8");
        messages.setUseCodeAsDefaultMessage(true);
        messages.setFallbackToSystemLocale(false);
        return messages;
    }

    @Bean
    Repository repository() {
        return new Repository();
    }

    @Bean
    Mail mail() {
        return new Mail();
    }

    @Bean
    Directory directory() {
        return new Directory();
    }

    @Bean
    TenantProvisioningPort provisioning() {
        return record -> {};
    }

    static class Repository implements AccountTokenRepositoryPort {
        final Map<String, AccountRecord> byUserId = new ConcurrentHashMap<>();

        @Override
        public AccountRecord insert(AccountRecord record) {
            byUserId.put(record.userId(), record);
            return record;
        }

        @Override
        public AccountRecord update(AccountRecord record) {
            byUserId.put(record.userId(), record);
            return record;
        }

        @Override
        public Optional<AccountRecord> findByUserId(String userId) {
            return Optional.ofNullable(byUserId.get(userId));
        }

        @Override
        public Optional<AccountRecord> findByEmailHash(String emailHash) {
            return byUserId.values().stream()
                    .filter(r -> r.emailHash().equals(emailHash))
                    .findFirst();
        }

        @Override
        public List<AccountRecord> findPendingCreatedBefore(
                String process, Instant threshold, AccountRecord after, int limit) {
            return byUserId.values().stream()
                    .filter(r -> r.status() == AccountStatus.PENDING_VERIFICATION)
                    .toList();
        }

        @Override
        public void deleteByUserId(String userId) {
            byUserId.remove(userId);
        }

        @Override
        public boolean deletePending(String userId, long version) {
            AccountRecord current = byUserId.get(userId);
            if (current == null
                    || current.status() != AccountStatus.PENDING_VERIFICATION
                    || current.version() != version) {
                return false;
            }
            byUserId.remove(userId);
            return true;
        }
    }

    static class Mail implements VerificationMailPort {
        final List<VerificationMail> verifications = new ArrayList<>();

        @Override
        public void sendVerification(VerificationMail mail) {
            verifications.add(mail);
        }

        @Override
        public void sendWelcome(WelcomeMail mail) {}
    }

    static class Directory implements UserDirectoryPort {
        final Map<String, String> passwords = new HashMap<>();

        @Override
        public AccountUser getUser(String userId) {
            return new AccountUser(userId, userId + "@example.com", "Ana", "en", false);
        }

        @Override
        public void setPassword(String userId, String newPassword) {
            passwords.put(userId, newPassword);
        }

        @Override
        public void enableAndVerifyEmail(String userId) {}

        @Override
        public void delete(String userId) {}
    }
}
