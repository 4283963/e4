package com.agv.dispatch.service;

import com.agv.dispatch.model.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import java.util.*;

@Service
public class PathPlanningService {
    private static final Logger logger = LoggerFactory.getLogger(PathPlanningService.class);

    private static final int MAX_TIME_STEPS = 500;
    private static final int MAX_ITERATIONS = 50000;
    private static final double WAIT_COST = 1.5;
    private static final int MAX_WAIT_STEPS = 50;
    private static final long PLANNING_TIMEOUT_MS = 3000;

    @Autowired
    private NoGoZoneService noGoZoneService;

    public Path planPath(String agvId, String startNodeId, String goalNodeId,
                         TopologyMap map, Map<String, Path> reservedPaths,
                         List<CBSNode.Constraint> constraints) {
        return planPathWithDeadlockDetection(agvId, startNodeId, goalNodeId, map,
                reservedPaths, constraints, Collections.emptySet());
    }

    public Path planPathWithDeadlockDetection(String agvId, String startNodeId, String goalNodeId,
                                               TopologyMap map, Map<String, Path> reservedPaths,
                                               List<CBSNode.Constraint> constraints,
                                               Set<String> deadlockNodes) {
        long startTime = System.currentTimeMillis();

        Map<String, MapNode> nodeMap = new HashMap<>();
        for (MapNode node : map.getNodes()) {
            nodeMap.put(node.getId(), node);
        }

        if (!nodeMap.containsKey(startNodeId) || !nodeMap.containsKey(goalNodeId)) {
            logger.warn("Invalid start or goal node for AGV {}: start={}, goal={}", agvId, startNodeId, goalNodeId);
            return null;
        }

        Map<String, List<MapEdge>> adjacency = buildAdjacencyList(map);
        Map<String, Double> heuristic = computeHeuristic(goalNodeId, nodeMap, adjacency);

        PriorityQueue<State> openSet = new PriorityQueue<>(Comparator.comparingDouble(State::getFValue));
        Map<String, State> closedSet = new HashMap<>();
        Map<String, Integer> visitCount = new HashMap<>();

        State startState = new State(startNodeId, 0, 0, heuristic.getOrDefault(startNodeId, 0.0), null);
        openSet.add(startState);

        int iterations = 0;

        while (!openSet.isEmpty() && iterations < MAX_ITERATIONS) {
            iterations++;

            if (System.currentTimeMillis() - startTime > PLANNING_TIMEOUT_MS) {
                logger.warn("Path planning timeout for AGV {} after {}ms, {} iterations",
                        agvId, System.currentTimeMillis() - startTime, iterations);
                return null;
            }

            State current = openSet.poll();
            String stateKey = current.getNodeId() + "@" + current.getTimeStep();

            if (current.getNodeId().equals(goalNodeId)) {
                logger.debug("Path found for AGV {} in {} iterations, {} time steps",
                        agvId, iterations, current.getTimeStep());
                return reconstructPath(agvId, current, nodeMap);
            }

            if (closedSet.containsKey(stateKey)) {
                continue;
            }
            closedSet.put(stateKey, current);

            int count = visitCount.merge(current.getNodeId(), 1, Integer::sum);
            if (count > MAX_WAIT_STEPS * 2) {
                logger.debug("Potential deadlock detected for AGV {} at node {}, visit count: {}",
                        agvId, current.getNodeId(), count);
                continue;
            }

            if (current.getTimeStep() >= MAX_TIME_STEPS) {
                continue;
            }

            List<State> nextStates = generateNextStates(current, adjacency, nodeMap, heuristic,
                    reservedPaths, agvId, constraints, deadlockNodes);

            for (State nextState : nextStates) {
                String nextKey = nextState.getNodeId() + "@" + nextState.getTimeStep();
                if (!closedSet.containsKey(nextKey)) {
                    openSet.add(nextState);
                }
            }
        }

        if (iterations >= MAX_ITERATIONS) {
            logger.warn("Path planning for AGV {} exceeded max iterations ({})", agvId, MAX_ITERATIONS);
        } else if (openSet.isEmpty()) {
            logger.warn("No path found for AGV {}, open set exhausted after {} iterations", agvId, iterations);
        }

        return null;
    }

