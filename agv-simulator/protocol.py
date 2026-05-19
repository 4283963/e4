import struct
import json
from dataclasses import dataclass
from enum import Enum
from typing import Optional


class MessageType(Enum):
    HEARTBEAT = "HEARTBEAT"
    POSITION_REPORT = "POSITION_REPORT"
    STATUS_REPORT = "STATUS_REPORT"
    TASK_ACK = "TASK_ACK"
    TASK_COMPLETE = "TASK_COMPLETE"
    ERROR_REPORT = "ERROR_REPORT"
    PATH_ACK = "PATH_ACK"
    COMMAND = "COMMAND"


class AGVStatus(Enum):
    IDLE = "IDLE"
    MOVING = "MOVING"
    LOADING = "LOADING"
    UNLOADING = "UNLOADING"
    CHARGING = "CHARGING"
    WAITING = "WAITING"
    ERROR = "ERROR"
    OFFLINE = "OFFLINE"


@dataclass
class Point:
    x: float
    y: float

    def distance_to(self, other: 'Point') -> float:
        import math
        return math.hypot(other.x - self.x, other.y - self.y)


@dataclass
class Waypoint:
    node_id: str
    position: Point
    timestamp: int


@dataclass
class AGVMessage:
    type: MessageType
    agv_id: str
    timestamp: int
    payload: str

    def to_bytes(self) -> bytes:
        type_bytes = self.type.value.encode('utf-8')
        agv_id_bytes = self.agv_id.encode('utf-8')
        payload_bytes = self.payload.encode('utf-8') if self.payload else b''

        buf = bytearray()
        _write_varint(buf, len(type_bytes))
        buf.extend(type_bytes)
        _write_varint(buf, len(agv_id_bytes))
        buf.extend(agv_id_bytes)
        buf.extend(struct.pack('!Q', self.timestamp))
        _write_varint(buf, len(payload_bytes))
        buf.extend(payload_bytes)

        length = len(buf)
        return struct.pack('!I', length) + bytes(buf)


def _write_varint(buf: bytearray, value: int) -> None:
    while True:
        if (value & ~0x7F) == 0:
            buf.append(value)
            return
        else:
            buf.append((value & 0x7F) | 0x80)
            value >>= 7


def _read_varint(data: bytes, offset: int) -> tuple[int, int]:
    result = 0
    shift = 0
    while True:
        if offset >= len(data):
            raise ValueError("Incomplete varint")
        b = data[offset]
        offset += 1
        result |= (b & 0x7F) << shift
        if (b & 0x80) == 0:
            break
        shift += 7
        if shift >= 35:
            raise ValueError("VarInt too long")
    return result, offset


def decode_message(data: bytes) -> Optional[AGVMessage]:
    try:
        if len(data) < 4:
            return None

        length = struct.unpack('!I', data[:4])[0]
        if len(data) < 4 + length:
            return None

        body = data[4:4 + length]
        offset = 0

        type_len, offset = _read_varint(body, offset)
        type_name = body[offset:offset + type_len].decode('utf-8')
        offset += type_len

        agv_id_len, offset = _read_varint(body, offset)
        agv_id = body[offset:offset + agv_id_len].decode('utf-8')
        offset += agv_id_len

        timestamp = struct.unpack('!Q', body[offset:offset + 8])[0]
        offset += 8

        payload_len, offset = _read_varint(body, offset)
        payload = body[offset:offset + payload_len].decode('utf-8') if payload_len > 0 else ""

        return AGVMessage(
            type=MessageType(type_name),
            agv_id=agv_id,
            timestamp=timestamp,
            payload=payload
        )
    except Exception:
        return None
