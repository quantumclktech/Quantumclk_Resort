package com.quantumclk.erp.lead;

import com.quantumclk.erp.security.OutOfScopeException;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 2.2-R3 plan §3.3: a record outside the caller's scope answers exactly like a missing lead (SalesLeadController
 * returns an empty 404), never 403.
 */
class OutOfScopeErrorTest {

    @Test
    void outOfScopeIsAnEmpty404LikeAMissingLead() {
        var r = new ApiExceptionHandler().outOfScope(new OutOfScopeException());
        assertThat(r.getStatusCode().value()).isEqualTo(404);
        assertThat(r.getBody()).isNull();
    }
}
