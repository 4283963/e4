package com.agv.dispatch.websocket;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.socket.config.annotation.EnableWebSocket;
import org.springframework.web.socket.config.annotation.WebSocketConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry;

@Configuration
@EnableWebSocket
public class WebSocketConfig implements WebSocketConfigurer {
    @Autowired
    private AGVStatusWebSocketHandler agvStatusHandler;

    @Autowired
    private NoGoZoneWebSocketHandler noGoZoneHandler;

    @Override
    public void registerWebSocketHandlers(WebSocketHandlerRegistry registry) {
        registry.addHandler(agvStatusHandler, "/ws/agv-status")
                .setAllowedOrigins("*");
        registry.addHandler(noGoZoneHandler, "/ws/nogo-zones")
                .setAllowedOrigins("*");
    }
}
