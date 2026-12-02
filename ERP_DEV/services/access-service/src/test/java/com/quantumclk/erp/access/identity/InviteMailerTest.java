package com.quantumclk.erp.access.identity;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class InviteMailerTest {

    @Test
    void namesThePersonWhoAddedTheEmployeeButNotSystemJobs() {
        assertThat(InviteMailer.byWhom("rohan.admin")).isEqualTo(" by rohan.admin");
        assertThat(InviteMailer.byWhom("SYSTEM_SYNC")).isEmpty();
        assertThat(InviteMailer.byWhom("SYSTEM_BOOTSTRAP")).isEmpty();
        assertThat(InviteMailer.byWhom(null)).isEmpty();
    }
}
