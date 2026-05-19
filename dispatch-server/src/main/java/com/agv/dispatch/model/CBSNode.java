package com.agv.dispatch.model;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import java.util.List;
import java.util.Map;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class CBSNode {
    private Map<String, Path> paths;
    private List<Constraint> constraints;
    private double cost;

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Constraint {
        private String agvId;
        private String nodeId;
        private int startTime;
        private int endTime;
        private boolean isNegative;
    }
}
