package com.agv.dispatch.model;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class Task {
    private String id;
    private TaskType type;
    private String pickupNodeId;
    private String dropoffNodeId;
    private TaskStatus status;
    private String assignedAgvId;
    private double priority;
    private long createdAt;
    private long startedAt;
    private long completedAt;

    public enum TaskType {
        TRANSPORT,
        CHARGING,
        MAINTENANCE
    }

    public enum TaskStatus {
        PENDING,
        ASSIGNED,
        IN_PROGRESS,
        COMPLETED,
        FAILED,
        CANCELLED
    }
}
