package com.agv.dispatch.model;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class TimePoint {
    private String nodeId;
    private Point position;
    private long timestamp;

    public TimePoint(String nodeId, Point position) {
        this.nodeId = nodeId;
        this.position = position;
        this.timestamp = System.currentTimeMillis();
    }
}
