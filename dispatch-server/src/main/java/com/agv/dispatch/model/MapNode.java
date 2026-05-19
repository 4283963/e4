package com.agv.dispatch.model;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class MapNode {
    private String id;
    private Point position;
    private NodeType type;
    private boolean isChargingStation;

    public enum NodeType {
        NORMAL,
        CHARGING,
        PICKUP,
        DROPOFF,
        INTERSECTION
    }
}
