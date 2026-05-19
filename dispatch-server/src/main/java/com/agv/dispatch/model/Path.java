package com.agv.dispatch.model;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import java.util.List;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class Path {
    private String agvId;
    private List<TimePoint> waypoints;
    private double totalDistance;
    private long estimatedDuration;
    private long createdAt;
}
