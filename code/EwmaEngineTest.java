package com.autoscalerx;

import com.autoscalerx.engine.EwmaEngine;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/**
 * Unit tests for the EWMA engine.
 *
 * These are the tests an interviewer will ask about.
 * They prove the algorithm is correct, not just that it "works".
 */
class EwmaEngineTest {

    private EwmaEngine engine;

    private static final double ALPHA = 0.3;
    private static final double SPIKE_THRESHOLD = 600.0;
    private static final double TOLERANCE = 0.01;

    @BeforeEach
    void setUp() {
        engine = new EwmaEngine(ALPHA, SPIKE_THRESHOLD);
    }

    @Test
    @DisplayName("First reading seeds the EWMA with that value, not zero")
    void firstReadingSeedsCorrectly() {
        double result = engine.update(400.0);
        assertThat(result).isEqualTo(400.0, within(TOLERANCE));
    }

    @Test
    @DisplayName("EWMA formula is applied correctly on second reading")
    void ewmaFormulaCorrect() {
        engine.update(400.0);                     // seed = 400
        double result = engine.update(600.0);     // α*600 + (1-α)*400 = 180 + 280 = 460

        double expected = ALPHA * 600.0 + (1 - ALPHA) * 400.0;
        assertThat(result).isEqualTo(expected, within(TOLERANCE));
    }

    @Test
    @DisplayName("Gradual traffic rise is smoothed — spike not detected too early")
    void gradualRiseIsSmoothed() {
        // Feed increasing traffic gradually
        double[] readings = {200, 250, 300, 350, 400, 450, 500};
        for (double rps : readings) {
            engine.update(rps);
        }
        // Smoothed value should lag behind raw — not yet at spike threshold
        assertThat(engine.isSpikeDetected()).isFalse();
        assertThat(engine.getSmoothedValue()).isLessThan(SPIKE_THRESHOLD);
    }

    @Test
    @DisplayName("Sudden spike is detected after sustained high readings")
    void spikeDetectedAfterSustainedHighLoad() {
        // Seed with baseline
        for (int i = 0; i < 5; i++) engine.update(200.0);

        // Slam with high traffic
        for (int i = 0; i < 10; i++) engine.update(900.0);

        assertThat(engine.isSpikeDetected()).isTrue();
        assertThat(engine.getSmoothedValue()).isGreaterThanOrEqualTo(SPIKE_THRESHOLD);
    }

    @Test
    @DisplayName("Single noisy spike does NOT trigger scale-up (EWMA smooths it out)")
    void singleNoisySpikeIgnored() {
        // This is the KEY test — proves EWMA protects against flapping
        for (int i = 0; i < 5; i++) engine.update(200.0);  // baseline

        engine.update(900.0);  // one noisy outlier

        // EWMA should have dampened this — smoothed value still below threshold
        assertThat(engine.isSpikeDetected()).isFalse();
    }

    @Test
    @DisplayName("Load is detected as low after sustained low readings")
    void lowLoadDetectedCorrectly() {
        // Start high
        for (int i = 0; i < 5; i++) engine.update(800.0);

        // Drop to very low
        for (int i = 0; i < 15; i++) engine.update(50.0);

        assertThat(engine.isLoadLow()).isTrue();
    }

    @Test
    @DisplayName("Reset clears smoothed state")
    void resetClearsState() {
        engine.update(900.0);
        engine.update(900.0);
        engine.reset();

        // After reset, next reading should re-seed from scratch
        double result = engine.update(100.0);
        assertThat(result).isEqualTo(100.0, within(TOLERANCE));
        assertThat(engine.isSpikeDetected()).isFalse();
    }
}
