package com.autoscalerx.simulator;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalTime;
import java.util.Random;

/**
 * TrafficSimulator: generates realistic RPS traffic patterns for demo/testing.
 *
 * Simulates three traffic phases:
 *   1. BASELINE  — steady low traffic (~200 RPS)
 *   2. RAMP UP   — gradual increase leading into spike (200→800 RPS)
 *   3. SPIKE     — sustained high load (800–1000 RPS)
 *   4. DRAIN     — post-spike wind-down back to baseline
 *
 * This gives the EWMA engine something meaningful to detect and lets you
 * watch the scaler react in a satisfying, demo-friendly way.
 *
 * Remove this class in production — real metrics come from CloudWatch
 * or your API gateway / ingress controller.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class TrafficSimulator {

    private final KafkaTemplate<String, Double> kafkaTemplate;

    @Value("${autoscalerx.kafka.topic}")
    private String topic;

    private final Random random = new Random();
    private int tickCount = 0;

    /**
     * Fires every 2 seconds, simulating a full traffic cycle over ~4 minutes.
     * Cycle: 30 ticks baseline → 20 ticks ramp → 30 ticks spike → 40 ticks drain → repeat
     */
    @Scheduled(fixedRate = 2000)
    public void simulateTraffic() {
        double rps = calculateRps();
        log.info("🚦 Simulating traffic: {:.1f} RPS (tick={})", rps, tickCount);
        kafkaTemplate.send(topic, rps);
        tickCount++;
    }

    private double calculateRps() {
        int phase = tickCount % 120;   // 120-tick cycle (~4 minutes at 2s intervals)

        double base;
        if (phase < 30) {
            // Phase 1: Baseline — steady ~200 RPS
            base = 200.0;
        } else if (phase < 50) {
            // Phase 2: Ramp up — linear climb from 200 to 850 RPS
            double progress = (double)(phase - 30) / 20.0;
            base = 200.0 + progress * 650.0;
        } else if (phase < 80) {
            // Phase 3: Spike — sustained high load 800–1000 RPS
            base = 850.0 + random.nextDouble() * 150.0;
        } else {
            // Phase 4: Drain — wind down back to baseline
            double progress = (double)(phase - 80) / 40.0;
            base = 850.0 - progress * 650.0;
        }

        // Add realistic noise ±5%
        double noise = (random.nextDouble() - 0.5) * base * 0.05;
        return Math.max(0, base + noise);
    }
}
