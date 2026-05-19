package com.agv.dispatch.service;

import com.agv.dispatch.model.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

@Service
public class NoGoZoneService {
    private static final Logger logger = LoggerFactory.getLogger(NoGoZoneService.class);

    private final Map<String, NoGoZone> zones = new ConcurrentHashMap<>();

    @Autowired
    private AGVReRoutingService reRoutingService;

    public NoGoZone createZone(NoGoZone zone) {
        if (zone.getId() == null || zone.getId().isEmpty()) {
            zone.setId(UUID.randomUUID().toString());
        }
        zone.setCreatedAt(System.currentTimeMillis());
        zone.setStatus(NoGoZone.ZoneStatus.ACTIVE);

        zones.put(zone.getId(), zone);
        logger.info("Created NoGoZone: {} ({}) on map {}", zone.getName(), zone.getId(), zone.getMapId());

        reRoutingService.onZoneCreated(zone);

        return zone;
    }

    public NoGoZone updateZone(String id, NoGoZone updatedZone) {
        NoGoZone existing = zones.get(id);
        if (existing == null) {
            return null;
        }

        NoGoZone oldZone = new NoGoZone();
        oldZone.setArea(existing.getArea());
        oldZone.setMapId(existing.getMapId());

        existing.setName(updatedZone.getName());
        existing.setArea(updatedZone.getArea());
        existing.setType(updatedZone.getType());
        existing.setReason(updatedZone.getReason());
        if (updatedZone.getExpiresAt() > 0) {
            existing.setExpiresAt(updatedZone.getExpiresAt());
        }

        logger.info("Updated NoGoZone: {}", id);

        reRoutingService.onZoneUpdated(oldZone, existing);

        return existing;
    }

    public boolean clearZone(String id) {
        NoGoZone zone = zones.remove(id);
        if (zone != null) {
            zone.setStatus(NoGoZone.ZoneStatus.CLEARED);
            logger.info("Cleared NoGoZone: {}", id);
            reRoutingService.onZoneCleared(zone);
            return true;
        }
        return false;
    }

    public NoGoZone getZone(String id) {
        return zones.get(id);
    }

    public List<NoGoZone> getAllZones() {
        return new ArrayList<>(zones.values());
    }

    public List<NoGoZone> getActiveZones() {
        return zones.values().stream()
                .filter(NoGoZone::isActive)
                .collect(Collectors.toList());
    }

    public List<NoGoZone> getActiveZonesForMap(String mapId) {
        return zones.values().stream()
                .filter(z -> z.isActive() && mapId.equals(z.getMapId()))
                .collect(Collectors.toList());
    }

    public boolean isPointInAnyZone(String mapId, Point point) {
        for (NoGoZone zone : getActiveZonesForMap(mapId)) {
            if (zone.containsPoint(point)) {
                return true;
            }
        }
        return false;
    }

    public boolean isPointInAnyZone(String mapId, double x, double y) {
        for (NoGoZone zone : getActiveZonesForMap(mapId)) {
            if (zone.containsPoint(x, y)) {
                return true;
            }
        }
        return false;
    }

    public List<NoGoZone> getZonesAffectingPath(String mapId, Path path) {
        List<NoGoZone> affecting = new ArrayList<>();
        for (NoGoZone zone : getActiveZonesForMap(mapId)) {
            if (zone.intersectsPath(path)) {
                affecting.add(zone);
            }
        }
        return affecting;
    }

    public boolean pathIntersectsAnyZone(String mapId, Path path) {
        for (NoGoZone zone : getActiveZonesForMap(mapId)) {
            if (zone.intersectsPath(path)) {
                return true;
            }
        }
        return false;
    }

    public boolean segmentIntersectsAnyZone(String mapId, Point from, Point to) {
        for (NoGoZone zone : getActiveZonesForMap(mapId)) {
            if (zone.isOnPathSegment(from, to)) {
                return true;
            }
        }
        return false;
    }

    public Set<String> getBlockedNodeIds(String mapId, TopologyMap topologyMap) {
        Set<String> blockedNodes = new HashSet<>();
        List<NoGoZone> activeZones = getActiveZonesForMap(mapId);

        for (MapNode node : topologyMap.getNodes()) {
            for (NoGoZone zone : activeZones) {
                if (zone.containsPoint(node.getPosition())) {
                    blockedNodes.add(node.getId());
                    break;
                }
            }
        }

        return blockedNodes;
    }

    public Set<String> getBlockedEdgeIds(String mapId, TopologyMap topologyMap) {
        Set<String> blockedEdges = new HashSet<>();
        List<NoGoZone> activeZones = getActiveZonesForMap(mapId);

        Map<String, MapNode> nodeMap = new HashMap<>();
        for (MapNode node : topologyMap.getNodes()) {
            nodeMap.put(node.getId(), node);
        }

        for (MapEdge edge : topologyMap.getEdges()) {
            MapNode fromNode = nodeMap.get(edge.getFromNodeId());
            MapNode toNode = nodeMap.get(edge.getToNodeId());
            if (fromNode == null || toNode == null) continue;

            for (NoGoZone zone : activeZones) {
                if (zone.isOnPathSegment(fromNode.getPosition(), toNode.getPosition())) {
                    blockedEdges.add(edge.getId());
                    break;
                }
            }
        }

        return blockedEdges;
    }

    @Scheduled(fixedDelay = 5000)
    public void cleanupExpiredZones() {
        long now = System.currentTimeMillis();
        List<String> expiredIds = new ArrayList<>();

        for (Map.Entry<String, NoGoZone> entry : zones.entrySet()) {
            NoGoZone zone = entry.getValue();
            if (zone.getStatus() == NoGoZone.ZoneStatus.ACTIVE &&
                    zone.getExpiresAt() > 0 &&
                    now > zone.getExpiresAt()) {
                zone.setStatus(NoGoZone.ZoneStatus.EXPIRED);
                expiredIds.add(entry.getKey());
                logger.info("NoGoZone expired: {}", entry.getKey());
            }
        }

        for (String id : expiredIds) {
            NoGoZone zone = zones.get(id);
            if (zone != null) {
                reRoutingService.onZoneCleared(zone);
            }
        }
    }

    public void clearAllZonesForMap(String mapId) {
        List<String> toRemove = zones.values().stream()
                .filter(z -> mapId.equals(z.getMapId()))
                .map(NoGoZone::getId)
                .collect(Collectors.toList());

        for (String id : toRemove) {
            clearZone(id);
        }
    }
}
