package com.agv.dispatch.protocol;

import io.netty.buffer.ByteBuf;
import io.netty.channel.ChannelHandlerContext;
import io.netty.handler.codec.MessageToByteEncoder;

public class AGVMessageEncoder extends MessageToByteEncoder<AGVMessage> {

    @Override
    protected void encode(ChannelHandlerContext ctx, AGVMessage msg, ByteBuf out) throws Exception {
        int startIndex = out.writerIndex();
        out.writeInt(0);

        writeMessage(out, msg);

        int length = out.writerIndex() - startIndex - 4;
        out.setInt(startIndex, length);
    }

    private void writeMessage(ByteBuf out, AGVMessage msg) {
        writeString(out, msg.getType().name());
        writeString(out, msg.getAgvId());
        out.writeLong(msg.getTimestamp());
        writeString(out, msg.getPayload());
    }

    private void writeString(ByteBuf out, String s) {
        if (s == null) {
            writeVarInt(out, 0);
            return;
        }
        byte[] bytes = s.getBytes();
        writeVarInt(out, bytes.length);
        out.writeBytes(bytes);
    }

    private void writeVarInt(ByteBuf out, int value) {
        while (true) {
            if ((value & ~0x7F) == 0) {
                out.writeByte(value);
                return;
            } else {
                out.writeByte((value & 0x7F) | 0x80);
                value >>>= 7;
            }
        }
    }
}
