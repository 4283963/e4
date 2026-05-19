package com.agv.dispatch.controller;

import com.agv.dispatch.model.AGV;
import com.agv.dispatch.service.AGVManager;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import java.util.List;

@RestController
@RequestMapping("/api/agvs")
@CrossOrigin(origins = "*")
public class AGVController {
    @Autowired
    private AGVManager agvManager;

    @GetMapping
    public List<AGV> getAllAGVs() {
        return agvManager.getAllAGVs();
    }

    @GetMapping("/{id}")
    public ResponseEntity<AGV> getAGV(@PathVariable String id) {
        AGV agv = agvManager.getAGV(id);
        if (agv == null) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.ok(agv);
    }

    @PostMapping
    public AGV registerAGV(@RequestBody AGV agv) {
        return agvManager.registerAGV(agv);
    }

    @PutMapping("/{id}/status")
    public ResponseEntity<Void> updateStatus(@PathVariable String id, @RequestParam AGV.AGVStatus status) {
        if (agvManager.getAGV(id) == null) {
            return ResponseEntity.notFound().build();
        }
        agvManager.updateAGVStatus(id, status);
        return ResponseEntity.ok().build();
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> unregisterAGV(@PathVariable String id) {
        if (agvManager.getAGV(id) == null) {
            return ResponseEntity.notFound().build();
        }
        agvManager.unregisterAGV(id);
        return ResponseEntity.noContent().build();
    }
}
