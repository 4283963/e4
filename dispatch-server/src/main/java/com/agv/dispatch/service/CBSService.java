package com.agv.dispatch.service;

import com.agv.dispatch.model.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import java.util.*;

@Service
public class CBSService {
    private static final Logger logger = LoggerFactory.getLogger(CBSService.class);

    private static final int MAX_ITERATIONS = 1000;
    private static final int MAX_DEADLOCK_RESOLVE_ATTEMPTS = 5;
    private static final long CBS_TIMEOUT_MS = 10000;

    @Autowired
    private PathPlanningService pathPlanningService;

    public Map<String, Path> planMultiAgentPaths(Map<String, String> agvStartGoals, TopologyMap map) {
        return planMultiAgentPathsWithPriority(agvStartGoals, map, Collections.emptyMap());
    }

    public Map<String, Path> planMultiAgentPathsWithPriority(Map<String, String> agvStartGoals,
                                                              TopologyMap map,
                                                              Map<String, Double> agvPriorities) {
        long startTime = System.currentTimeMillis();
        logger.info("Starting CBS path planning for {} AGVs", agvStartGoals.size());

        PriorityQueue<CBSNode> openSet = new PriorityQueue<>(Comparator.comparingDouble(CBSNode::getCost));

        CBSNode root = new CBSNode();
        root.setPaths(new HashMap<>());
        root.setConstraints(new ArrayList<>());
        root.setCost(0);

        List<String> agvIds = new ArrayList<>(agvStartGoals.keySet());
        agvIds.sort((a, b) -> Double.compare(
                agvPriorities.getOrDefault(b, 1.0),
                agvPriorities.getOrDefault(a, 1.0)
        ));

        boolean allPathsFound = true;
        for (String agvId : agvIds) {
            String[] parts = agvStartGoals.get(agvId).split(":");
            String start = parts[0];
            String goal = parts[1];

            Path path = pathPlanningService.planPath(agvId, start, goal, map,
                    Collections.emptyMap(), root.getConstraints());
            if (path == null) {
                logger.warn("No initial path found for AGV {} from {} to {}", agvId, start, goal);
                allPathsFound = false;
                break;
            }
            root.getPaths().put(agvId, path);
            root.setCost(root.getCost() + path.getTotalDistance());
        }

        if (!allPathsFound) {
            return fallbackToPriorityPlanning(agvStartGoals, map, agvPriorities);
        }

        openSet.add(root);
        int iterations = 0;
        int deadlockCount = 0;
        Set<String> deadlockNodes = new HashSet<>();

        while (!openSet.isEmpty() && iterations < MAX_ITERATIONS) {
            iterations++;

            if (System.currentTimeMillis() - startTime > CBS_TIMEOUT_MS) {
                logger.warn("CBS timeout after {}ms, {} iterations, returning best found solution",
                        System.currentTimeMillis() - startTime, iterations);
                return root.getPaths();
            }

            CBSNode current = openSet.poll();

            Conflict conflict = findFirstConflict(current.getPaths());
            if (conflict == null) {
                logger.info("CBS solution found in {} iterations, total cost: {}",
                        iterations, current.getCost());
                return current.getPaths();
            }

            if (isDeadlockConflict(conflict, current.getPaths(), map)) {
                deadlockCount++;
                deadlockNodes.add(conflict.getNodeId());
                logger.warn("Deadlock detected at node {} (count: {}), attempting resolution",
                        conflict.getNodeId(), deadlockCount);

                if (deadlockCount > MAX_DEADLOCK_RESOLVE_ATTEMPTS) {
                    logger.warn("Max deadlock resolution attempts reached, using fallback strategy");
                    return resolveDeadlockWithPriority(current, conflict, map, agvPriorities);
                }

                List<CBSNode> children = generateDeadlockResolvingChildren(current, conflict, map, agvPriorities);
                openSet.addAll(children);
            } else {
                List<CBSNode> children = generateChildren(current, conflict, map);
                openSet.addAll(children);
            }
        }

        logger.warn("CBS completed without optimal solution after {} iterations, returning initial solution", iterations);
        return root.getPaths();
    }

    private Map<String, Path> fallbackToPriorityPlanning(Map<String, String> agvStartGoals,
                                                         TopologyMap map,
                                                         Map<String, Double> agvPriorities) {
        logger.info("Using fallback priority-based planning");
        Map<String, Path> result = new HashMap<>();
        Map<String, Path> reservedPaths = new HashMap<>();

        List<String> agvIds = new ArrayList<>(agvStartGoals.keySet());
        agvIds.sort((a, b) -> Double.compare(
                agvPriorities.getOrDefault(b, 1.0),
                agvPriorities.getOrDefault(a, 1.0)
        ));

        for (String agvId : agvIds) {
            String[] parts = agvStartGoals.get(agvId).split(":");
            String start = parts[0];
            String goal = parts[1];

            Path path = pathPlanningService.planPath(agvId, start, goal, map,
                    reservedPaths, Collections.emptyList());
            if (path != null) {
                result.put(agvId, path);
                reservedPaths.put(agvId, path);
            } else {
                logger.warn("Fallback: No path found for AGV {}", agvId);
            }
        }

        return result;
    }

