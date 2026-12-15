package com.quantumclk.erp.security;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import tools.jackson.databind.json.JsonMapper;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class SecurityErrorsTest {

    static final JsonMapper JSON = JsonMapper.builder().build();
    static final SecurityErrors.ErrorBody BODY = (code, message, status) -> {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("code", code);
        m.put("message", message);
        m.put("status", status);
        return m;
    };

    @Test
    void unauthorizedWritesTheServicesBodyWith401() throws Exception {
        var res = new MockHttpServletResponse();
        SecurityErrors.unauthorized(JSON, BODY).commence(new MockHttpServletRequest(), res, null);
        assertThat(res.getStatus()).isEqualTo(401);
        assertThat(res.getContentType()).isEqualTo("application/json");
        assertThat(res.getContentAsString()).isEqualTo("{\"code\":\"AUTH_REQUIRED\",\"message\":\"Sign in again.\",\"status\":401}");
    }

    @Test
    void forbiddenWritesTheServicesBodyWith403() throws Exception {
        var res = new MockHttpServletResponse();
        SecurityErrors.forbidden(JSON, BODY).handle(new MockHttpServletRequest(), res, null);
        assertThat(res.getStatus()).isEqualTo(403);
        assertThat(res.getContentAsString())
                .isEqualTo("{\"code\":\"FORBIDDEN\",\"message\":\"You do not have permission to do this.\",\"status\":403}");
    }
}
