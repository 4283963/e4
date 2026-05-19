package com.agv.dispatch.model;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import java.util.List;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class AGV {
    private String id;
    private String name;
    private AGVStatus status;
    private Point currentPosition;
    private String currentNodeId;
    private double batteryLevel;
    private double speed;
    private double maxLoad;
    private double currentLoad;
    private Path currentPath;
    private int currentPathIndex;
    private Task currentTask;
    private List<String> capabilities;
    private long lastUpdateTime;

    public enum AGVStatus {
        IDLE,
        MOVING,
        LOADING,
        UNLOADING,
        CHARGING,
        WAITING,
        ERROR,
        OFFLINE
    }
}
