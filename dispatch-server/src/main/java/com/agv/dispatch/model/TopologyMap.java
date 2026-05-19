package com.agv.dispatch.model;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import java.util.List;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class TopologyMap {
    private String id;
    private String name;
    private List<MapNode> nodes;
    private List<MapEdge> edges;
    private double width;
    private double height;
}
