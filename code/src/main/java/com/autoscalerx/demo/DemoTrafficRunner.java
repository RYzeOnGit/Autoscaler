package com.autoscalerx.demo;

import com.autoscalerx.engine.EwmaEngine;
import com.autoscalerx.model.ScalingEvent;
import com.autoscalerx.scaler.EcsScaler;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.Random;

@Slf4j
@Component
@Profile("demo")
@RequiredArgsConstructor
public class DemoTrafficRunner {

    private final EwmaEngine ewmaEngine;
    private final EcsScaler ecsScaler;

    private final Random random = new Random();
    private int tickCount = 0;
    private volatile ScalingEvent lastEvent;
    private volatile double lastRawRps;

    @Scheduled(fixedRate = 2000)
    public void runTick() {
        double rawRps = calculateRps();
        double smoothed = ewmaEngine.update(rawRps);
        lastRawRps = rawRps;

        ScalingEvent event;
        if (ewmaEngine.isSpikeDetected()) {
            event = ecsScaler.scaleUp(rawRps, smoothed);
        } else if (ewmaEngine.isLoadLow()) {
            event = ecsScaler.scaleDown(rawRps, smoothed);
        } else {
            event = ScalingEvent.builder()
                    .direction(ScalingEvent.Direction.HOLD)
                    .rawRps(rawRps)
                    .smoothedRps(smoothed)
                    .newTaskCount(ecsScaler.getCurrentTaskCount())
                    .reason("Within normal operating range")
                    .build();
        }
        lastEvent = event;
        tickCount++;

        log.info("demo tick={} raw={} smoothed={} decision={} tasks={}",
                tickCount, rawRps, smoothed, event.getDirection(), event.getNewTaskCount());
    }

    private double calculateRps() {
        int phase = tickCount % 120;
        double base;
        if (phase < 30) {
            base = 200.0;
        } else if (phase < 50) {
            double progress = (double) (phase - 30) / 20.0;
            base = 200.0 + progress * 650.0;
        } else if (phase < 80) {
            base = 850.0 + random.nextDouble() * 150.0;
        } else {
            double progress = (double) (phase - 80) / 40.0;
            base = 850.0 - progress * 650.0;
        }
        double noise = (random.nextDouble() - 0.5) * base * 0.05;
        return Math.max(0, base + noise);
    }

    public int getTickCount() {
        return tickCount;
    }

    public ScalingEvent getLastEvent() {
        return lastEvent;
    }

    public double getLastRawRps() {
        return lastRawRps;
    }
}
