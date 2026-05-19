package com.agv.dispatch.controller;

import com.agv.dispatch.model.Path;
import com.agv.dispatch.model.TopologyMap;
import com.agv.dispatch.service.CBSService;
import com.agv.dispatch.service.MapService;
import com.agv.dispatch.service.PathPlanningService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import java.util.Map;

@RestController
@RequestMapping("/api/path-planning")
@CrossOrigin(origins = "*")
public class PathPlanningController {
    @Autowired
    private PathPlanningService pathPlanningService;

    @Autowired
    private CBSService cbsService;

    @Autowired
    private MapService mapService;

    @PostMapping("/single")
    public ResponseEntity<Path> planSinglePath(
            @RequestParam String agvId,
            @RequestParam String startNodeId,
            @RequestParam String goalNodeId,
            @RequestParam String mapId) {
        TopologyMap map = mapService.getMap(mapId);
        if (map == null) {
            return ResponseEntity.notFound().build();
        }
        Path path = pathPlanningService.planPath(agvId, startNodeId, goalNodeId, map,
                Map.of(), java.util.Collections.emptyList());
        if (path == null) {
            return ResponseEntity.noContent().build();
        }
        return ResponseEntity.ok(path);
    }

    @PostMapping("/multi")
    public ResponseEntity<Map<String, Path>> planMultiPaths(
            @RequestBody Map<String, String> agvStartGoals,
            @RequestParam String mapId) {
        TopologyMap map = mapService.getMap(mapId);
        if (map == null) {
            return ResponseEntity.notFound().build();
        }
        Map<String, Path> paths = cbsService.planMultiAgentPaths(agvStartGoals, map);
        if (paths.isEmpty()) {
            return ResponseEntity.noContent().build();
        }
        return ResponseEntity.ok(paths);
    }
}
