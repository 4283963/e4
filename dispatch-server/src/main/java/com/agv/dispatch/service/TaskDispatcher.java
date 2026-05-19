package com.agv.dispatch.service;

import com.agv.dispatch.model.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import java.util.*;
import java.util.concurrent.*;

@Service
public class TaskDispatcher {
    private static final Logger logger = LoggerFactory.getLogger(TaskDispatcher.class);

    @Autowired
    private AGVManager agvManager;

    @Autowired
    private MapService mapService;

    @Autowired
    private CBSService cbsService;

    @Autowired
    private PathPlanningService pathPlanningService;

    @Value("${agv.dispatch.path-planning-timeout-ms:5000}")
    private long pathPlanningTimeoutMs;

    private final Queue<Task> pendingTasks = new PriorityQueue<>((a, b) -> Double.compare(b.getPriority(), a.getPriority()));
    private final Map<String, Task> activeTasks = new ConcurrentHashMap<>();
    private final ExecutorService planningExecutor = Executors.newFixedThreadPool(4);

    public Task createTask(Task task) {
        task.setId(UUID.randomUUID().toString());
        task.setStatus(Task.TaskStatus.PENDING);
        task.setCreatedAt(System.currentTimeMillis());
        if (task.getPriority() == 0) {
            task.setPriority(1.0);
        }
        pendingTasks.offer(task);
        return task;
    }

    @Scheduled(fixedDelay = 1000)
    public void processPendingTasks() {
        List<AGV> availableAGVs = agvManager.getAvailableAGVs();
        if (availableAGVs.isEmpty() || pendingTasks.isEmpty()) {
            return;
        }

        List<Task> tasksToAssign = new ArrayList<>();
        List<AGV> agvsToUse = new ArrayList<>();

        while (!pendingTasks.isEmpty() && !availableAGVs.isEmpty() && tasksToAssign.size() < 5) {
            Task task = pendingTasks.poll();
            AGV bestAgv = findBestAGV(task, availableAGVs);
            if (bestAgv != null) {
                tasksToAssign.add(task);
                agvsToUse.add(bestAgv);
                availableAGVs.remove(bestAgv);
            } else {
                pendingTasks.offer(task);
                break;
            }
        }

        if (!tasksToAssign.isEmpty()) {
            assignTasksToAGVs(tasksToAssign, agvsToUse);
        }
    }

    private AGV findBestAGV(Task task, List<AGV> availableAGVs) {
        AGV bestAGV = null;
        double bestScore = Double.MAX_VALUE;
        String mapId = task.getPickupNodeId().split("_")[0] + "_" + task.getPickupNodeId().split("_")[1];
        TopologyMap map = mapService.getMap(mapId);

        for (AGV agv : availableAGVs) {
            double distance = estimateDistance(agv.getCurrentNodeId(), task.getPickupNodeId(), map);
            double batteryFactor = (100 - agv.getBatteryLevel()) * 0.01;
            double score = distance + batteryFactor;

            if (score < bestScore) {
                bestScore = score;
                bestAGV = agv;
            }
        }

        return bestAGV;
    }

    private double estimateDistance(String from, String to, TopologyMap map) {
        if (from == null || to == null || map == null) {
            return 0;
        }

        Map<String, MapNode> nodeMap = new HashMap<>();
        for (MapNode node : map.getNodes()) {
            nodeMap.put(node.getId(), node);
        }

        MapNode fromNode = nodeMap.get(from);
        MapNode toNode = nodeMap.get(to);

        if (fromNode == null || toNode == null) {
            return 0;
        }

        return fromNode.getPosition().distanceTo(toNode.getPosition());
    }

