package com.agv.dispatch.service;

import com.agv.dispatch.model.AGV;
import com.agv.dispatch.model.Path;
import com.agv.dispatch.model.Point;
import com.agv.dispatch.model.Task;
import com.agv.dispatch.model.TimePoint;
import org.springframework.stereotype.Service;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class AGVManager {
    private final Map<String, AGV> agvs = new ConcurrentHashMap<>();
    private final Map<String, String> channelToAgv = new ConcurrentHashMap<>();

    public AGV registerAGV(AGV agv) {
        if (agv.getId() == null || agv.getId().isEmpty()) {
            agv.setId(UUID.randomUUID().toString());
        }
        agv.setLastUpdateTime(System.currentTimeMillis());
        agvs.put(agv.getId(), agv);
        return agv;
    }

    public void unregisterAGV(String agvId) {
        agvs.remove(agvId);
    }

    public AGV getAGV(String agvId) {
        return agvs.get(agvId);
    }

    public List<AGV> getAllAGVs() {
        return new ArrayList<>(agvs.values());
    }

    public void updateAGVPosition(String agvId, Point position, String nodeId) {
        AGV agv = agvs.get(agvId);
        if (agv != null) {
            agv.setCurrentPosition(position);
            agv.setCurrentNodeId(nodeId);
            agv.setLastUpdateTime(System.currentTimeMillis());
            updatePathProgress(agv);
        }
    }

    public void updateAGVStatus(String agvId, AGV.AGVStatus status) {
        AGV agv = agvs.get(agvId);
        if (agv != null) {
            agv.setStatus(status);
            agv.setLastUpdateTime(System.currentTimeMillis());
        }
    }

    public void updateAGVBattery(String agvId, double batteryLevel) {
        AGV agv = agvs.get(agvId);
        if (agv != null) {
            agv.setBatteryLevel(batteryLevel);
            agv.setLastUpdateTime(System.currentTimeMillis());
        }
    }

    public void assignPath(String agvId, Path path) {
        AGV agv = agvs.get(agvId);
        if (agv != null) {
            agv.setCurrentPath(path);
            agv.setCurrentPathIndex(0);
            agv.setStatus(AGV.AGVStatus.MOVING);
        }
    }

    public void assignTask(String agvId, Task task) {
        AGV agv = agvs.get(agvId);
        if (agv != null) {
            agv.setCurrentTask(task);
            agv.setLastUpdateTime(System.currentTimeMillis());
        }
    }

    public void clearCurrentTask(String agvId) {
        AGV agv = agvs.get(agvId);
        if (agv != null) {
            agv.setCurrentTask(null);
            agv.setCurrentPath(null);
            agv.setCurrentPathIndex(0);
        }
    }

    public List<AGV> getAvailableAGVs() {
        return agvs.values().stream()
                .filter(agv -> agv.getStatus() == AGV.AGVStatus.IDLE)
                .toList();
    }

    public void associateChannel(String agvId, String channelId) {
        channelToAgv.put(channelId, agvId);
    }

    public void disassociateChannel(String channelId) {
        String agvId = channelToAgv.remove(channelId);
        if (agvId != null) {
            AGV agv = agvs.get(agvId);
            if (agv != null) {
                agv.setStatus(AGV.AGVStatus.OFFLINE);
            }
        }
    }

    public String getAgvIdByChannel(String channelId) {
        return channelToAgv.get(channelId);
    }

    private void updatePathProgress(AGV agv) {
        Path path = agv.getCurrentPath();
        if (path == null) return;

        List<TimePoint> waypoints = path.getWaypoints();
        int currentIndex = agv.getCurrentPathIndex();

        for (int i = currentIndex; i < waypoints.size(); i++) {
            TimePoint wp = waypoints.get(i);
            double distance = agv.getCurrentPosition().distanceTo(wp.getPosition());
            if (distance < 0.5) {
                agv.setCurrentPathIndex(i);
                if (i == waypoints.size() - 1) {
                    agv.setCurrentPath(null);
                    agv.setCurrentPathIndex(0);
                }
                break;
            }
        }
    }
}
