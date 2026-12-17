package com.quantumclk.erp.access.web;

import com.quantumclk.erp.security.OutOfScopeException;
import org.junit.jupiter.api.Test;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import static org.assertj.core.api.Assertions.assertThat;

/** 2.2-R3 plan §3.3: a record outside the caller's scope answers like a missing one (404, same body), never 403. */
class OutOfScopeErrorTest {

    @Test
    void outOfScopeIs404WithTheNotFoundBody() throws Exception {
        ErrorHandler h = new ErrorHandler();
        var scoped = h.outOfScope(new OutOfScopeException());
        var missing = h.notFound(new NoResourceFoundException(org.springframework.http.HttpMethod.GET, "/x", "x"));
        assertThat(scoped.getStatusCode().value()).isEqualTo(404);
        assertThat(scoped.getBody().code()).isEqualTo(missing.getBody().code());
        assertThat(scoped.getBody().message()).isEqualTo(missing.getBody().message());
    }
}
