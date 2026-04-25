package com.autoscalerx.consumer;

import com.autoscalerx.engine.EwmaEngine;
import com.autoscalerx.model.ScalingEvent;
import com.autoscalerx.scaler.EcsScaler;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

/**
 * MetricsConsumer: the heart of AutoScalerX.
 *
 * Listens to the Kafka "metrics-stream" topic, feeds each RPS reading
 * into the EWMA engine, and fires scaling decisions based on the
 * smoothed signal — not the raw noisy value.
 *
 * This is the KEY insight of the project:
 *   Raw RPS is noisy → reacting to it causes flapping.
 *   EWMA-smoothed RPS is stable → decisions are predictive and calm.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class MetricsConsumer {

    private final EwmaEngine ewmaEngine;
    private final EcsScaler ecsScaler;

    @KafkaListener(topics = "${autoscalerx.kafka.topic}", groupId = "${spring.kafka.consumer.group-id}")
    public void consume(Double rawRps) {
        log.info("📊 Received metric: rawRps={:.1f}", rawRps);

        // Feed into EWMA — get back the smoothed signal
        double smoothedRps = ewmaEngine.update(rawRps);

        log.info("📈 EWMA smoothed: {:.1f} RPS (raw was {:.1f})", smoothedRps, rawRps);

        // Make scaling decision based on smoothed signal
        ScalingEvent event = makeScalingDecision(rawRps, smoothedRps);

        logEvent(event);
    }

    private ScalingEvent makeScalingDecision(double rawRps, double smoothedRps) {
        if (ewmaEngine.isSpikeDetected()) {
            // 🔴 Traffic rising — scale up proactively
            return ecsScaler.scaleUp(rawRps, smoothedRps);

        } else if (ewmaEngine.isLoadLow()) {
            // 🟢 Traffic low — scale down conservatively
            return ecsScaler.scaleDown(rawRps, smoothedRps);

        } else {
            // 🟡 Traffic in normal range — hold
            log.debug("HOLD — smoothed RPS {:.1f} within normal bounds", smoothedRps);
            return ScalingEvent.builder()
                    .direction(ScalingEvent.Direction.HOLD)
                    .rawRps(rawRps)
                    .smoothedRps(smoothedRps)
                    .newTaskCount(ecsScaler.getCurrentTaskCount())
                    .reason("Within normal operating range")
                    .build();
        }
    }

    private void logEvent(ScalingEvent event) {
        String icon = switch (event.getDirection()) {
            case SCALE_UP   -> "⬆️ ";
            case SCALE_DOWN -> "⬇️ ";
            case HOLD       -> "⏸ ";
        };
        log.info("{} {} | tasks={} | reason={}",
                icon, event.getDirection(), event.getNewTaskCount(), event.getReason());
    }
}
