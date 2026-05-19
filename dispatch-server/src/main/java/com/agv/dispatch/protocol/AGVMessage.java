package com.agv.dispatch.protocol;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class AGVMessage {
    private MessageType type;
    private String agvId;
    private long timestamp;
    private String payload;

    public enum MessageType {
        HEARTBEAT,
        POSITION_REPORT,
        STATUS_REPORT,
        TASK_ACK,
        TASK_COMPLETE,
        ERROR_REPORT,
        PATH_ACK,
        COMMAND
    }
}
