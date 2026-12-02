package com.quantumclk.erp.lead;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.scheduling.annotation.EnableAsync;

import java.time.Clock;
import java.time.ZoneId;

/**
 * lead-service: website inquiries and sales leads (SOW ERP-01 inquiry forms, ERP-04 Guest Management / CRM).
 * Plans: docs/03-phases/phase-2/2.6a-lead-management-PLAN.md.
 */
@SpringBootApplication
@EnableAsync   // the guest acknowledgement email is sent after commit on its own thread
public class LeadServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(LeadServiceApplication.class, args);
    }

    /** The resort's clock: "today" for date checks is the resort's calendar day, not the server's. */
    @Bean
    Clock clock(@Value("${erp.leads.zone:Asia/Kolkata}") String zone) {
        return Clock.system(ZoneId.of(zone));
    }
}
