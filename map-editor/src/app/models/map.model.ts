export interface Point {
  x: number;
  y: number;
}

export type NodeType = 'NORMAL' | 'CHARGING' | 'PICKUP' | 'DROPOFF' | 'INTERSECTION';

export interface MapNode {
  id: string;
  position: Point;
  type: NodeType;
  isChargingStation: boolean;
}

export type EdgeDirection = 'FORWARD' | 'BACKWARD' | 'BIDIRECTIONAL';

export interface MapEdge {
  id: string;
  fromNodeId: string;
  toNodeId: string;
  direction: EdgeDirection;
  weight: number;
  bidirectional: boolean;
}

export interface TopologyMap {
  id: string;
  name: string;
  nodes: MapNode[];
  edges: MapEdge[];
  width: number;
  height: number;
}

export interface Rectangle {
  minX: number;
  minY: number;
  maxX: number;
  maxY: number;
}

export type ZoneType = 'TEMPORARY_OBSTACLE' | 'MAINTENANCE_AREA' | 'SPILL_HAZARD' | 'CONSTRUCTION_ZONE' | 'CUSTOM';
export type ZoneStatus = 'ACTIVE' | 'EXPIRED' | 'CLEARED';

export interface NoGoZone {
  id: string;
  mapId: string;
  name: string;
  area: Rectangle;
  type: ZoneType;
  status: ZoneStatus;
  reason: string;
  createdAt: number;
  expiresAt: number;
  createdBy: string;
}