    private boolean isDeadlockConflict(Conflict conflict, Map<String, Path> paths, TopologyMap map) {
        Path path1 = paths.get(conflict.getAgvId1());
        Path path2 = paths.get(conflict.getAgvId2());

        if (path1 == null || path2 == null) return false;

        int nodeDegree = getNodeDegree(conflict.getNodeId(), map);
        if (nodeDegree <= 2) {
            return true;
        }

        if (conflict.getType() == Conflict.ConflictType.EDGE) {
            return true;
        }

        int waitCount1 = countConsecutiveWaits(path1, conflict.getTimeStep());
        int waitCount2 = countConsecutiveWaits(path2, conflict.getTimeStep());
        return waitCount1 > 3 && waitCount2 > 3;
    }

    private int getNodeDegree(String nodeId, TopologyMap map) {
        int degree = 0;
        for (MapEdge edge : map.getEdges()) {
            if (edge.getFromNodeId().equals(nodeId) || edge.getToNodeId().equals(nodeId)) {
                degree++;
            }
        }
        return degree;
    }

    private int countConsecutiveWaits(Path path, int conflictTime) {
        List<TimePoint> waypoints = path.getWaypoints();
        if (conflictTime >= waypoints.size()) return 0;

        String conflictNode = waypoints.get(conflictTime).getNodeId();
        int count = 0;

        for (int i = conflictTime; i >= 0 && i < waypoints.size(); i--) {
            if (waypoints.get(i).getNodeId().equals(conflictNode)) {
                count++;
            } else {
                break;
            }
        }
        return count;
    }

    private List<CBSNode> generateDeadlockResolvingChildren(CBSNode parent, Conflict conflict,
                                                            TopologyMap map,
                                                            Map<String, Double> agvPriorities) {
        List<CBSNode> children = new ArrayList<>();

        double priority1 = agvPriorities.getOrDefault(conflict.getAgvId1(), 1.0);
        double priority2 = agvPriorities.getOrDefault(conflict.getAgvId2(), 1.0);

        if (priority1 >= priority2) {
            CBSNode child = createChildWithExtendedConstraint(parent, conflict.getAgvId2(), conflict, 5);
            if (child.getCost() < Double.MAX_VALUE) {
                children.add(child);
            }
        }
        if (priority2 >= priority1) {
            CBSNode child = createChildWithExtendedConstraint(parent, conflict.getAgvId1(), conflict, 5);
            if (child.getCost() < Double.MAX_VALUE) {
                children.add(child);
            }
        }

        if (children.isEmpty()) {
            CBSNode child1 = createChild(parent, conflict.getAgvId1(), conflict);
            CBSNode child2 = createChild(parent, conflict.getAgvId2(), conflict);
            if (child1.getCost() < Double.MAX_VALUE) children.add(child1);
            if (child2.getCost() < Double.MAX_VALUE) children.add(child2);
        }

        return children;
    }

    private Map<String, Path> resolveDeadlockWithPriority(CBSNode current, Conflict conflict,
                                                          TopologyMap map,
                                                          Map<String, Double> agvPriorities) {
        double priority1 = agvPriorities.getOrDefault(conflict.getAgvId1(), 1.0);
        double priority2 = agvPriorities.getOrDefault(conflict.getAgvId2(), 1.0);

        String lowerPriorityAgv = priority1 <= priority2 ? conflict.getAgvId1() : conflict.getAgvId2();
        String higherPriorityAgv = priority1 > priority2 ? conflict.getAgvId1() : conflict.getAgvId2();

        logger.info("Deadlock resolution: AGV {} (priority {}) yields to AGV {} (priority {})",
                lowerPriorityAgv, Math.min(priority1, priority2),
                higherPriorityAgv, Math.max(priority1, priority2));

        Path newPath = planYieldingPath(lowerPriorityAgv, current, conflict, map);
        if (newPath != null) {
            current.getPaths().put(lowerPriorityAgv, newPath);
            double newCost = current.getPaths().values().stream()
                    .mapToDouble(Path::getTotalDistance)
                    .sum();
            current.setCost(newCost);
        }

        return current.getPaths();
    }

    private Path planYieldingPath(String agvId, CBSNode current, Conflict conflict, TopologyMap map) {
        Path oldPath = current.getPaths().get(agvId);
        if (oldPath == null) return null;

        String startNode = oldPath.getWaypoints().get(0).getNodeId();
        String goalNode = oldPath.getWaypoints().get(oldPath.getWaypoints().size() - 1).getNodeId();

        List<CBSNode.Constraint> extendedConstraints = new ArrayList<>(current.getConstraints());
        extendedConstraints.add(new CBSNode.Constraint(
                agvId,
                conflict.getNodeId(),
                conflict.getTimeStep(),
                conflict.getTimeStep() + 10,
                true
        ));

        Map<String, Path> otherPaths = new HashMap<>(current.getPaths());
        otherPaths.remove(agvId);

        return pathPlanningService.planPath(agvId, startNode, goalNode, map,
                otherPaths, extendedConstraints);
    }

