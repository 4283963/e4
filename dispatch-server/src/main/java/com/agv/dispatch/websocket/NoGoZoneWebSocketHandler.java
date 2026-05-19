package com.agv.dispatch.websocket;

import com.agv.dispatch.model.NoGoZone;
import com.agv.dispatch.service.NoGoZoneService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.TextWebSocketHandler;
import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

@Component
public class NoGoZoneWebSocketHandler extends TextWebSocketHandler {
    private final List<WebSocketSession> sessions = new CopyOnWriteArrayList<>();
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Autowired
    private NoGoZoneService noGoZoneService;

    @Override
    public void afterConnectionEstablished(WebSocketSession session) {
        sessions.add(session);
        sendInitialZones(session);
        System.out.println("New NoGoZone WebSocket connection: " + session.getId());
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        sessions.remove(session);
        System.out.println("NoGoZone WebSocket connection closed: " + session.getId());
    }

    @Override
    protected void handleTextMessage(WebSocketSession session, TextMessage message) {
        try {
            JsonNode jsonNode = objectMapper.readTree(message.getPayload());
            String action = jsonNode.path("action").asText();

            switch (action) {
                case "CREATE_ZONE":
                    handleCreateZone(jsonNode, session);
                    break;
                case "UPDATE_ZONE":
                    handleUpdateZone(jsonNode, session);
                    break;
                case "DELETE_ZONE":
                    handleDeleteZone(jsonNode, session);
                    break;
                case "CLEAR_ALL":
                    handleClearAll(jsonNode, session);
                    break;
                case "GET_ZONES":
                    sendInitialZones(session);
                    break;
                default:
                    sendError(session, "Unknown action: " + action);
            }
        } catch (Exception e) {
            e.printStackTrace();
            sendError(session, e.getMessage());
        }
    }

    private void handleCreateZone(JsonNode jsonNode, WebSocketSession session) throws IOException {
        JsonNode zoneNode = jsonNode.path("zone");
        NoGoZone zone = objectMapper.treeToValue(zoneNode, NoGoZone.class);

        if (zone.getMapId() == null || zone.getArea() == null) {
            sendError(session, "mapId and area are required");
            return;
        }

        String createdBy = jsonNode.path("createdBy").asText("web-editor");
        zone.setCreatedBy(createdBy);

        NoGoZone created = noGoZoneService.createZone(zone);

        Map<String, Object> response = new HashMap<>();
        response.put("type", "ZONE_CREATED");
        response.put("zone", created);
        broadcast(response);

        sendSuccess(session, "Zone created", created.getId());
    }

    private void handleUpdateZone(JsonNode jsonNode, WebSocketSession session) throws IOException {
        String zoneId = jsonNode.path("zoneId").asText();
        JsonNode zoneNode = jsonNode.path("zone");
        NoGoZone updatedZone = objectMapper.treeToValue(zoneNode, NoGoZone.class);

        NoGoZone updated = noGoZoneService.updateZone(zoneId, updatedZone);
        if (updated == null) {
            sendError(session, "Zone not found: " + zoneId);
            return;
        }

        Map<String, Object> response = new HashMap<>();
        response.put("type", "ZONE_UPDATED");
        response.put("zone", updated);
        broadcast(response);

        sendSuccess(session, "Zone updated", zoneId);
    }

    private void handleDeleteZone(JsonNode jsonNode, WebSocketSession session) {
        String zoneId = jsonNode.path("zoneId").asText();
        boolean deleted = noGoZoneService.clearZone(zoneId);

        if (deleted) {
            Map<String, Object> response = new HashMap<>();
            response.put("type", "ZONE_DELETED");
            response.put("zoneId", zoneId);
            broadcast(response);
            sendSuccess(session, "Zone deleted", zoneId);
        } else {
            sendError(session, "Zone not found: " + zoneId);
        }
    }

    private void handleClearAll(JsonNode jsonNode, WebSocketSession session) {
        String mapId = jsonNode.path("mapId").asText();
        noGoZoneService.clearAllZonesForMap(mapId);

        Map<String, Object> response = new HashMap<>();
        response.put("type", "ALL_ZONES_CLEARED");
        response.put("mapId", mapId);
        broadcast(response);
        sendSuccess(session, "All zones cleared for map: " + mapId, null);
    }

    private void sendInitialZones(WebSocketSession session) {
        try {
            List<NoGoZone> zones = noGoZoneService.getActiveZones();
            Map<String, Object> response = new HashMap<>();
            response.put("type", "INITIAL_ZONES");
            response.put("zones", zones);
            sendMessage(session, response);
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    public void broadcastZoneCreated(NoGoZone zone) {
        Map<String, Object> response = new HashMap<>();
        response.put("type", "ZONE_CREATED");
        response.put("zone", zone);
        broadcast(response);
    }

    public void broadcastZoneUpdated(NoGoZone zone) {
        Map<String, Object> response = new HashMap<>();
        response.put("type", "ZONE_UPDATED");
        response.put("zone", zone);
        broadcast(response);
    }

    public void broadcastZoneDeleted(String zoneId) {
        Map<String, Object> response = new HashMap<>();
        response.put("type", "ZONE_DELETED");
        response.put("zoneId", zoneId);
        broadcast(response);
    }

    private void broadcast(Object message) {
        try {
            String json = objectMapper.writeValueAsString(message);
            TextMessage textMessage = new TextMessage(json);
            for (WebSocketSession session : sessions) {
                if (session.isOpen()) {
                    session.sendMessage(textMessage);
                }
            }
        } catch (IOException e) {
            e.printStackTrace();
        }
    }

    private void sendMessage(WebSocketSession session, Object message) throws IOException {
        String json = objectMapper.writeValueAsString(message);
        session.sendMessage(new TextMessage(json));
    }

    private void sendSuccess(WebSocketSession session, String message, String zoneId) {
        try {
            Map<String, Object> response = new HashMap<>();
            response.put("type", "SUCCESS");
            response.put("message", message);
            if (zoneId != null) {
                response.put("zoneId", zoneId);
            }
            sendMessage(session, response);
        } catch (IOException e) {
            e.printStackTrace();
        }
    }

    private void sendError(WebSocketSession session, String error) {
        try {
            Map<String, Object> response = new HashMap<>();
            response.put("type", "ERROR");
            response.put("error", error);
            sendMessage(session, response);
        } catch (IOException e) {
            e.printStackTrace();
        }
    }
}