    private List<State> generateNextStates(State current, Map<String, List<MapEdge>> adjacency,
                                            Map<String, MapNode> nodeMap, Map<String, Double> heuristic,
                                            Map<String, Path> reservedPaths, String currentAgvId,
                                            List<CBSNode.Constraint> constraints, Set<String> deadlockNodes) {
        List<State> nextStates = new ArrayList<>();
        int currentTime = current.getTimeStep();

        List<MapEdge> edges = adjacency.getOrDefault(current.getNodeId(), Collections.emptyList());
        List<MapEdge> viableEdges = new ArrayList<>();

        for (MapEdge edge : edges) {
            String nextNodeId = edge.getToNodeId();
            int nextTimeStep = currentTime + 1;

            if (deadlockNodes.contains(nextNodeId)) {
                continue;
            }

            if (isConflict(current.getNodeId(), nextNodeId, currentTime, nextTimeStep,
                    reservedPaths, currentAgvId, constraints)) {
                continue;
            }

            viableEdges.add(edge);
        }

        if (viableEdges.isEmpty()) {
            if (!isWaitConflict(current.getNodeId(), currentTime + 1, reservedPaths, currentAgvId, constraints)) {
                State waitState = new State(
                        current.getNodeId(),
                        currentTime + 1,
                        current.getGValue() + WAIT_COST,
                        heuristic.getOrDefault(current.getNodeId(), 0.0),
                        current
                );
                waitState.setWaiting(true);
                nextStates.add(waitState);
            }
        } else {
            for (MapEdge edge : viableEdges) {
                String nextNodeId = edge.getToNodeId();
                MapNode nextNode = nodeMap.get(nextNodeId);
                double moveCost = current.getGValue() + edge.getWeight();

                State nextState = new State(
                        nextNodeId,
                        currentTime + 1,
                        moveCost,
                        heuristic.getOrDefault(nextNodeId, 0.0),
                        current
                );
                nextStates.add(nextState);
            }

            if (current.getWaitSteps() < MAX_WAIT_STEPS) {
                State waitState = new State(
                        current.getNodeId(),
                        currentTime + 1,
                        current.getGValue() + WAIT_COST,
                        heuristic.getOrDefault(current.getNodeId(), 0.0),
                        current
                );
                waitState.setWaitSteps(current.getWaitSteps() + 1);
                waitState.setWaiting(true);
                nextStates.add(waitState);
            }
        }

        return nextStates;
    }

    private Map<String, List<MapEdge>> buildAdjacencyList(TopologyMap map) {
        Map<String, List<MapEdge>> adjacency = new HashMap<>();

        Set<String> blockedNodes = Collections.emptySet();
        if (noGoZoneService != null) {
            blockedNodes = noGoZoneService.getBlockedNodeIds(map.getId(), map);
        }

        Map<String, MapNode> nodeMap = new HashMap<>();
        for (MapNode node : map.getNodes()) {
            nodeMap.put(node.getId(), node);
        }

        for (MapEdge edge : map.getEdges()) {
            if (blockedNodes.contains(edge.getFromNodeId()) || blockedNodes.contains(edge.getToNodeId())) {
                continue;
            }

            if (noGoZoneService != null) {
                MapNode fromNode = nodeMap.get(edge.getFromNodeId());
                MapNode toNode = nodeMap.get(edge.getToNodeId());
                if (fromNode != null && toNode != null &&
                        noGoZoneService.segmentIntersectsAnyZone(map.getId(), fromNode.getPosition(), toNode.getPosition())) {
                    continue;
                }
            }

            adjacency.computeIfAbsent(edge.getFromNodeId(), k -> new ArrayList<>()).add(edge);
            if (edge.isBidirectional()) {
                MapEdge reverseEdge = new MapEdge(edge.getId() + "_rev", edge.getToNodeId(),
                        edge.getFromNodeId(), MapEdge.EdgeDirection.BACKWARD, edge.getWeight(), true);
                adjacency.computeIfAbsent(edge.getToNodeId(), k -> new ArrayList<>()).add(reverseEdge);
            }
        }
        return adjacency;
    }

    private Map<String, Double> computeHeuristic(String goalNodeId, Map<String, MapNode> nodeMap,
                                                 Map<String, List<MapEdge>> adjacency) {
        Map<String, Double> heuristic = new HashMap<>();
        PriorityQueue<Map.Entry<String, Double>> pq = new PriorityQueue<>(Map.Entry.comparingByValue());
        Set<String> visited = new HashSet<>();

        heuristic.put(goalNodeId, 0.0);
        pq.add(new AbstractMap.SimpleEntry<>(goalNodeId, 0.0));

        while (!pq.isEmpty()) {
            Map.Entry<String, Double> entry = pq.poll();
            String nodeId = entry.getKey();
            double cost = entry.getValue();

            if (visited.contains(nodeId)) continue;
            visited.add(nodeId);

            for (MapEdge edge : adjacency.getOrDefault(nodeId, Collections.emptyList())) {
                String neighborId = edge.getToNodeId();
                double newCost = cost + edge.getWeight();
                if (newCost < heuristic.getOrDefault(neighborId, Double.MAX_VALUE)) {
                    heuristic.put(neighborId, newCost);
                    pq.add(new AbstractMap.SimpleEntry<>(neighborId, newCost));
                }
            }
        }

        for (MapNode node : nodeMap.values()) {
            heuristic.putIfAbsent(node.getId(),
                    nodeMap.get(goalNodeId).getPosition().distanceTo(node.getPosition()));
        }

        return heuristic;
    }

