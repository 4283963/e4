package com.agv.dispatch.controller;

import com.agv.dispatch.model.NoGoZone;
import com.agv.dispatch.service.NoGoZoneService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/nogo-zones")
@CrossOrigin(origins = "*")
public class NoGoZoneController {

    @Autowired
    private NoGoZoneService noGoZoneService;

    @GetMapping
    public List<NoGoZone> getAllZones(
            @RequestParam(required = false) String mapId,
            @RequestParam(required = false, defaultValue = "false") boolean activeOnly) {
        if (mapId != null && activeOnly) {
            return noGoZoneService.getActiveZonesForMap(mapId);
        } else if (mapId != null) {
            return noGoZoneService.getAllZones().stream()
                    .filter(z -> mapId.equals(z.getMapId()))
                    .toList();
        } else if (activeOnly) {
            return noGoZoneService.getActiveZones();
        }
        return noGoZoneService.getAllZones();
    }

    @GetMapping("/{id}")
    public ResponseEntity<NoGoZone> getZone(@PathVariable String id) {
        NoGoZone zone = noGoZoneService.getZone(id);
        if (zone == null) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.ok(zone);
    }

    @PostMapping
    public ResponseEntity<NoGoZone> createZone(@RequestBody NoGoZone zone) {
        if (zone.getMapId() == null || zone.getArea() == null) {
            return ResponseEntity.badRequest().build();
        }
        if (zone.getName() == null || zone.getName().isEmpty()) {
            zone.setName("Zone " + System.currentTimeMillis());
        }
        if (zone.getType() == null) {
            zone.setType(NoGoZone.ZoneType.TEMPORARY_OBSTACLE);
        }
        if (zone.getCreatedBy() == null) {
            zone.setCreatedBy("api");
        }
        NoGoZone created = noGoZoneService.createZone(zone);
        return ResponseEntity.ok(created);
    }

    @PostMapping("/quick")
    public ResponseEntity<NoGoZone> createQuickZone(
            @RequestParam String mapId,
            @RequestParam double minX,
            @RequestParam double minY,
            @RequestParam double maxX,
            @RequestParam double maxY,
            @RequestParam(required = false) String name,
            @RequestParam(required = false) String reason,
            @RequestParam(required = false, defaultValue = "0") long durationMs) {

        NoGoZone zone = NoGoZone.create(
                mapId,
                name != null ? name : "临时故障区",
                new NoGoZone.Rectangle(minX, minY, maxX, maxY),
                NoGoZone.ZoneType.TEMPORARY_OBSTACLE,
                reason != null ? reason : "用户标记的临时禁行区",
                durationMs,
                "api-quick"
        );

        NoGoZone created = noGoZoneService.createZone(zone);
        return ResponseEntity.ok(created);
    }

    @PutMapping("/{id}")
    public ResponseEntity<NoGoZone> updateZone(
            @PathVariable String id,
            @RequestBody NoGoZone updatedZone) {
        NoGoZone zone = noGoZoneService.updateZone(id, updatedZone);
        if (zone == null) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.ok(zone);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> clearZone(@PathVariable String id) {
        boolean deleted = noGoZoneService.clearZone(id);
        if (!deleted) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping("/map/{mapId}")
    public ResponseEntity<Void> clearAllZonesForMap(@PathVariable String mapId) {
        noGoZoneService.clearAllZonesForMap(mapId);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{id}/extend")
    public ResponseEntity<NoGoZone> extendZoneDuration(
            @PathVariable String id,
            @RequestParam long additionalMs) {
        NoGoZone zone = noGoZoneService.getZone(id);
        if (zone == null) {
            return ResponseEntity.notFound().build();
        }
        if (zone.getExpiresAt() > 0) {
            zone.setExpiresAt(zone.getExpiresAt() + additionalMs);
        } else {
            zone.setExpiresAt(System.currentTimeMillis() + additionalMs);
        }
        NoGoZone updated = noGoZoneService.updateZone(id, zone);
        return ResponseEntity.ok(updated);
    }

    @GetMapping("/check-point")
    public ResponseEntity<Map<String, Boolean>> checkPoint(
            @RequestParam String mapId,
            @RequestParam double x,
            @RequestParam double y) {
        boolean blocked = noGoZoneService.isPointInAnyZone(mapId, x, y);
        return ResponseEntity.ok(Map.of("blocked", blocked));
    }

    @GetMapping("/blocked-nodes")
    public ResponseEntity<List<String>> getBlockedNodes(
            @RequestParam String mapId,
            @RequestBody(required = false) com.agv.dispatch.model.TopologyMap topologyMap) {
        if (topologyMap == null) {
            topologyMap = new com.agv.dispatch.service.MapService().getMap(mapId);
        }
        if (topologyMap == null) {
            return ResponseEntity.badRequest().build();
        }
        return ResponseEntity.ok(noGoZoneService.getBlockedNodeIds(mapId, topologyMap).stream().toList());
    }
}
