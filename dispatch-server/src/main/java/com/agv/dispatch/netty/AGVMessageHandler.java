package com.agv.dispatch.netty;

import com.agv.dispatch.model.AGV;
import com.agv.dispatch.model.Point;
import com.agv.dispatch.protocol.AGVMessage;
import com.agv.dispatch.service.AGVManager;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.SimpleChannelInboundHandler;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Component
@ChannelHandler.Sharable
public class AGVMessageHandler extends SimpleChannelInboundHandler<AGVMessage> {
    @Autowired
    private AGVManager agvManager;

    private final ObjectMapper objectMapper = new ObjectMapper();
    private final Map<String, ChannelHandlerContext> agvChannels = new ConcurrentHashMap<>();

    @Override
    public void channelActive(ChannelHandlerContext ctx) {
        System.out.println("New AGV connection: " + ctx.channel().remoteAddress());
    }

    @Override
    public void channelInactive(ChannelHandlerContext ctx) {
        String channelId = ctx.channel().id().asLongText();
        String agvId = agvManager.getAgvIdByChannel(channelId);
        if (agvId != null) {
            System.out.println("AGV disconnected: " + agvId);
            agvChannels.remove(agvId);
            agvManager.disassociateChannel(channelId);
        }
    }

    @Override
    protected void channelRead0(ChannelHandlerContext ctx, AGVMessage msg) throws Exception {
        String channelId = ctx.channel().id().asLongText();

        switch (msg.getType()) {
            case HEARTBEAT:
                handleHeartbeat(msg, ctx, channelId);
                break;
            case POSITION_REPORT:
                handlePositionReport(msg);
                break;
            case STATUS_REPORT:
                handleStatusReport(msg);
                break;
            case TASK_ACK:
            case TASK_COMPLETE:
                handleTaskAck(msg);
                break;
            case ERROR_REPORT:
                handleErrorReport(msg);
                break;
            default:
                break;
        }
    }

    private void handleHeartbeat(AGVMessage msg, ChannelHandlerContext ctx, String channelId) {
        String agvId = msg.getAgvId();
        if (agvId == null || agvId.isEmpty()) return;

        AGV agv = agvManager.getAGV(agvId);
        if (agv == null) {
            agv = new AGV();
            agv.setId(agvId);
            agv.setName("AGV-" + agvId);
            agv.setStatus(AGV.AGVStatus.IDLE);
            agv.setBatteryLevel(100.0);
            agv.setSpeed(1.0);
            agvManager.registerAGV(agv);
        }

        agvManager.associateChannel(agvId, channelId);
        agvChannels.put(agvId, ctx);
        agv.setLastUpdateTime(System.currentTimeMillis());
    }

    private void handlePositionReport(AGVMessage msg) throws Exception {
        JsonNode payload = objectMapper.readTree(msg.getPayload());
        double x = payload.get("x").asDouble();
        double y = payload.get("y").asDouble();
        String nodeId = payload.has("nodeId") ? payload.get("nodeId").asText() : null;
        double battery = payload.has("battery") ? payload.get("battery").asDouble() : 100.0;

        agvManager.updateAGVPosition(msg.getAgvId(), new Point(x, y), nodeId);
        agvManager.updateAGVBattery(msg.getAgvId(), battery);
    }

    private void handleStatusReport(AGVMessage msg) throws Exception {
        JsonNode payload = objectMapper.readTree(msg.getPayload());
        String statusStr = payload.get("status").asText();
        AGV.AGVStatus status = AGV.AGVStatus.valueOf(statusStr);
        agvManager.updateAGVStatus(msg.getAgvId(), status);
    }

    private void handleTaskAck(AGVMessage msg) {
        // Task acknowledgement handling
    }

    private void handleErrorReport(AGVMessage msg) {
        System.err.println("AGV " + msg.getAgvId() + " error: " + msg.getPayload());
        agvManager.updateAGVStatus(msg.getAgvId(), AGV.AGVStatus.ERROR);
    }

    public void sendCommand(String agvId, AGVMessage command) {
        ChannelHandlerContext ctx = agvChannels.get(agvId);
        if (ctx != null && ctx.channel().isActive()) {
            ctx.writeAndFlush(command);
        }
    }

    @Override
    public void exceptionCaught(ChannelHandlerContext ctx, Throwable cause) {
        cause.printStackTrace();
        ctx.close();
    }
}
