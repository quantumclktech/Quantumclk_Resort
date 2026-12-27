package com.quantumclk.erp.pms.rooms.internal;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/** Turns on Spring's scheduler for the room block job (2.3-M4, D-474); the job itself checks erp.pms.block-job.enabled. */
@Configuration(proxyBeanMethods = false)
@EnableScheduling
class BlockJobConfig {
}
