package com.agv.dispatch.model;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(of = {"nodeId", "timeStep"})
public class State {
    private String nodeId;
    private int timeStep;
    private double gValue;
    private double hValue;
    private State parent;
    private boolean isWaiting;
    private int waitSteps;

    public State(String nodeId, int timeStep, double gValue, double hValue, State parent) {
        this.nodeId = nodeId;
        this.timeStep = timeStep;
        this.gValue = gValue;
        this.hValue = hValue;
        this.parent = parent;
        this.isWaiting = false;
        this.waitSteps = 0;
    }

    public double getFValue() {
        return gValue + hValue;
    }
}
