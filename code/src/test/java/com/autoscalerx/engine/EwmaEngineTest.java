package com.autoscalerx.engine;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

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
    @DisplayName("First reading seeds the EWMA with that value")
    void firstReadingSeedsCorrectly() {
        double result = engine.update(400.0);
        assertThat(result).isEqualTo(400.0, within(TOLERANCE));
    }

    @Test
    @DisplayName("EWMA formula is applied correctly on second reading")
    void ewmaFormulaCorrect() {
        engine.update(400.0);
        double result = engine.update(600.0);

        double expected = ALPHA * 600.0 + (1 - ALPHA) * 400.0;
        assertThat(result).isEqualTo(expected, within(TOLERANCE));
    }

    @Test
    @DisplayName("Single noisy spike does not trigger spike detection")
    void singleNoisySpikeIgnored() {
        for (int i = 0; i < 5; i++) {
            engine.update(200.0);
        }
        engine.update(900.0);
        assertThat(engine.isSpikeDetected()).isFalse();
    }
}
