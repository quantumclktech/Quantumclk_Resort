package com.quantumclk.erp.guest.security;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class AppNamesTest {

    @Test
    void namesTheKnownAppsAndKeepsAnythingElse() {
        AppNames apps = new AppNames(List.of(" M2M123 ", ""), List.of("WEB456"));
        assertThat(apps.of("M2M123")).isEqualTo("access-service");
        assertThat(apps.of("WEB456")).isEqualTo("guest-web");
        assertThat(apps.of("other-app")).isEqualTo("other-app");
        assertThat(apps.of(null)).isNull();
    }
}
