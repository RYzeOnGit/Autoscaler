package com.autoscalerx.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ScalingEvent {

    public enum Direction {
        SCALE_UP,
        SCALE_DOWN,
        HOLD
    }

    private Instant timestamp;
    private Direction direction;
    private double rawRps;
    private double smoothedRps;
    private int previousTaskCount;
    private int newTaskCount;
    private String reason;
}
