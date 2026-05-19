import struct
import json
from twisted.internet import protocol, reactor, task
from twisted.python import log

from protocol import AGVMessage, MessageType
from agv import AGV, AGVState


class AGVClientProtocol(protocol.Protocol):
    def __init__(self, factory, agv_id):
        self.factory = factory
        self.agv_id = agv_id
        self.agv: AGV | None = None
        self.buffer = b""
        self.heartbeat_task = None
        self.update_task = None

    def connectionMade(self):
        log.msg(f"AGV {self.agv_id} connected to dispatch server")

        start_pos = self.factory.get_start_position(self.agv_id)
        self.agv = AGV(agv_id=self.agv_id, start_position=start_pos)
        self.factory.register_agv(self.agv_id, self)

        heartbeat = AGVMessage(
            type=MessageType.HEARTBEAT,
            agv_id=self.agv_id,
            timestamp=int(self.factory.current_time() * 1000),
            payload=json.dumps({
                "status": "IDLE",
                "battery": 100.0,
                "speed": self.agv.speed,
                "maxLoad": 100.0
            })
        )
        self.send_message(heartbeat)

        self.heartbeat_task = task.LoopingCall(self._send_heartbeat)
        self.heartbeat_task.start(2.0)

        self.update_task = task.LoopingCall(self._update_agv)
        self.update_task.start(0.1)

    def connectionLost(self, reason):
        log.msg(f"AGV {self.agv_id} disconnected: {reason}")
        self.factory.unregister_agv(self.agv_id)
        if self.heartbeat_task:
            self.heartbeat_task.stop()
        if self.update_task:
            self.update_task.stop()

    def dataReceived(self, data):
        self.buffer += data

        while True:
            if len(self.buffer) < 4:
                break

            length = struct.unpack('!I', self.buffer[:4])[0]
            total_length = 4 + length

            if len(self.buffer) < total_length:
                break

            message_data = self.buffer[:total_length]
            self.buffer = self.buffer[total_length:]

            self._handle_message(message_data)

    def _handle_message(self, data):
        from protocol import decode_message
        message = decode_message(data)
        if not message:
            return

        if message.type == MessageType.COMMAND and self.agv:
            try:
                command = json.loads(message.payload)
                response_messages = self.agv.handle_command(command)
                for msg in response_messages:
                    self.send_message(msg)
            except json.JSONDecodeError:
                log.err(f"Invalid command payload from server")

    def _send_heartbeat(self):
        if self.agv:
            heartbeat = AGVMessage(
                type=MessageType.HEARTBEAT,
                agv_id=self.agv_id,
                timestamp=int(self.factory.current_time() * 1000),
                payload=json.dumps({
                    "status": self.agv.status.value,
                    "battery": self.agv.battery_level,
                    "state": self.agv.state.value
                })
            )
            self.send_message(heartbeat)

    def _update_agv(self):
        if self.agv:
            messages = self.agv.update(0.1)
            for msg in messages:
                self.send_message(msg)

    def send_message(self, message: AGVMessage):
        if self.transport and self.transport.connected:
            self.transport.write(message.to_bytes())


class AGVClientFactory(protocol.ClientFactory):
    def __init__(self, num_agvs: int = 100, grid_width: int = 20, grid_height: int = 15):
        self.num_agvs = num_agvs
        self.grid_width = grid_width
        self.grid_height = grid_height
        self.clients: dict[str, AGVClientProtocol] = {}
        self.start_time = self.current_time()

    def get_start_position(self, agv_id: str):
        agv_num = int(agv_id.split('_')[1]) if '_' in agv_id else 0
        x = (agv_num % self.grid_width) * 20 + 10
        y = (agv_num // self.grid_width) * 20 + 10
        from protocol import Point
        return Point(x=float(x), y=float(y))

    def current_time(self) -> float:
        import time
        return time.time()

    def register_agv(self, agv_id: str, client: AGVClientProtocol):
        self.clients[agv_id] = client
        log.msg(f"Registered AGV {agv_id}, total: {len(self.clients)}")

    def unregister_agv(self, agv_id: str):
        self.clients.pop(agv_id, None)

    def buildProtocol(self, addr):
        agv_index = len(self.clients)
        agv_id = f"agv_{agv_index:04d}"
        return AGVClientProtocol(self, agv_id)

    def clientConnectionFailed(self, connector, reason):
        log.err(f"Connection failed: {reason}")

    def clientConnectionLost(self, connector, reason):
        log.err(f"Connection lost: {reason}")

    def start_agvs(self, host: str, port: int, delay: float = 0.1):
        for i in range(self.num_agvs):
            reactor.callLater(
                i * delay,
                lambda: reactor.connectTCP(host, port, self)
            )
        log.msg(f"Starting {self.num_agvs} AGV connections to {host}:{port}")
