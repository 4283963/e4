package com.agv.dispatch.protocol;

import io.netty.buffer.ByteBuf;
import io.netty.channel.ChannelHandlerContext;
import io.netty.handler.codec.ByteToMessageDecoder;
import java.util.List;

public class AGVMessageDecoder extends ByteToMessageDecoder {
    private static final int MAX_MESSAGE_LENGTH = 10 * 1024 * 1024;

    @Override
    protected void decode(ChannelHandlerContext ctx, ByteBuf in, List<Object> out) throws Exception {
        if (in.readableBytes() < 4) {
            return;
        }
        in.markReaderIndex();
        int length = in.readInt();

        if (length < 0 || length > MAX_MESSAGE_LENGTH) {
            in.resetReaderIndex();
            throw new IllegalArgumentException("Message length out of bounds: " + length);
        }

        if (in.readableBytes() < length) {
            in.resetReaderIndex();
            return;
        }

        ByteBuf messageBuf = in.readSlice(length);
        AGVMessage message = parseMessage(messageBuf);
        out.add(message);
    }

    private AGVMessage parseMessage(ByteBuf buf) {
        String typeName = readString(buf);
        String agvId = readString(buf);
        long timestamp = buf.readLong();
        String payload = readString(buf);

        AGVMessage.MessageType type;
        try {
            type = AGVMessage.MessageType.valueOf(typeName);
        } catch (IllegalArgumentException e) {
            type = AGVMessage.MessageType.ERROR_REPORT;
        }

        return new AGVMessage(type, agvId, timestamp, payload);
    }

    private String readString(ByteBuf buf) {
        int length = readVarInt(buf);
        if (length <= 0) {
            return "";
        }
        byte[] bytes = new byte[length];
        buf.readBytes(bytes);
        return new String(bytes);
    }

    private int readVarInt(ByteBuf buf) {
        int result = 0;
        int shift = 0;
        while (true) {
            byte b = buf.readByte();
            result |= (b & 0x7F) << shift;
            if ((b & 0x80) == 0) {
                break;
            }
            shift += 7;
            if (shift >= 35) {
                throw new IllegalArgumentException("VarInt too long");
            }
        }
        return result;
    }
}
