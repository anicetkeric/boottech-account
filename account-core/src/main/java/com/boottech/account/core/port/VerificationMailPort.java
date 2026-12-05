/*
 * Copyright (c) 2026 BootTech Solutions. All rights reserved.
 */
package com.boottech.account.core.port;

import com.boottech.account.core.model.VerificationMail;
import com.boottech.account.core.model.WelcomeMail;

/** Sends the emails. The product builds the link: the library never knows a URL. */
public interface VerificationMailPort {

    /** Verification link for an owner, invitation link for an invited user: the process tells which template. */
    void sendVerification(VerificationMail mail);

    void sendWelcome(WelcomeMail mail);
}
