package com.anomaly.producer.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/**
 * Auto-starts the log simulator on application boot in the dev profile.
 * In production, the simulator would be replaced by real log agent integrations.
 */
@Slf4j
@Component
@Profile("dev")
@RequiredArgsConstructor
public class SimulatorStartupRunner implements ApplicationRunner {

    private final LogSimulatorService simulatorService;

    @Override
    public void run(ApplicationArguments args) {
        log.info("Dev profile detected — auto-starting log simulator");
        simulatorService.start();
    }
}
