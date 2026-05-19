package com.agv.dispatch.model;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class Conflict {
    private String agvId1;
    private String agvId2;
    private String nodeId;
    private int timeStep;
    private ConflictType type;

    public enum ConflictType {
        VERTEX,
        EDGE,
        FOLLOWING
    }
}
