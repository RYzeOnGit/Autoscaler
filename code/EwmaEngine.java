package com.autoscalerx.engine;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Exponential Weighted Moving Average (EWMA) Prediction Engine
 *
 * Formula:  S_t = α * X_t + (1 - α) * S_(t-1)
 *
 *   α (alpha)  = smoothing factor between 0 and 1
 *   X_t        = current raw RPS reading
 *   S_t        = smoothed value (our prediction signal)
 *
 * High α → reacts fast to new data (more sensitive, more noisy)
 * Low α  → reacts slowly, follows long-term trend (more stable)
 *
 * We use α=0.3 by default — tunable in application.yml.
 *
 * WHY EWMA over a simple moving average?
 *   - No fixed window size needed
 *   - More recent data naturally weighted higher
 *   - O(1) memory — only stores one value
 *   - Dead simple to explain on a whiteboard
 */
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

    /**
     * Feed a new raw RPS reading into the EWMA.
     * Returns the updated smoothed value.
     */
    public double update(double rawRps) {
        if (!initialized) {
            // Seed with first reading so we don't start from 0
            smoothedValue = rawRps;
            initialized = true;
        } else {
            smoothedValue = alpha * rawRps + (1 - alpha) * smoothedValue;
        }

        log.debug("EWMA update → raw={:.1f}  smoothed={:.1f}  threshold={:.1f}",
                rawRps, smoothedValue, spikeThreshold);

        return smoothedValue;
    }

    /**
     * Returns true if the smoothed signal has crossed the spike threshold.
     * Predictive: we act when smoothed value rises, BEFORE raw hits peak.
     */
    public boolean isSpikeDetected() {
        return smoothedValue >= spikeThreshold;
    }

    /**
     * Returns true when load has clearly dropped — used for scale-down decisions.
     * We scale down conservatively at 40% of spike threshold.
     */
    public boolean isLoadLow() {
        return smoothedValue < spikeThreshold * 0.4;
    }

    public double getSmoothedValue() {
        return smoothedValue;
    }

    /** Reset — useful for testing or after a major traffic pattern change */
    public void reset() {
        smoothedValue = 0.0;
        initialized = false;
    }
}
