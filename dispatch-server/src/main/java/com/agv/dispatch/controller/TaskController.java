package com.agv.dispatch.controller;

import com.agv.dispatch.model.Task;
import com.agv.dispatch.service.TaskDispatcher;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import java.util.List;

@RestController
@RequestMapping("/api/tasks")
@CrossOrigin(origins = "*")
public class TaskController {
    @Autowired
    private TaskDispatcher taskDispatcher;

    @GetMapping("/pending")
    public List<Task> getPendingTasks() {
        return taskDispatcher.getPendingTasks();
    }

    @GetMapping("/active")
    public List<Task> getActiveTasks() {
        return taskDispatcher.getActiveTasks();
    }

    @GetMapping("/{id}")
    public ResponseEntity<Task> getTask(@PathVariable String id) {
        Task task = taskDispatcher.getTask(id);
        if (task == null) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.ok(task);
    }

    @PostMapping
    public Task createTask(@RequestBody Task task) {
        return taskDispatcher.createTask(task);
    }

    @PutMapping("/{id}/complete")
    public ResponseEntity<Void> completeTask(@PathVariable String id) {
        if (taskDispatcher.getTask(id) == null) {
            return ResponseEntity.notFound().build();
        }
        taskDispatcher.completeTask(id);
        return ResponseEntity.ok().build();
    }

    @PutMapping("/{id}/fail")
    public ResponseEntity<Void> failTask(@PathVariable String id, @RequestParam String reason) {
        if (taskDispatcher.getTask(id) == null) {
            return ResponseEntity.notFound().build();
        }
        taskDispatcher.failTask(id, reason);
        return ResponseEntity.ok().build();
    }
}
