package com.agv.dispatch.service;

import com.agv.dispatch.model.TopologyMap;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.PostConstruct;
import org.springframework.stereotype.Service;
import java.io.File;
import java.io.IOException;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class MapService {
    private final Map<String, TopologyMap> maps = new ConcurrentHashMap<>();
    private final ObjectMapper objectMapper = new ObjectMapper();
    private static final String MAP_STORAGE_DIR = "data/maps/";

    @PostConstruct
    public void init() {
        new File(MAP_STORAGE_DIR).mkdirs();
        loadDefaultMap();
    }

    public TopologyMap saveMap(TopologyMap map) {
        if (map.getId() == null || map.getId().isEmpty()) {
            map.setId(UUID.randomUUID().toString());
        }
        maps.put(map.getId(), map);
        try {
            objectMapper.writeValue(new File(MAP_STORAGE_DIR + map.getId() + ".json"), map);
        } catch (IOException e) {
            throw new RuntimeException("Failed to save map", e);
        }
        return map;
    }

    public TopologyMap getMap(String id) {
        return maps.get(id);
    }

    public List<TopologyMap> getAllMaps() {
        return new ArrayList<>(maps.values());
    }

    public void deleteMap(String id) {
        maps.remove(id);
        new File(MAP_STORAGE_DIR + id + ".json").delete();
    }

    private void loadDefaultMap() {
        File dir = new File(MAP_STORAGE_DIR);
        File[] files = dir.listFiles((d, name) -> name.endsWith(".json"));
        if (files != null) {
            for (File file : files) {
                try {
                    TopologyMap map = objectMapper.readValue(file, TopologyMap.class);
                    maps.put(map.getId(), map);
                } catch (IOException e) {
                    // ignore
                }
            }
        }
    }
}
