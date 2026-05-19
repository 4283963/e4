package com.agv.dispatch.service;

import com.agv.dispatch.model.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import java.util.*;
import java.util.concurrent.*;
import java.util.stream.Collectors;

@Service
public class AGVReRoutingService {
    private static final Logger logger = LoggerFactory.getLogger(AGVReRoutingService.class);

    @Autowired
    private AGVManager agvManager;

    @Autowired
    private PathPlanningService pathPlanningService;

    @Autowired
    private MapService mapService;

    @Autowired
    private NoGoZoneService noGoZoneService;

    private final ExecutorService reRoutingExecutor = new ThreadPoolExecutor(
            2, 8, 60L, TimeUnit.SECONDS,
            new LinkedBlockingQueue<>(100),
            new ThreadPoolExecutor.CallerRunsPolicy()
    );

    private final Map<String, Future<?>> pendingReRoutes = new ConcurrentHashMap<>();

    public void onZoneCreated(NoGoZone zone) {
        logger.info("Zone created, triggering re-routing for affected AGVs on map {}", zone.getMapId());
        triggerReRoutingForMap(zone.getMapId(), "Zone created: " + zone.getName());
    }

    public void onZoneUpdated(NoGoZone oldZone, NoGoZone newZone) {
        logger.info("Zone updated, triggering re-routing for affected AGVs on map {}", newZone.getMapId());
        triggerReRoutingForMap(newZone.getMapId(), "Zone updated: " + newZone.getName());
    }

    public void onZoneCleared(NoGoZone zone) {
        logger.info("Zone cleared, checking if AGVs can take shorter paths on map {}", zone.getMapId());
        triggerReRoutingForMap(zone.getMapId(), "Zone cleared: " + zone.getName());
    }

    @Async
    public void triggerReRoutingForMap(String mapId, String reason) {
        TopologyMap map = mapService.getMap(mapId);
        if (map == null) {
            logger.warn("Cannot re-route: map {} not found", mapId);
            return;
        }

        List<AGV> affectedAGVs = findAffectedAGVs(mapId, map);
        if (affectedAGVs.isEmpty()) {
            logger.debug("No AGVs affected by zone change on map {}", mapId);
            return;
        }

        logger.info("Found {} AGVs affected by zone change, starting re-routing", affectedAGVs.size());

        for (AGV agv : affectedAGVs) {
            reRouteAGV(agv, map, reason);
        }
    }

    private List<AGV> findAffectedAGVs(String mapId, TopologyMap map) {
        List<AGV> allAGVs = agvManager.getAllAGVs();
        List<NoGoZone> activeZones = noGoZoneService.getActiveZonesForMap(mapId);

        if (activeZones.isEmpty()) {
            return allAGVs.stream()
                    .filter(agv -> agv.getCurrentPath() != null && !agv.getCurrentPath().getWaypoints().isEmpty())
                    .collect(Collectors.toList());
        }

        List<AGV> affected = new ArrayList<>();
        for (AGV agv : allAGVs) {
            if (agv.getCurrentPath() == null || agv.getCurrentPath().getWaypoints().isEmpty()) {
                continue;
            }

            if (isAGVAffectedByZones(agv, activeZones, map)) {
                affected.add(agv);
            }
        }

        return affected;
    }

    private boolean isAGVAffectedByZones(AGV agv, List<NoGoZone> zones, TopologyMap map) {
        Path currentPath = agv.getCurrentPath();
        if (currentPath == null) return false;

        List<TimePoint> waypoints = currentPath.getWaypoints();
        int currentIndex = agv.getCurrentPathIndex();

        if (currentIndex >= waypoints.size()) {
            return false;
        }

        for (int i = currentIndex; i < waypoints.size(); i++) {
            TimePoint wp = waypoints.get(i);
            for (NoGoZone zone : zones) {
                if (zone.containsPoint(wp.getPosition())) {
                    logger.debug("AGV {} path intersects zone {} at waypoint {}", agv.getId(), zone.getName(), i);
                    return true;
                }
            }

            if (i > currentIndex) {
                TimePoint prevWp = waypoints.get(i - 1);
                for (NoGoZone zone : zones) {
                    if (zone.isOnPathSegment(prevWp.getPosition(), wp.getPosition())) {
                        logger.debug("AGV {} path segment intersects zone {} between waypoints {}-{}",
                                agv.getId(), zone.getName(), i - 1, i);
                        return true;
                    }
                }
            }
        }

        return false;
    }

    public void reRouteAGV(AGV agv, TopologyMap map, String reason) {
        String agvId = agv.getId();

        Future<?> existing = pendingReRoutes.get(agvId);
        if (existing != null && !existing.isDone()) {
            logger.debug("Cancelling pending re-route for AGV {}", agvId);
            existing.cancel(false);
        }

        Future<?> future = reRoutingExecutor.submit(() -> {
            try {
                performReRouting(agv, map, reason);
            } catch (Exception e) {
                logger.error("Re-routing failed for AGV {}", agvId, e);
            } finally {
                pendingReRoutes.remove(agvId);
            }
        });

        pendingReRoutes.put(agvId, future);
    }

