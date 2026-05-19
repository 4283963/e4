import json
import random
import math
import time
from dataclasses import dataclass, field
from typing import List, Optional, Dict, Deque
from collections import deque
from enum import Enum

from protocol import Point, Waypoint, AGVStatus, AGVMessage, MessageType


class AGVState(Enum):
    INIT = "init"
    IDLE = "idle"
    MOVING = "moving"
    WAITING_AT_NODE = "waiting_at_node"
    CHARGING = "charging"
    LOADING = "loading"
    UNLOADING = "unloading"
    ERROR = "error"


@dataclass
class AGV:
    agv_id: str
    start_position: Point
    speed: float = 1.0
    battery_level: float = 100.0
    battery_drain_per_meter: float = 0.05
    charging_rate_per_second: float = 1.0
    low_battery_threshold: float = 20.0

    current_position: Point = field(init=False)
    current_node_id: Optional[str] = None
    target_node_id: Optional[str] = None
    current_path: List[Waypoint] = field(default_factory=list)
    path_index: int = 0
    state: AGVState = AGVState.INIT
    status: AGVStatus = AGVStatus.IDLE
    last_update: float = field(default_factory=time.time)
    task_queue: Deque[dict] = field(default_factory=deque)
    current_task: Optional[dict] = None
    pending_command: Optional[dict] = None
    move_start_time: float = 0.0
    move_start_position: Optional[Point] = None
    move_target_position: Optional[Point] = None
    move_distance: float = 0.0
    statistics: Dict = field(default_factory=lambda: {
        "total_distance": 0.0,
        "tasks_completed": 0,
        "total_runtime": 0.0,
        "charging_time": 0.0
    })

    def __post_init__(self):
        self.current_position = Point(self.start_position.x, self.start_position.y)

    def update(self, delta_time: float) -> List[AGVMessage]:
        messages: List[AGVMessage] = []
        now = time.time()

        if self.state == AGVState.INIT:
            self.state = AGVState.IDLE
            self.status = AGVStatus.IDLE
            messages.append(self._create_heartbeat())
            return messages

        if self.state == AGVState.MOVING:
            move_result = self._update_movement(delta_time)
            messages.extend(move_result)

        elif self.state == AGVState.CHARGING:
            self._update_charging(delta_time)

        elif self.state == AGVState.IDLE:
            if self.battery_level < self.low_battery_threshold:
                self._request_charging()
            elif self.task_queue:
                self._start_next_task()

        self._update_battery(delta_time)
        self.last_update = now

        if random.random() < 0.1:
            messages.append(self._create_position_report())

        if random.random() < 0.05:
            messages.append(self._create_status_report())

        return messages

    def _update_movement(self, delta_time: float) -> List[AGVMessage]:
        messages: List[AGVMessage] = []

        if not self.move_target_position or not self.move_start_position:
            self.state = AGVState.IDLE
            return messages

        elapsed = time.time() - self.move_start_time
        progress = min(1.0, (elapsed * self.speed) / max(0.01, self.move_distance))

        if progress >= 1.0:
            self.current_position = Point(
                self.move_target_position.x,
                self.move_target_position.y
            )
            self.statistics["total_distance"] += self.move_distance

            self.path_index += 1
            if self.path_index < len(self.current_path):
                self._start_move_to_next_waypoint()
            else:
                self._arrive_at_destination()
                messages.append(self._create_position_report())
                if self.current_task:
                    messages.append(self._create_task_complete())
        else:
            self.current_position = Point(
                self.move_start_position.x + (self.move_target_position.x - self.move_start_position.x) * progress,
                self.move_start_position.y + (self.move_target_position.y - self.move_start_position.y) * progress
            )

        return messages

    def _start_move_to_next_waypoint(self):
        waypoint = self.current_path[self.path_index]
        self.move_start_position = Point(self.current_position.x, self.current_position.y)
        self.move_target_position = Point(waypoint.position.x, waypoint.position.y)
        self.move_distance = self.move_start_position.distance_to(self.move_target_position)
        self.move_start_time = time.time()
        self.target_node_id = waypoint.node_id
        self.status = AGVStatus.MOVING

    def _arrive_at_destination(self):
        self.current_node_id = self.target_node_id
        self.current_path = []
        self.path_index = 0
        self.state = AGVState.IDLE
        self.status = AGVStatus.IDLE
        self.move_start_position = None
        self.move_target_position = None

        if self.current_task:
            self.statistics["tasks_completed"] += 1
            self.current_task = None

    def _update_charging(self, delta_time: float):
        self.battery_level = min(100.0, self.battery_level + self.charging_rate_per_second * delta_time)
        self.statistics["charging_time"] += delta_time

        if self.battery_level >= 95.0:
            self.state = AGVState.IDLE
            self.status = AGVStatus.IDLE

    def _update_battery(self, delta_time: float):
        if self.state == AGVState.MOVING:
            drain = self.speed * delta_time * self.battery_drain_per_meter
            self.battery_level = max(0.0, self.battery_level - drain)

    def _request_charging(self):
        pass

    def _start_next_task(self):
        if not self.task_queue:
            return

        task = self.task_queue.popleft()
        self.current_task = task
        self.current_path = [
            Waypoint(
                node_id=wp["nodeId"],
                position=Point(wp["position"]["x"], wp["position"]["y"]),
                timestamp=wp.get("timestamp", 0)
            ) for wp in task.get("path", [])
        ]
        self.path_index = 0

        if self.current_path:
            self._start_move_to_next_waypoint()
            self.state = AGVState.MOVING

    def assign_task(self, task: dict):
        self.task_queue.append(task)

    def assign_path(self, path: List[dict]):
        self.current_path = [
            Waypoint(
                node_id=wp["nodeId"],
                position=Point(wp["position"]["x"], wp["position"]["y"]),
                timestamp=wp.get("timestamp", 0)
            ) for wp in path
        ]
        self.path_index = 0
        if self.current_path:
            self._start_move_to_next_waypoint()
            self.state = AGVState.MOVING

    def _create_heartbeat(self) -> AGVMessage:
        return AGVMessage(
            type=MessageType.HEARTBEAT,
            agv_id=self.agv_id,
            timestamp=int(time.time() * 1000),
            payload=json.dumps({
                "status": self.status.value,
                "battery": self.battery_level,
                "state": self.state.value
            })
        )

    def _create_position_report(self) -> AGVMessage:
        return AGVMessage(
            type=MessageType.POSITION_REPORT,
            agv_id=self.agv_id,
            timestamp=int(time.time() * 1000),
            payload=json.dumps({
                "x": round(self.current_position.x, 2),
                "y": round(self.current_position.y, 2),
                "nodeId": self.current_node_id,
                "battery": round(self.battery_level, 1)
            })
        )

    def _create_status_report(self) -> AGVMessage:
        return AGVMessage(
            type=MessageType.STATUS_REPORT,
            agv_id=self.agv_id,
            timestamp=int(time.time() * 1000),
            payload=json.dumps({
                "status": self.status.value,
                "battery": round(self.battery_level, 1),
                "currentNodeId": self.current_node_id,
                "targetNodeId": self.target_node_id,
                "pathProgress": self.path_index,
                "pathTotal": len(self.current_path),
                "statistics": self.statistics
            })
        )

    def _create_task_complete(self) -> AGVMessage:
        return AGVMessage(
            type=MessageType.TASK_COMPLETE,
            agv_id=self.agv_id,
            timestamp=int(time.time() * 1000),
            payload=json.dumps({
                "taskId": self.current_task["id"] if self.current_task else "",
                "status": "completed"
            })
        )

    def handle_command(self, command: dict) -> List[AGVMessage]:
        messages: List[AGVMessage] = []
        cmd_type = command.get("command")

        if cmd_type == "MOVE":
            path = command.get("path", [])
            if path:
                self.assign_path(path)
                messages.append(AGVMessage(
                    type=MessageType.PATH_ACK,
                    agv_id=self.agv_id,
                    timestamp=int(time.time() * 1000),
                    payload=json.dumps({"accepted": True, "pathLength": len(path)})
                ))

        elif cmd_type == "TASK":
            task = command.get("task", {})
            self.assign_task(task)
            messages.append(AGVMessage(
                type=MessageType.TASK_ACK,
                agv_id=self.agv_id,
                timestamp=int(time.time() * 1000),
                payload=json.dumps({"taskId": task.get("id"), "accepted": True})
            ))

        elif cmd_type == "STOP":
            self.state = AGVState.IDLE
            self.status = AGVStatus.IDLE
            self.current_path = []
            self.path_index = 0

        elif cmd_type == "CHARGE":
            self.state = AGVState.CHARGING
            self.status = AGVStatus.CHARGING

        return messages
