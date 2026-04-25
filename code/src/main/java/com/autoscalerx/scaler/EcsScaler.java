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
import software.amazon.awssdk.services.ecs.model.UpdateServiceRequest;

import java.time.Instant;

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
    private final boolean dryRun;

    private Instant lastScalingTime = Instant.EPOCH;
    private int currentTaskCount = 1;

    public EcsScaler(
            EcsClient ecsClient,
            CloudWatchClient cloudWatchClient,
            @Value("${autoscalerx.ecs.cluster}") String clusterName,
            @Value("${autoscalerx.ecs.service}") String serviceName,
            @Value("${autoscalerx.ecs.min-tasks:1}") int minTasks,
            @Value("${autoscalerx.ecs.max-tasks:10}") int maxTasks,
            @Value("${autoscalerx.ewma.cooldown-seconds:60}") long cooldownSeconds,
            @Value("${autoscalerx.demo.dry-run:false}") boolean dryRun) {
        this.ecsClient = ecsClient;
        this.cloudWatchClient = cloudWatchClient;
        this.clusterName = clusterName;
        this.serviceName = serviceName;
        this.minTasks = minTasks;
        this.maxTasks = maxTasks;
        this.cooldownSeconds = cooldownSeconds;
        this.dryRun = dryRun;
    }

    public ScalingEvent scaleUp(double rawRps, double smoothedRps) {
        if (isCoolingDown()) {
            return buildEvent(Direction.HOLD, rawRps, smoothedRps, currentTaskCount, "Cooldown active");
        }

        int newCount = Math.min(currentTaskCount * 2, maxTasks);
        if (newCount == currentTaskCount) {
            return buildEvent(Direction.HOLD, rawRps, smoothedRps, currentTaskCount, "At max capacity");
        }

        callEcsUpdate(newCount);
        publishScalingMetric("ScaleUp", newCount);
        lastScalingTime = Instant.now();

        var event = buildEvent(Direction.SCALE_UP, rawRps, smoothedRps, newCount,
                String.format("EWMA %.2f crossed threshold", smoothedRps));
        currentTaskCount = newCount;
        return event;
    }

    public ScalingEvent scaleDown(double rawRps, double smoothedRps) {
        if (isCoolingDown()) {
            return buildEvent(Direction.HOLD, rawRps, smoothedRps, currentTaskCount, "Cooldown active");
        }

        int newCount = Math.max(currentTaskCount / 2, minTasks);
        if (newCount == currentTaskCount) {
            return buildEvent(Direction.HOLD, rawRps, smoothedRps, currentTaskCount, "At min capacity");
        }

        callEcsUpdate(newCount);
        publishScalingMetric("ScaleDown", newCount);
        lastScalingTime = Instant.now();

        var event = buildEvent(Direction.SCALE_DOWN, rawRps, smoothedRps, newCount,
                String.format("EWMA %.2f below threshold", smoothedRps));
        currentTaskCount = newCount;
        return event;
    }

    private void callEcsUpdate(int desiredCount) {
        if (dryRun) {
            log.info("[DRY_RUN] ECS desiredCount -> {}", desiredCount);
            return;
        }
        try {
            ecsClient.updateService(UpdateServiceRequest.builder()
                    .cluster(clusterName)
                    .service(serviceName)
                    .desiredCount(desiredCount)
                    .build());
        } catch (Exception e) {
            log.warn("ECS UpdateService failed: {}", e.getMessage());
        }
    }

    private void publishScalingMetric(String action, int taskCount) {
        if (dryRun) {
            log.info("[DRY_RUN] CloudWatch metric action={} taskCount={}", action, taskCount);
            return;
        }
        try {
            cloudWatchClient.putMetricData(PutMetricDataRequest.builder()
                    .namespace("AutoScalerX")
                    .metricData(MetricDatum.builder()
                            .metricName("ScalingAction")
                            .value((double) taskCount)
                            .unit(StandardUnit.COUNT)
                            .dimensions(Dimension.builder().name("Action").value(action).build())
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