    private void performReRouting(AGV agv, TopologyMap map, String reason) {
        String agvId = agv.getId();
        logger.info("Re-routing AGV {} - reason: {}", agvId, reason);

        String currentNodeId = agv.getCurrentNodeId();
        if (currentNodeId == null) {
            currentNodeId = findNearestNode(agv.getCurrentPosition(), map);
            if (currentNodeId == null) {
                logger.warn("Cannot re-route AGV {}: no current node and no nearest node found", agvId);
                return;
            }
        }

        Task currentTask = agv.getCurrentTask();
        String goalNodeId;
        if (currentTask != null) {
            goalNodeId = currentTask.getDropoffNodeId();
        } else {
            Path currentPath = agv.getCurrentPath();
            if (currentPath == null || currentPath.getWaypoints().isEmpty()) {
                logger.debug("AGV {} has no task or path, skipping re-route", agvId);
                return;
            }
            List<TimePoint> wps = currentPath.getWaypoints();
            goalNodeId = wps.get(wps.size() - 1).getNodeId();
        }

        if (currentNodeId.equals(goalNodeId)) {
            logger.debug("AGV {} already at goal, no re-route needed", agvId);
            return;
        }

        Map<String, Path> otherPaths = getOtherAGVPaths(agvId, map);
        List<CBSNode.Constraint> constraints = Collections.emptyList();

        Path newPath = pathPlanningService.planPath(
                agvId, currentNodeId, goalNodeId, map, otherPaths, constraints
        );

        if (newPath == null) {
            logger.warn("Re-routing failed for AGV {}: no valid path found from {} to {}",
                    agvId, currentNodeId, goalNodeId);
            handleNoPathFound(agv, map);
            return;
        }

        List<NoGoZone> intersectingZones = noGoZoneService.getZonesAffectingPath(map.getId(), newPath);
        if (!intersectingZones.isEmpty()) {
            logger.warn("New path for AGV {} still intersects {} zones, attempting alternative planning",
                    agvId, intersectingZones.size());

            Set<String> deadlockNodes = new HashSet<>();
            for (NoGoZone zone : intersectingZones) {
                deadlockNodes.addAll(findNodesInZone(zone, map));
            }

            newPath = pathPlanningService.planPathWithDeadlockDetection(
                    agvId, currentNodeId, goalNodeId, map, otherPaths, constraints, deadlockNodes
            );

            if (newPath == null) {
                logger.error("Alternative planning failed for AGV {}", agvId);
                handleNoPathFound(agv, map);
                return;
            }
        }

        updateAGVPath(agv, newPath);

        logger.info("Re-routing complete for AGV {}, new path has {} waypoints, distance: {:.2f}",
                agvId, newPath.getWaypoints().size(), newPath.getTotalDistance());
    }

    private Map<String, Path> getOtherAGVPaths(String excludeAgvId, TopologyMap map) {
        Map<String, Path> otherPaths = new HashMap<>();
        for (AGV otherAgv : agvManager.getAllAGVs()) {
            if (otherAgv.getId().equals(excludeAgvId)) continue;
            if (otherAgv.getCurrentPath() != null) {
                otherPaths.put(otherAgv.getId(), otherAgv.getCurrentPath());
            }
        }
        return otherPaths;
    }

    private String findNearestNode(Point position, TopologyMap map) {
        String nearest = null;
        double minDist = Double.MAX_VALUE;

        for (MapNode node : map.getNodes()) {
            double dist = position.distanceTo(node.getPosition());
            if (dist < minDist) {
                minDist = dist;
                nearest = node.getId();
            }
        }

        return minDist < 50.0 ? nearest : null;
    }

    private Set<String> findNodesInZone(NoGoZone zone, TopologyMap map) {
        Set<String> nodes = new HashSet<>();
        for (MapNode node : map.getNodes()) {
            if (zone.containsPoint(node.getPosition())) {
                nodes.add(node.getId());
            }
        }
        return nodes;
    }

    private void updateAGVPath(AGV agv, Path newPath) {
        Path oldPath = agv.getCurrentPath();
        int oldIndex = agv.getCurrentPathIndex();

        if (oldPath != null && oldIndex > 0 && !oldPath.getWaypoints().isEmpty()) {
            TimePoint currentWp = oldPath.getWaypoints().get(Math.min(oldIndex, oldPath.getWaypoints().size() - 1));
            List<TimePoint> newWaypoints = newPath.getWaypoints();

            int mergeIndex = 0;
            for (int i = 0; i < newWaypoints.size(); i++) {
                if (newWaypoints.get(i).getNodeId().equals(currentWp.getNodeId())) {
                    mergeIndex = i + 1;
                    break;
                }
            }

            if (mergeIndex > 0 && mergeIndex < newWaypoints.size()) {
                List<TimePoint> remainingWaypoints = newWaypoints.subList(mergeIndex, newWaypoints.size());
                newPath.setWaypoints(remainingWaypoints);
            }
        }

        agvManager.assignPath(agv.getId(), newPath);
    }

    private void handleNoPathFound(AGV agv, TopologyMap map) {
        logger.warn("No valid path found for AGV {}, setting to WAITING state", agv.getId());

        if (agv.getCurrentPath() != null) {
            List<NoGoZone> zones = noGoZoneService.getZonesAffectingPath(map.getId(), agv.getCurrentPath());
            if (zones.isEmpty()) {
                return;
            }
        }

        agvManager.updateAGVStatus(agv.getId(), AGV.AGVStatus.WAITING);

        Task task = agv.getCurrentTask();
        if (task != null) {
            logger.info("AGV {} waiting for zones to clear, task: {}", agv.getId(), task.getId());
        }
    }

    public void shutdown() {
        reRoutingExecutor.shutdown();
        try {
            if (!reRoutingExecutor.awaitTermination(5, TimeUnit.SECONDS)) {
                reRoutingExecutor.shutdownNow();
            }
        } catch (InterruptedException e) {
            reRoutingExecutor.shutdownNow();
            Thread.currentThread().interrupt();
        }
    }
}
