package com.agv.dispatch.controller;

import com.agv.dispatch.model.TopologyMap;
import com.agv.dispatch.service.MapService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import java.util.List;

@RestController
@RequestMapping("/api/maps")
@CrossOrigin(origins = "*")
public class MapController {
    @Autowired
    private MapService mapService;

    @GetMapping
    public List<TopologyMap> getAllMaps() {
        return mapService.getAllMaps();
    }

    @GetMapping("/{id}")
    public ResponseEntity<TopologyMap> getMap(@PathVariable String id) {
        TopologyMap map = mapService.getMap(id);
        if (map == null) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.ok(map);
    }

    @PostMapping
    public TopologyMap createMap(@RequestBody TopologyMap map) {
        return mapService.saveMap(map);
    }

    @PutMapping("/{id}")
    public ResponseEntity<TopologyMap> updateMap(@PathVariable String id, @RequestBody TopologyMap map) {
        if (mapService.getMap(id) == null) {
            return ResponseEntity.notFound().build();
        }
        map.setId(id);
        return ResponseEntity.ok(mapService.saveMap(map));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deleteMap(@PathVariable String id) {
        if (mapService.getMap(id) == null) {
            return ResponseEntity.notFound().build();
        }
        mapService.deleteMap(id);
        return ResponseEntity.noContent().build();
    }
}