    private void assignTasksToAGVs(List<Task> tasks, List<AGV> agvs) {
        if (tasks.isEmpty() || agvs.isEmpty()) return;

        String mapId = tasks.get(0).getPickupNodeId().split("_")[0] + "_" + tasks.get(0).getPickupNodeId().split("_")[1];
        TopologyMap map = mapService.getMap(mapId);

        if (map == null) {
            for (Task task : tasks) {
                pendingTasks.offer(task);
            }
            return;
        }

        Map<String, String> agvStartGoals = new HashMap<>();
        Map<String, Double> agvPriorities = new HashMap<>();
        for (int i = 0; i < tasks.size() && i < agvs.size(); i++) {
            Task task = tasks.get(i);
            AGV agv = agvs.get(i);
            String startNode = agv.getCurrentNodeId() != null ? agv.getCurrentNodeId() : task.getPickupNodeId();
            agvStartGoals.put(agv.getId(), startNode + ":" + task.getDropoffNodeId());
            agvPriorities.put(agv.getId(), task.getPriority());
        }

        Future<Map<String, Path>> planningFuture = planningExecutor.submit(() ->
                cbsService.planMultiAgentPathsWithPriority(agvStartGoals, map, agvPriorities)
        );

        Map<String, Path> paths;
        try {
            paths = planningFuture.get(pathPlanningTimeoutMs, TimeUnit.MILLISECONDS);
        } catch (TimeoutException e) {
            logger.warn("Path planning timed out after {}ms, using sequential fallback", pathPlanningTimeoutMs);
            planningFuture.cancel(true);
            paths = planSequentiallyWithFallback(agvStartGoals, map, agvPriorities);
        } catch (Exception e) {
            logger.error("Path planning failed", e);
            paths = planSequentiallyWithFallback(agvStartGoals, map, agvPriorities);
        }

        for (int i = 0; i < tasks.size() && i < agvs.size(); i++) {
            Task task = tasks.get(i);
            AGV agv = agvs.get(i);

            task.setStatus(Task.TaskStatus.ASSIGNED);
            task.setAssignedAgvId(agv.getId());
            task.setStartedAt(System.currentTimeMillis());
            activeTasks.put(task.getId(), task);

            agvManager.assignTask(agv.getId(), task);

            Path path = paths.get(agv.getId());
            if (path != null) {
                agvManager.assignPath(agv.getId(), path);
            } else {
                logger.warn("No path found for AGV {}, task will be re-queued", agv.getId());
                pendingTasks.offer(task);
                activeTasks.remove(task.getId());
                continue;
            }

            task.setStatus(Task.TaskStatus.IN_PROGRESS);
        }
    }

    private Map<String, Path> planSequentiallyWithFallback(Map<String, String> agvStartGoals,
                                                           TopologyMap map,
                                                           Map<String, Double> agvPriorities) {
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
            }
        }

        return result;
    }

    public void completeTask(String taskId) {
        Task task = activeTasks.remove(taskId);
        if (task != null) {
            task.setStatus(Task.TaskStatus.COMPLETED);
            task.setCompletedAt(System.currentTimeMillis());
            agvManager.clearCurrentTask(task.getAssignedAgvId());
            agvManager.updateAGVStatus(task.getAssignedAgvId(), AGV.AGVStatus.IDLE);
        }
    }

    public void failTask(String taskId, String reason) {
        Task task = activeTasks.remove(taskId);
        if (task != null) {
            task.setStatus(Task.TaskStatus.FAILED);
            task.setCompletedAt(System.currentTimeMillis());
            agvManager.clearCurrentTask(task.getAssignedAgvId());
            agvManager.updateAGVStatus(task.getAssignedAgvId(), AGV.AGVStatus.IDLE);
        }
    }

    public List<Task> getPendingTasks() {
        return new ArrayList<>(pendingTasks);
    }

    public List<Task> getActiveTasks() {
        return new ArrayList<>(activeTasks.values());
    }

    public Task getTask(String taskId) {
        return activeTasks.get(taskId);
    }

    public void shutdown() {
        planningExecutor.shutdown();
        try {
            if (!planningExecutor.awaitTermination(5, TimeUnit.SECONDS)) {
                planningExecutor.shutdownNow();
            }
        } catch (InterruptedException e) {
            planningExecutor.shutdownNow();
            Thread.currentThread().interrupt();
        }
    }
}
