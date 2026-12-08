/*
 * Copyright (c) 2026 BootTech Solutions. All rights reserved.
 */
package com.boottech.account.web;

import java.util.Locale;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.http.converter.autoconfigure.HttpMessageConvertersAutoConfiguration;
import org.springframework.boot.jackson.autoconfigure.JacksonAutoConfiguration;
import org.springframework.boot.test.context.assertj.AssertableWebApplicationContext;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;
import org.springframework.boot.validation.autoconfigure.ValidationAutoConfiguration;
import org.springframework.boot.webmvc.autoconfigure.DispatcherServletAutoConfiguration;
import org.springframework.boot.webmvc.autoconfigure.WebMvcAutoConfiguration;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import com.boottech.account.core.model.CreateAccount;
import com.boottech.account.core.model.IssuedLink;
import com.boottech.account.core.service.AccountService;
import com.boottech.account.starter.BootTechAccountAutoConfiguration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** The three routes through Spring MVC and the product's BaseControllerAdvice (account-verification section 9). */
class AccountVerificationControllerTest {

    private static final String VERIFIED = "User email validation successful";
    private static final String ALREADY_VERIFIED = "Account already verified. You can sign in.";
    private static final String SENT =
            "Invitation sent by e-mail. The user should check their spam or trash if they cannot find the email.";
    private static final String INVALID_TOKEN = "Invalid token";

    private final WebApplicationContextRunner runner = new WebApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(
                    JacksonAutoConfiguration.class,
                    HttpMessageConvertersAutoConfiguration.class,
                    ValidationAutoConfiguration.class,
                    DispatcherServletAutoConfiguration.class,
                    WebMvcAutoConfiguration.class,
                    BootTechAccountAutoConfiguration.class,
                    BootTechAccountWebAutoConfiguration.class))
            .withUserConfiguration(WebTestProduct.class)
            .withPropertyValues(BootTechAccountWebAutoConfigurationTest.ACCOUNT)
            .withPropertyValues(
                    "boottech.account.web.enabled=true",
                    "boottech.account.web.base-path=/accounts",
                    "boottech.account.web.verify-process=OWNER",
                    "boottech.account.web.accept-process=INVITE");

    record Web(MockMvc mvc, AccountService service, AssertableWebApplicationContext context) {

        ResultActions post(String path, String json) throws Exception {
            return mvc.perform(MockMvcRequestBuilders.post(path)
                    .locale(Locale.ENGLISH)
                    .header("Accept-Language", "en")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(json));
        }

        IssuedLink pending(String userId, String process) {
            return service.createPending(
                    new CreateAccount(userId, userId + "@example.com", process, "org-1", Map.of()));
        }
    }

    void runWithWeb(ThrowingConsumer test) {
        withWeb(test);
    }

    private void withWeb(ThrowingConsumer test) {
        runner.run(context -> {
            assertThat(context).hasNotFailed();
            MockMvc mvc = MockMvcBuilders.webAppContextSetup(context).build();
            test.accept(new Web(mvc, context.getBean(AccountService.class), context));
        });
    }

    @FunctionalInterface
    interface ThrowingConsumer {
        void accept(Web web) throws Exception;
    }

    private static String body(String field, String value) {
        return "{\"" + field + "\":\"" + value + "\"}";
    }

    @Test
    void verifyEmailAnswers200ThenAlreadyVerified() {
        withWeb(web -> {
            IssuedLink link = web.pending("u1", "OWNER");

            web.post("/accounts/verify-email", body("token", link.token()))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.message").value(VERIFIED));
            web.post("/accounts/verify-email", body("token", link.token()))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.message").value(ALREADY_VERIFIED));
        });
    }

    @Test
    void verifyEmailRefusesABadTokenOrAnotherProcessWith400() {
        withWeb(web -> {
            IssuedLink invitation = web.pending("u2", "INVITE");

            web.post("/accounts/verify-email", body("token", "not-a-token"))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.message").value(INVALID_TOKEN));
            web.post("/accounts/verify-email", body("token", invitation.token()))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.message").value(INVALID_TOKEN));
            web.post("/accounts/verify-email", "{}").andExpect(status().isBadRequest());
        });
    }

    @Test
    void resendIsNeutralThenLimited() {
        withWeb(web -> {
            web.pending("u3", "OWNER");
            String known = body("email", "u3@example.com");
            String unknown = body("email", "nobody@example.com");

            String knownBody = web.post("/accounts/resend-verification", known)
                    .andExpect(status().isOk())
                    .andReturn()
                    .getResponse()
                    .getContentAsString();
            String unknownBody = web.post("/accounts/resend-verification", unknown)
                    .andExpect(status().isOk())
                    .andReturn()
                    .getResponse()
                    .getContentAsString();
            assertThat(knownBody).isEqualTo(unknownBody).contains(SENT).doesNotContain("@example.com");

            for (int i = 0; i < 4; i++) {
                web.post("/accounts/resend-verification", unknown).andExpect(status().isOk());
            }
            web.post("/accounts/resend-verification", unknown)
                    .andExpect(status().isTooManyRequests())
                    .andExpect(jsonPath("$.message").value(startsWith("Too many resend attempts. Try again after ")));
            web.post("/accounts/resend-verification", unknown)
                    .andExpect(status().isTooManyRequests())
                    .andExpect(jsonPath("$.message").value("Too many resend attempts. Account locked for 1 minute(s)"));
            web.post("/accounts/resend-verification", "{\"email\":\"other@example.com\",\"captchaToken\":\"ignored\"}")
                    .andExpect(status().isOk());
            web.post("/accounts/resend-verification", body("email", "not-an-email"))
                    .andExpect(status().isBadRequest());
        });
    }

    @Test
    void acceptInvitationSetsThePasswordThenAnswersAlreadyVerified() {
        withWeb(web -> {
            IssuedLink link = web.pending("u4", "INVITE");
            String json = "{\"token\":\"" + link.token() + "\",\"newPassword\":\"Sup3r-secret-pw\"}";

            web.post("/accounts/accept-invitation", "{\"token\":\"" + link.token() + "\",\"newPassword\":\"short\"}")
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.errors.newPassword").exists());
            web.post("/accounts/accept-invitation", json)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.message").value("Account activated"));
            web.post("/accounts/accept-invitation", json)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.message").value(ALREADY_VERIFIED));
            assertThat(web.context().getBean(WebTestProduct.Directory.class).passwords)
                    .containsEntry("u4", "Sup3r-secret-pw");
        });
    }

    @Test
    void acceptInvitationLocksAfterFiveFailedAttempts() {
        withWeb(web -> {
            IssuedLink owner = web.pending("u5", "OWNER");
            String wrongProcess = "{\"token\":\"" + owner.token() + "\",\"newPassword\":\"Sup3r-secret-pw\"}";
            for (int i = 0; i < 5; i++) {
                web.post("/accounts/accept-invitation", wrongProcess)
                        .andExpect(status().isBadRequest())
                        .andExpect(jsonPath("$.message").value(INVALID_TOKEN));
            }
            web.post("/accounts/accept-invitation", wrongProcess).andExpect(status().isTooManyRequests());
        });
    }
}
