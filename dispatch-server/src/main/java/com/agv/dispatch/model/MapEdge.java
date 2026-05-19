package com.agv.dispatch.model;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class MapEdge {
    private String id;
    private String fromNodeId;
    private String toNodeId;
    private EdgeDirection direction;
    private double weight;
    private boolean bidirectional;

    public enum EdgeDirection {
        FORWARD,
        BACKWARD,
        BIDIRECTIONAL
    }
}
