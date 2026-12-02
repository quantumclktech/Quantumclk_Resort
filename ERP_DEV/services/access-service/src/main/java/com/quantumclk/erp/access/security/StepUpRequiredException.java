package com.quantumclk.erp.access.security;

import com.quantumclk.erp.access.web.ApiException;
import org.springframework.http.HttpStatus;

/**
 * 401 STEP_UP_REQUIRED: the action needs an OTP from the last 5 minutes (D-191). The staff web answers by signing in
 * again with the MFA prompt ({@code acr_values} MFA, {@code max_age=300}) and repeats the request (2.0-I5).
 */
public class StepUpRequiredException extends ApiException {

    public StepUpRequiredException() {
        super(HttpStatus.UNAUTHORIZED, "STEP_UP_REQUIRED", "Please confirm with your OTP to continue.");
    }
}