    private Conflict findFirstConflict(Map<String, Path> paths) {
        List<Map.Entry<String, Path>> pathList = new ArrayList<>(paths.entrySet());

        for (int i = 0; i < pathList.size(); i++) {
            for (int j = i + 1; j < pathList.size(); j++) {
                Conflict conflict = checkConflict(
                        pathList.get(i).getKey(), pathList.get(i).getValue(),
                        pathList.get(j).getKey(), pathList.get(j).getValue()
                );
                if (conflict != null) {
                    return conflict;
                }
            }
        }
        return null;
    }

    private Conflict checkConflict(String agvId1, Path path1, String agvId2, Path path2) {
        List<TimePoint> wp1 = path1.getWaypoints();
        List<TimePoint> wp2 = path2.getWaypoints();
        int maxLen = Math.max(wp1.size(), wp2.size());

        for (int t = 0; t < maxLen; t++) {
            TimePoint tp1 = t < wp1.size() ? wp1.get(t) : wp1.get(wp1.size() - 1);
            TimePoint tp2 = t < wp2.size() ? wp2.get(t) : wp2.get(wp2.size() - 1);

            if (tp1.getNodeId().equals(tp2.getNodeId())) {
                return new Conflict(agvId1, agvId2, tp1.getNodeId(), t, Conflict.ConflictType.VERTEX);
            }

            if (t > 0) {
                TimePoint prev1 = t - 1 < wp1.size() ? wp1.get(t - 1) : wp1.get(wp1.size() - 1);
                TimePoint prev2 = t - 1 < wp2.size() ? wp2.get(t - 1) : wp2.get(wp2.size() - 1);

                if (prev1.getNodeId().equals(tp2.getNodeId()) && prev2.getNodeId().equals(tp1.getNodeId())) {
                    return new Conflict(agvId1, agvId2, tp1.getNodeId(), t, Conflict.ConflictType.EDGE);
                }
            }
        }

        return null;
    }

    private List<CBSNode> generateChildren(CBSNode parent, Conflict conflict, TopologyMap map) {
        List<CBSNode> children = new ArrayList<>();

        children.add(createChild(parent, conflict.getAgvId1(), conflict));
        children.add(createChild(parent, conflict.getAgvId2(), conflict));

        return children;
    }

    private CBSNode createChild(CBSNode parent, String agvId, Conflict conflict) {
        CBSNode child = new CBSNode();
        child.setPaths(new HashMap<>(parent.getPaths()));
        child.setConstraints(new ArrayList<>(parent.getConstraints()));

        CBSNode.Constraint constraint = new CBSNode.Constraint(
                agvId,
                conflict.getNodeId(),
                conflict.getTimeStep(),
                conflict.getTimeStep(),
                true
        );
        child.getConstraints().add(constraint);

        Map<String, Path> otherPaths = new HashMap<>(parent.getPaths());
        otherPaths.remove(agvId);

        Path oldPath = parent.getPaths().get(agvId);
        if (oldPath == null || oldPath.getWaypoints().isEmpty()) {
            child.setCost(Double.MAX_VALUE);
            return child;
        }

        String startNode = oldPath.getWaypoints().get(0).getNodeId();
        String goalNode = oldPath.getWaypoints().get(oldPath.getWaypoints().size() - 1).getNodeId();

        Path newPath = pathPlanningService.planPath(agvId, startNode, goalNode, map,
                otherPaths, child.getConstraints());
        if (newPath != null) {
            child.getPaths().put(agvId, newPath);
            child.setCost(child.getPaths().values().stream().mapToDouble(Path::getTotalDistance).sum());
        } else {
            child.setCost(Double.MAX_VALUE);
        }

        return child;
    }

    private CBSNode createChildWithExtendedConstraint(CBSNode parent, String agvId,
                                                       Conflict conflict, int extraWaitSteps) {
        CBSNode child = new CBSNode();
        child.setPaths(new HashMap<>(parent.getPaths()));
        child.setConstraints(new ArrayList<>(parent.getConstraints()));

        CBSNode.Constraint constraint = new CBSNode.Constraint(
                agvId,
                conflict.getNodeId(),
                conflict.getTimeStep(),
                conflict.getTimeStep() + extraWaitSteps,
                true
        );
        child.getConstraints().add(constraint);

        Map<String, Path> otherPaths = new HashMap<>(parent.getPaths());
        otherPaths.remove(agvId);

        Path oldPath = parent.getPaths().get(agvId);
        if (oldPath == null || oldPath.getWaypoints().isEmpty()) {
            child.setCost(Double.MAX_VALUE);
            return child;
        }

        String startNode = oldPath.getWaypoints().get(0).getNodeId();
        String goalNode = oldPath.getWaypoints().get(oldPath.getWaypoints().size() - 1).getNodeId();

        Path newPath = pathPlanningService.planPath(agvId, startNode, goalNode, map,
                otherPaths, child.getConstraints());
        if (newPath != null) {
            child.getPaths().put(agvId, newPath);
            child.setCost(child.getPaths().values().stream().mapToDouble(Path::getTotalDistance).sum());
        } else {
            child.setCost(Double.MAX_VALUE);
        }

        return child;
    }
}
