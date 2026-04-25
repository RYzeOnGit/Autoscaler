package com.autoscalerx.engine;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Slf4j
@Component
public class EwmaEngine {

    private final double alpha;
    private final double spikeThreshold;

    private double smoothedValue = 0.0;
    private boolean initialized = false;

    public EwmaEngine(
            @Value("${autoscalerx.ewma.alpha:0.3}") double alpha,
            @Value("${autoscalerx.ewma.spike-threshold:600.0}") double spikeThreshold) {
        this.alpha = alpha;
        this.spikeThreshold = spikeThreshold;
    }

    public double update(double rawRps) {
        if (!initialized) {
            smoothedValue = rawRps;
            initialized = true;
        } else {
            smoothedValue = alpha * rawRps + (1 - alpha) * smoothedValue;
        }

        log.debug("EWMA update -> raw={} smoothed={} threshold={}", rawRps, smoothedValue, spikeThreshold);
        return smoothedValue;
    }

    public boolean isSpikeDetected() {
        return smoothedValue >= spikeThreshold;
    }

    public boolean isLoadLow() {
        return smoothedValue < spikeThreshold * 0.4;
    }

    public double getSmoothedValue() {
        return smoothedValue;
    }

    public void reset() {
        smoothedValue = 0.0;
        initialized = false;
    }
}
