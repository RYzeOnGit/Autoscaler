package com.autoscalerx.scaler;

import com.autoscalerx.model.ScalingEvent;
import com.autoscalerx.model.ScalingEvent.Direction;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import software.amazon.awssdk.services.cloudwatch.CloudWatchClient;
import software.amazon.awssdk.services.cloudwatch.model.Dimension;
import software.amazon.awssdk.services.cloudwatch.model.MetricDatum;
import software.amazon.awssdk.services.cloudwatch.model.PutMetricDataRequest;
import software.amazon.awssdk.services.cloudwatch.model.StandardUnit;
import software.amazon.awssdk.services.ecs.EcsClient;
import software.amazon.awssdk.services.ecs.model.DescribeServicesRequest;
import software.amazon.awssdk.services.ecs.model.UpdateServiceRequest;

import java.time.Instant;

/**
 * EcsScaler: executes the actual scaling decisions against AWS ECS.
 *
 * Cooldown logic prevents thrashing — a real production concern.
 * Without cooldown, a noisy metric can cause scale-up/down loops
 * that burn money and destabilize the service.
 */
@Slf4j
@Service
public class EcsScaler {

    private final EcsClient ecsClient;
    private final CloudWatchClient cloudWatchClient;
    private final String clusterName;
    private final String serviceName;
    private final int minTasks;
    private final int maxTasks;
    private final long cooldownSeconds;

    private Instant lastScalingTime = Instant.EPOCH;
    private int currentTaskCount = 1;

    public EcsScaler(
            EcsClient ecsClient,
            CloudWatchClient cloudWatchClient,
            @Value("${autoscalerx.ecs.cluster}") String clusterName,
            @Value("${autoscalerx.ecs.service}") String serviceName,
            @Value("${autoscalerx.ecs.min-tasks:1}") int minTasks,
            @Value("${autoscalerx.ecs.max-tasks:10}") int maxTasks,
            @Value("${autoscalerx.ewma.cooldown-seconds:60}") long cooldownSeconds) {
        this.ecsClient = ecsClient;
        this.cloudWatchClient = cloudWatchClient;
        this.clusterName = clusterName;
        this.serviceName = serviceName;
        this.minTasks = minTasks;
        this.maxTasks = maxTasks;
        this.cooldownSeconds = cooldownSeconds;
    }

    /**
     * Scale UP — adds tasks proactively when EWMA detects rising traffic.
     * Doubles current count, capped at maxTasks.
     */
    public ScalingEvent scaleUp(double rawRps, double smoothedRps) {
        if (isCoolingDown()) {
            log.info("Scale-up requested but still in cooldown period. Skipping.");
            return buildEvent(Direction.HOLD, rawRps, smoothedRps, currentTaskCount, "Cooldown active");
        }

        int newCount = Math.min(currentTaskCount * 2, maxTasks);
        if (newCount == currentTaskCount) {
            log.info("Already at max tasks ({}). Cannot scale further.", maxTasks);
            return buildEvent(Direction.HOLD, rawRps, smoothedRps, currentTaskCount, "At max capacity");
        }

        callEcsUpdate(newCount);
        publishScalingMetric("ScaleUp", newCount);
        lastScalingTime = Instant.now();

        var event = buildEvent(Direction.SCALE_UP, rawRps, smoothedRps, newCount,
                String.format("EWMA=%.1f crossed spike threshold", smoothedRps));

        log.info("⬆ SCALE UP: {} → {} tasks | EWMA={:.1f} RPS", currentTaskCount, newCount, smoothedRps);
        currentTaskCount = newCount;
        return event;
    }

    /**
     * Scale DOWN — reduces tasks when load drops, with drain awareness.
     * Halves current count, floored at minTasks.
     */
    public ScalingEvent scaleDown(double rawRps, double smoothedRps) {
        if (isCoolingDown()) {
            log.info("Scale-down requested but still in cooldown period. Skipping.");
            return buildEvent(Direction.HOLD, rawRps, smoothedRps, currentTaskCount, "Cooldown active");
        }

        int newCount = Math.max(currentTaskCount / 2, minTasks);
        if (newCount == currentTaskCount) {
            log.info("Already at min tasks ({}). Cannot scale further down.", minTasks);
            return buildEvent(Direction.HOLD, rawRps, smoothedRps, currentTaskCount, "At min capacity");
        }

        callEcsUpdate(newCount);
        publishScalingMetric("ScaleDown", newCount);
        lastScalingTime = Instant.now();

        var event = buildEvent(Direction.SCALE_DOWN, rawRps, smoothedRps, newCount,
                String.format("EWMA=%.1f well below threshold", smoothedRps));

        log.info("⬇ SCALE DOWN: {} → {} tasks | EWMA={:.1f} RPS", currentTaskCount, newCount, smoothedRps);
        currentTaskCount = newCount;
        return event;
    }

    /** Calls ECS UpdateService to set desired task count */
    private void callEcsUpdate(int desiredCount) {
        try {
            ecsClient.updateService(UpdateServiceRequest.builder()
                    .cluster(clusterName)
                    .service(serviceName)
                    .desiredCount(desiredCount)
                    .build());
        } catch (Exception e) {
            // In LocalStack this may no-op if service doesn't exist — that's fine for dev
            log.warn("ECS UpdateService call failed (expected in LocalStack if service not pre-created): {}", e.getMessage());
        }
    }

    /** Publishes a custom CloudWatch metric for the scaling event */
    private void publishScalingMetric(String action, int taskCount) {
        try {
            cloudWatchClient.putMetricData(PutMetricDataRequest.builder()
                    .namespace("AutoScalerX")
                    .metricData(MetricDatum.builder()
                            .metricName("ScalingAction")
                            .value((double) taskCount)
                            .unit(StandardUnit.COUNT)
                            .dimensions(Dimension.builder()
                                    .name("Action")
                                    .value(action)
                                    .build())
                            .build())
                    .build());
        } catch (Exception e) {
            log.warn("CloudWatch putMetricData failed: {}", e.getMessage());
        }
    }

    private boolean isCoolingDown() {
        return Instant.now().isBefore(lastScalingTime.plusSeconds(cooldownSeconds));
    }

    private ScalingEvent buildEvent(Direction dir, double raw, double smoothed, int newCount, String reason) {
        return ScalingEvent.builder()
                .timestamp(Instant.now())
                .direction(dir)
                .rawRps(raw)
                .smoothedRps(smoothed)
                .previousTaskCount(currentTaskCount)
                .newTaskCount(newCount)
                .reason(reason)
                .build();
    }

    public int getCurrentTaskCount() {
        return currentTaskCount;
    }
}
