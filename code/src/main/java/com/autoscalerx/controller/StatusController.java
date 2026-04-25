package com.autoscalerx.controller;

import com.autoscalerx.demo.DemoTrafficRunner;
import com.autoscalerx.engine.EwmaEngine;
import com.autoscalerx.model.ScalingEvent;
import com.autoscalerx.scaler.EcsScaler;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.core.env.Environment;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;

@RestController
public class StatusController {

    private final EwmaEngine ewmaEngine;
    private final EcsScaler ecsScaler;
    private final Environment environment;
    private final ObjectProvider<DemoTrafficRunner> demoRunnerProvider;

    public StatusController(
            EwmaEngine ewmaEngine,
            EcsScaler ecsScaler,
            Environment environment,
            ObjectProvider<DemoTrafficRunner> demoRunnerProvider) {
        this.ewmaEngine = ewmaEngine;
        this.ecsScaler = ecsScaler;
        this.environment = environment;
        this.demoRunnerProvider = demoRunnerProvider;
    }

    @GetMapping("/api/status")
    public Map<String, Object> status() {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("activeProfiles", environment.getActiveProfiles());
        payload.put("smoothedRps", ewmaEngine.getSmoothedValue());
        payload.put("currentTasks", ecsScaler.getCurrentTaskCount());

        DemoTrafficRunner demo = demoRunnerProvider.getIfAvailable();
        if (demo != null) {
            ScalingEvent event = demo.getLastEvent();
            payload.put("demoTick", demo.getTickCount());
            payload.put("lastRawRps", demo.getLastRawRps());
            payload.put("lastDecision", event != null ? event.getDirection() : "N/A");
            payload.put("lastReason", event != null ? event.getReason() : "N/A");
        }
        return payload;
    }
}