    private boolean isConflict(String fromNode, String toNode, int fromTime, int toTime,
                               Map<String, Path> reservedPaths, String currentAgvId,
                               List<CBSNode.Constraint> constraints) {
        for (CBSNode.Constraint constraint : constraints) {
            if (!constraint.getAgvId().equals(currentAgvId)) continue;
            if (constraint.getNodeId().equals(toNode) &&
                    toTime >= constraint.getStartTime() && toTime <= constraint.getEndTime()) {
                return true;
            }
        }

        for (Map.Entry<String, Path> entry : reservedPaths.entrySet()) {
            if (entry.getKey().equals(currentAgvId)) continue;
            Path path = entry.getValue();
            List<TimePoint> waypoints = path.getWaypoints();

            for (int i = 0; i < waypoints.size(); i++) {
                TimePoint wp = waypoints.get(i);
                int wpTime = i;

                if (wp.getNodeId().equals(toNode) && wpTime == toTime) {
                    return true;
                }

                if (i > 0) {
                    TimePoint prevWp = waypoints.get(i - 1);
                    if (prevWp.getNodeId().equals(toNode) && wp.getNodeId().equals(fromNode) &&
                            wpTime == toTime) {
                        return true;
                    }
                }
            }
        }

        return false;
    }

    private boolean isWaitConflict(String nodeId, int waitTime,
                                    Map<String, Path> reservedPaths, String currentAgvId,
                                    List<CBSNode.Constraint> constraints) {
        for (CBSNode.Constraint constraint : constraints) {
            if (!constraint.getAgvId().equals(currentAgvId)) continue;
            if (constraint.getNodeId().equals(nodeId) &&
                    waitTime >= constraint.getStartTime() && waitTime <= constraint.getEndTime()) {
                return true;
            }
        }

        for (Map.Entry<String, Path> entry : reservedPaths.entrySet()) {
            if (entry.getKey().equals(currentAgvId)) continue;
            Path path = entry.getValue();
            List<TimePoint> waypoints = path.getWaypoints();

            for (int i = 0; i < waypoints.size(); i++) {
                TimePoint wp = waypoints.get(i);
                int wpTime = i;
                if (wp.getNodeId().equals(nodeId) && wpTime == waitTime) {
                    return true;
                }
            }
        }

        return false;
    }

    private Path reconstructPath(String agvId, State goalState, Map<String, MapNode> nodeMap) {
        List<TimePoint> waypoints = new ArrayList<>();
        State current = goalState;
        double totalDistance = 0;

        while (current != null) {
            MapNode node = nodeMap.get(current.getNodeId());
            waypoints.add(0, new TimePoint(current.getNodeId(), node.getPosition(), current.getTimeStep() * 1000L));
            if (current.getParent() != null) {
                MapNode parentNode = nodeMap.get(current.getParent().getNodeId());
                if (!current.getNodeId().equals(current.getParent().getNodeId())) {
                    totalDistance += node.getPosition().distanceTo(parentNode.getPosition());
                }
            }
            current = current.getParent();
        }

        Path path = new Path();
        path.setAgvId(agvId);
        path.setWaypoints(waypoints);
        path.setTotalDistance(totalDistance);
        path.setEstimatedDuration((long) goalState.getTimeStep() * 1000);
        path.setCreatedAt(System.currentTimeMillis());
        return path;
    }

    public Set<String> detectDeadlockNodes(Map<String, Path> paths) {
        Set<String> deadlockNodes = new HashSet<>();
        Map<String, Set<String>> nodeOccupancy = new HashMap<>();

        for (Path path : paths.values()) {
            List<TimePoint> waypoints = path.getWaypoints();
            for (int i = 0; i < waypoints.size(); i++) {
                TimePoint wp = waypoints.get(i);
                nodeOccupancy.computeIfAbsent(wp.getNodeId(), k -> new HashSet<>()).add(path.getAgvId() + "@" + i);
            }
        }

        for (Map.Entry<String, Set<String>> entry : nodeOccupancy.entrySet()) {
            if (entry.getValue().size() > 1) {
                deadlockNodes.add(entry.getKey());
            }
        }

        return deadlockNodes;
    }
}
