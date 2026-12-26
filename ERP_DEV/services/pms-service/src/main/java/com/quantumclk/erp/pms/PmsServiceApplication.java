package com.quantumclk.erp.pms;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;

import java.time.Clock;
import java.time.ZoneId;

/**
 * pms-service: rooms, reservations, front office and housekeeping as modules of one service (ADR-009, D-232).
 * SOW ERP-02, ERP-03, §19. Modules live in sub-packages; each one exposes only its root package to the others and
 * keeps everything else in {@code internal} (ADR-009 §3, checked by ModuleRulesTest).
 */
@SpringBootApplication
public class PmsServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(PmsServiceApplication.class, args);
    }

    /** The resort's clock: "today" is the resort's calendar day (Asia/Kolkata), not the server's. */
    @Bean
    Clock clock(@Value("${erp.pms.zone:Asia/Kolkata}") String zone) {
        return Clock.system(ZoneId.of(zone));
    }
}
