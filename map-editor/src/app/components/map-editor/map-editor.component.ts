import { Component, OnInit, ViewChild, ElementRef, AfterViewInit, OnDestroy } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, Router } from '@angular/router';
import { MapService } from '../../services/map.service';
import { NoGoZoneWebSocketService } from '../../services/nogo-zone-websocket.service';
import { TopologyMap, MapNode, MapEdge, NodeType, EdgeDirection, Point, NoGoZone, ZoneType } from '../../models/map.model';
import { Subscription } from 'rxjs';

type EditorTool = 'select' | 'node' | 'edge' | 'delete' | 'nogo-zone';

@Component({
  selector: 'app-map-editor',
  standalone: true,
  imports: [CommonModule, FormsModule],
  template: `
    <div class="editor-container">
      <div class="editor-sidebar">
        <div class="sidebar-section">
          <h3>地图信息</h3>
          <label>地图名称</label>
          <input [(ngModel)]="mapName" type="text" placeholder="输入地图名称">
        </div>

        <div class="sidebar-section">
          <h3>编辑工具</h3>
          <div class="tool-buttons">
            <button [class.active]="currentTool === 'select'" (click)="setTool('select')">
              <span class="tool-icon">↖</span> 选择
            </button>
            <button [class.active]="currentTool === 'node'" (click)="setTool('node')">
              <span class="tool-icon">●</span> 节点
            </button>
            <button [class.active]="currentTool === 'edge'" (click)="setTool('edge')">
              <span class="tool-icon">─</span> 路径
            </button>
            <button [class.active]="currentTool === 'nogo-zone'" (click)="setTool('nogo-zone')">
              <span class="tool-icon">⬛</span> 禁行区
            </button>
            <button [class.active]="currentTool === 'delete'" (click)="setTool('delete')">
              <span class="tool-icon">🗑</span> 删除
            </button>
          </div>
        </div>

        <div class="sidebar-section" *ngIf="currentTool === 'nogo-zone'">
          <h3>禁行区设置</h3>
          <label>区域名称</label>
          <input [(ngModel)]="newZoneName" type="text" placeholder="临时故障区">
          <label>区域类型</label>
          <select [(ngModel)]="newZoneType">
            <option value="TEMPORARY_OBSTACLE">临时故障</option>
            <option value="MAINTENANCE_AREA">维护区域</option>
            <option value="SPILL_HAZARD">泄漏危险</option>
            <option value="CONSTRUCTION_ZONE">施工区域</option>
            <option value="CUSTOM">自定义</option>
          </select>
          <label>过期时间 (毫秒，0=永不过期)</label>
          <input [(ngModel)]="newZoneDuration" type="number" placeholder="3600000">
          <label>原因说明</label>
          <input [(ngModel)]="newZoneReason" type="text" placeholder="选填">
          <p class="hint">在画布上拖动鼠标框选矩形区域</p>
        </div>

        <div class="sidebar-section" *ngIf="noGoZones.length > 0">
          <h3>活跃禁行区 ({{ noGoZones.length }})</h3>
          <div class="zone-list">
            <div class="zone-item" *ngFor="let zone of noGoZones" [class.selected]="selectedZone?.id === zone.id">
              <div class="zone-header" (click)="selectZone(zone)">
                <span class="zone-color" [style.background]="getZoneColor(zone.type)"></span>
                <span class="zone-name">{{ zone.name }}</span>
              </div>
              <div class="zone-actions" *ngIf="selectedZone?.id === zone.id">
                <span class="zone-type">{{ getZoneTypeName(zone.type) }}</span>
                <button class="btn-delete-zone" (click)="deleteZone(zone.id)">删除</button>
              </div>
            </div>
          </div>
          <button class="btn-clear-zones" (click)="clearAllZones()" *ngIf="noGoZones.length > 0">
            清除所有禁行区
          </button>
        </div>

        <div class="sidebar-section" *ngIf="selectedNode">
          <h3>节点属性</h3>
          <label>节点ID: {{ selectedNode.id }}</label>
          <label>节点类型</label>
          <select [(ngModel)]="selectedNode.type">
            <option value="NORMAL">普通节点</option>
            <option value="CHARGING">充电站</option>
            <option value="PICKUP">取货点</option>
            <option value="DROPOFF">卸货点</option>
            <option value="INTERSECTION">交叉点</option>
          </select>
          <label>
            <input type="checkbox" [(ngModel)]="selectedNode.isChargingStation">
            充电站
          </label>
          <button class="btn-apply" (click)="applyNodeChanges()">应用更改</button>
        </div>

        <div class="sidebar-section" *ngIf="selectedEdge">
          <h3>路径属性</h3>
          <label>路径ID: {{ selectedEdge.id }}</label>
          <label>方向</label>
          <select [(ngModel)]="selectedEdge.direction">
            <option value="FORWARD">单向 (正向)</option>
            <option value="BACKWARD">单向 (反向)</option>
            <option value="BIDIRECTIONAL">双向</option>
          </select>
          <label>权重: {{ selectedEdge.weight.toFixed(2) }}</label>
          <button class="btn-apply" (click)="applyEdgeChanges()">应用更改</button>
        </div>

        <div class="sidebar-actions">
          <button class="btn-save" (click)="saveMap()">保存地图</button>
          <button class="btn-clear" (click)="clearMap()">清空画布</button>
          <button class="btn-back" (click)="goBack()">返回列表</button>
        </div>

        <div class="sidebar-info">
          <p>节点数: {{ currentMap.nodes.length }}</p>
          <p>路径数: {{ currentMap.edges.length }}</p>
          <p>禁行区: {{ noGoZones.length }}</p>
        </div>
      </div>

      <div class="canvas-container">
        <canvas #mapCanvas
          (mousedown)="onMouseDown($event)"
          (mousemove)="onMouseMove($event)"
          (mouseup)="onMouseUp($event)"
          (contextmenu)="$event.preventDefault()">
        </canvas>
      </div>
    </div>
  `,
  styles: [`
    .editor-container {
      display: flex;
      height: calc(100vh - 120px);
      gap: 1rem;
    }
    .editor-sidebar {
      width: 320px;
      background: white;
      border-radius: 12px;
      padding: 1.5rem;
      box-shadow: 0 4px 6px rgba(0,0,0,0.05);
      overflow-y: auto;
    }
    .sidebar-section {
      margin-bottom: 1.5rem;
      padding-bottom: 1.5rem;
      border-bottom: 1px solid #e5e7eb;
    }
    .sidebar-section:last-of-type {
      border-bottom: none;
    }
    .sidebar-section h3 {
      margin: 0 0 1rem 0;
      color: #1f2937;
      font-size: 1rem;
    }
    .sidebar-section label {
      display: block;
      margin-bottom: 0.5rem;
      color: #6b7280;
      font-size: 0.875rem;
    }
    .sidebar-section input[type="text"],
    .sidebar-section input[type="number"],
    .sidebar-section select {
      width: 100%;
      padding: 0.5rem;
      border: 1px solid #d1d5db;
      border-radius: 6px;
      margin-bottom: 0.75rem;
      font-size: 0.875rem;
    }
    .hint {
      color: #9ca3af;
      font-size: 0.75rem;
      margin: 0;
    }
    .tool-buttons {
      display: grid;
      grid-template-columns: 1fr 1fr;
      gap: 0.5rem;
    }
    .tool-buttons button {
      padding: 0.75rem;
      border: 2px solid #e5e7eb;
      background: white;
      border-radius: 8px;
      cursor: pointer;
      transition: all 0.2s;
      display: flex;
      flex-direction: column;
      align-items: center;
      gap: 0.25rem;
      font-size: 0.875rem;
    }
    .tool-buttons button:hover {
      border-color: #3b82f6;
      background: #eff6ff;
    }
    .tool-buttons button.active {
      border-color: #3b82f6;
      background: #3b82f6;
      color: white;
    }
    .tool-icon {
      font-size: 1.25rem;
    }
    .zone-list {
      max-height: 200px;
      overflow-y: auto;
    }
    .zone-item {
      border: 1px solid #e5e7eb;
      border-radius: 6px;
      margin-bottom: 0.5rem;
      overflow: hidden;
    }
    .zone-item.selected {
      border-color: #3b82f6;
    }
    .zone-header {
      padding: 0.5rem 0.75rem;
      display: flex;
      align-items: center;
      gap: 0.5rem;
      cursor: pointer;
      background: #f9fafb;
    }
    .zone-header:hover {
      background: #f3f4f6;
    }
    .zone-color {
      width: 12px;
      height: 12px;
      border-radius: 3px;
    }
    .zone-name {
      flex: 1;
      font-size: 0.875rem;
      color: #374151;
    }
    .zone-actions {
      padding: 0.5rem 0.75rem;
      background: white;
      border-top: 1px solid #e5e7eb;
      display: flex;
      justify-content: space-between;
      align-items: center;
    }
    .zone-type {
      font-size: 0.75rem;
      color: #6b7280;
    }
    .btn-delete-zone {
      background: #fee2e2;
      color: #dc2626;
      border: none;
      padding: 0.25rem 0.75rem;
      border-radius: 4px;
      cursor: pointer;
      font-size: 0.75rem;
    }
    .btn-delete-zone:hover {
      background: #fecaca;
    }
    .btn-clear-zones {
      width: 100%;
      background: #fef3c7;
      color: #92400e;
      border: none;
      padding: 0.5rem;
      border-radius: 6px;
      cursor: pointer;
      font-size: 0.875rem;
      margin-top: 0.5rem;
    }
    .btn-clear-zones:hover {
      background: #fde68a;
    }
    .sidebar-actions {
      display: flex;
      flex-direction: column;
      gap: 0.5rem;
    }
    .btn-save {
      background: #10b981;
      color: white;
      border: none;
      padding: 0.75rem;
      border-radius: 8px;
      cursor: pointer;
      font-weight: 500;
    }
    .btn-save:hover {
      background: #059669;
    }
    .btn-clear {
      background: #f59e0b;
      color: white;
      border: none;
      padding: 0.75rem;
      border-radius: 8px;
      cursor: pointer;
      font-weight: 500;
    }
    .btn-clear:hover {
      background: #d97706;
    }
    .btn-back {
      background: #6b7280;
      color: white;
      border: none;
      padding: 0.75rem;
      border-radius: 8px;
      cursor: pointer;
      font-weight: 500;
    }
    .btn-back:hover {
      background: #4b5563;
    }
    .btn-apply {
      width: 100%;
      background: #3b82f6;
      color: white;
      border: none;
      padding: 0.5rem;
      border-radius: 6px;
      cursor: pointer;
      margin-top: 0.5rem;
    }
    .btn-apply:hover {
      background: #2563eb;
    }
    .sidebar-info {
      margin-top: 1.5rem;
      padding-top: 1rem;
      border-top: 1px solid #e5e7eb;
      color: #6b7280;
      font-size: 0.875rem;
    }
    .sidebar-info p {
      margin: 0.25rem 0;
    }
    .canvas-container {
      flex: 1;
      background: white;
      border-radius: 12px;
      box-shadow: 0 4px 6px rgba(0,0,0,0.05);
      overflow: hidden;
    }
    canvas {
      display: block;
      cursor: crosshair;
    }
  `]
})
export class MapEditorComponent implements OnInit, AfterViewInit, OnDestroy {
  @ViewChild('mapCanvas') canvasRef!: ElementRef<HTMLCanvasElement>;
  private ctx!: CanvasRenderingContext2D;
  private canvasWidth = 1200;
  private canvasHeight = 800;
  private scale = 2;

  currentTool: EditorTool = 'select';
  mapName = '新建地图';
  mapId: string | null = null;

  currentMap: TopologyMap = {
    id: '',
    name: '',
    nodes: [],
    edges: [],
    width: 600,
    height: 400
  };

  selectedNode: MapNode | null = null;
  selectedEdge: MapEdge | null = null;
  selectedZone: NoGoZone | null = null;
  private edgeStartNode: MapNode | null = null;
  private isDragging = false;
  private dragNode: MapNode | null = null;
  private mousePosition: Point = { x: 0, y: 0 };

  private isDrawingZone = false;
  private zoneStartPoint: Point | null = null;
  private zoneEndPoint: Point | null = null;
  newZoneName = '临时故障区';
  newZoneType: ZoneType = 'TEMPORARY_OBSTACLE';
  newZoneDuration = 0;
  newZoneReason = '';

  noGoZones: NoGoZone[] = [];
  private zonesSubscription!: Subscription;

  private readonly NODE_RADIUS = 12;
  private readonly GRID_SIZE = 20;

  constructor(
    private route: ActivatedRoute,
    private router: Router,
    private mapService: MapService,
    private zoneService: NoGoZoneWebSocketService
  ) {}

  ngOnInit() {
    this.mapId = this.route.snapshot.paramMap.get('id');
    if (this.mapId) {
      this.loadMap(this.mapId);
    }

    this.zonesSubscription = this.zoneService.zones$.subscribe(zones => {
      if (this.mapId) {
        this.noGoZones = zones.filter(z => z.mapId === this.mapId && z.status === 'ACTIVE');
        this.draw();
      }
    });
  }

  ngAfterViewInit() {
    const canvas = this.canvasRef.nativeElement;
    const container = canvas.parentElement;
    if (container) {
      this.canvasWidth = container.clientWidth;
      this.canvasHeight = container.clientHeight;
    }
    canvas.width = this.canvasWidth;
    canvas.height = this.canvasHeight;
    this.ctx = canvas.getContext('2d')!;
    this.draw();

    if (this.mapId) {
      this.zoneService.connect(this.mapId);
    }
  }

  ngOnDestroy() {
    if (this.zonesSubscription) {
      this.zonesSubscription.unsubscribe();
    }
    this.zoneService.disconnect();
  }

  setTool(tool: EditorTool) {
    this.currentTool = tool;
    this.selectedNode = null;
    this.selectedEdge = null;
    this.selectedZone = null;
    this.edgeStartNode = null;
    this.isDrawingZone = false;
    this.zoneStartPoint = null;
    this.zoneEndPoint = null;
    this.draw();
  }

  private loadMap(id: string) {
    this.mapService.getMap(id).subscribe({
      next: (map) => {
        this.currentMap = map;
        this.mapName = map.name;
        this.draw();
      },
      error: () => {
        alert('加载地图失败');
      }
    });
  }

  saveMap() {
    this.currentMap.name = this.mapName;
    if (this.mapId) {
      this.mapService.updateMap(this.mapId, this.currentMap).subscribe({
        next: () => alert('地图保存成功'),
        error: () => alert('保存失败')
      });
    } else {
      this.mapService.createMap(this.currentMap).subscribe({
        next: (map) => {
          this.mapId = map.id;
          this.currentMap.id = map.id;
          this.zoneService.connect(map.id);
          alert('地图创建成功');
        },
        error: () => alert('创建失败')
      });
    }
  }

  clearMap() {
    if (confirm('确定要清空画布吗？')) {
      this.currentMap.nodes = [];
      this.currentMap.edges = [];
      this.selectedNode = null;
      this.selectedEdge = null;
      this.edgeStartNode = null;
      this.draw();
    }
  }

  goBack() {
    this.router.navigate(['/']);
  }

  applyNodeChanges() {
    this.draw();
  }

  applyEdgeChanges() {
    if (this.selectedEdge) {
      this.selectedEdge.bidirectional = this.selectedEdge.direction === 'BIDIRECTIONAL';
    }
    this.draw();
  }

  selectZone(zone: NoGoZone) {
    this.selectedZone = this.selectedZone?.id === zone.id ? null : zone;
    this.draw();
  }

  deleteZone(zoneId: string) {
    if (confirm('确定要删除此禁行区吗？')) {
      this.zoneService.deleteZone(zoneId);
      this.selectedZone = null;
    }
  }

  clearAllZones() {
    if (this.mapId && confirm('确定要清除所有禁行区吗？')) {
      this.zoneService.clearAllZones(this.mapId);
      this.selectedZone = null;
    }
  }

  getZoneColor(type: ZoneType): string {
    const colors: Record<ZoneType, string> = {
      TEMPORARY_OBSTACLE: '#ef4444',
      MAINTENANCE_AREA: '#f59e0b',
      SPILL_HAZARD: '#8b5cf6',
      CONSTRUCTION_ZONE: '#06b6d4',
      CUSTOM: '#6b7280'
    };
    return colors[type] || '#ef4444';
  }

  getZoneTypeName(type: ZoneType): string {
    const names: Record<ZoneType, string> = {
      TEMPORARY_OBSTACLE: '临时故障',
      MAINTENANCE_AREA: '维护区域',
      SPILL_HAZARD: '泄漏危险',
      CONSTRUCTION_ZONE: '施工区域',
      CUSTOM: '自定义'
    };
    return names[type] || '未知';
  }

  onMouseDown(event: MouseEvent) {
    const rect = this.canvasRef.nativeElement.getBoundingClientRect();
    const x = (event.clientX - rect.left) / this.scale;
    const y = (event.clientY - rect.top) / this.scale;

    if (this.currentTool === 'nogo-zone') {
      this.isDrawingZone = true;
      this.zoneStartPoint = { x, y };
      this.zoneEndPoint = { x, y };
      this.selectedZone = null;
      return;
    }

    const node = this.getNodeAt(x, y);
    const edge = this.getEdgeAt(x, y);

    if (this.currentTool === 'select') {
      if (node) {
        this.selectedNode = node;
        this.selectedEdge = null;
        this.selectedZone = null;
        this.isDragging = true;
        this.dragNode = node;
      } else if (edge) {
        this.selectedEdge = edge;
        this.selectedNode = null;
        this.selectedZone = null;
      } else {
        this.selectedNode = null;
        this.selectedEdge = null;
        this.selectedZone = null;
      }
    } else if (this.currentTool === 'node') {
      if (!node) {
        this.addNode(x, y);
      }
    } else if (this.currentTool === 'edge') {
      if (node) {
        if (!this.edgeStartNode) {
          this.edgeStartNode = node;
        } else if (node !== this.edgeStartNode) {
          this.addEdge(this.edgeStartNode, node);
          this.edgeStartNode = null;
        }
      }
    } else if (this.currentTool === 'delete') {
      if (node) {
        this.deleteNode(node);
      } else if (edge) {
        this.deleteEdge(edge);
      }
    }

    this.draw();
  }

  onMouseMove(event: MouseEvent) {
    const rect = this.canvasRef.nativeElement.getBoundingClientRect();
    this.mousePosition = {
      x: (event.clientX - rect.left) / this.scale,
      y: (event.clientY - rect.top) / this.scale
    };

    if (this.isDrawingZone && this.zoneStartPoint) {
      this.zoneEndPoint = { x: this.mousePosition.x, y: this.mousePosition.y };
      this.draw();
    }

    if (this.isDragging && this.dragNode) {
      this.dragNode.position.x = Math.round(this.mousePosition.x / this.GRID_SIZE) * this.GRID_SIZE;
      this.dragNode.position.y = Math.round(this.mousePosition.y / this.GRID_SIZE) * this.GRID_SIZE;
      this.updateEdgeWeights(this.dragNode);
      this.draw();
    }

    if (this.currentTool === 'edge' && this.edgeStartNode) {
      this.draw();
    }

    if (this.currentTool === 'nogo-zone' && this.isDrawingZone) {
      this.draw();
    }
  }

  onMouseUp() {
    if (this.isDrawingZone && this.zoneStartPoint && this.zoneEndPoint) {
      this.createNoGoZone();
    }
    this.isDragging = false;
    this.dragNode = null;
    this.isDrawingZone = false;
    this.zoneStartPoint = null;
    this.zoneEndPoint = null;
  }

  private createNoGoZone() {
    if (!this.zoneStartPoint || !this.zoneEndPoint || !this.mapId) return;

    const minX = Math.min(this.zoneStartPoint.x, this.zoneEndPoint.x);
    const maxX = Math.max(this.zoneStartPoint.x, this.zoneEndPoint.x);
    const minY = Math.min(this.zoneStartPoint.y, this.zoneEndPoint.y);
    const maxY = Math.max(this.zoneStartPoint.y, this.zoneEndPoint.y);

    const width = maxX - minX;
    const height = maxY - minY;

    if (width < 10 || height < 10) {
      return;
    }

    const zone: Partial<NoGoZone> = {
      mapId: this.mapId,
      name: this.newZoneName || '临时故障区',
      area: { minX, minY, maxX, maxY },
      type: this.newZoneType,
      reason: this.newZoneReason,
      expiresAt: this.newZoneDuration > 0 ? Date.now() + this.newZoneDuration : 0
    };

    this.zoneService.createZone(zone);
    this.draw();
  }

  private addNode(x: number, y: number) {
    const snappedX = Math.round(x / this.GRID_SIZE) * this.GRID_SIZE;
    const snappedY = Math.round(y / this.GRID_SIZE) * this.GRID_SIZE;

    const node: MapNode = {
      id: `node_${Date.now()}`,
      position: { x: snappedX, y: snappedY },
      type: 'NORMAL',
      isChargingStation: false
    };

    this.currentMap.nodes.push(node);
    this.updateMapBounds();
  }

  private addEdge(from: MapNode, to: MapNode) {
    const existingEdge = this.currentMap.edges.find(
      e => (e.fromNodeId === from.id && e.toNodeId === to.id) ||
           (e.bidirectional && e.fromNodeId === to.id && e.toNodeId === from.id)
    );

    if (existingEdge) return;

    const weight = Math.hypot(to.position.x - from.position.x, to.position.y - from.position.y);

    const edge: MapEdge = {
      id: `edge_${Date.now()}`,
      fromNodeId: from.id,
      toNodeId: to.id,
      direction: 'BIDIRECTIONAL',
      weight: weight,
      bidirectional: true
    };

    this.currentMap.edges.push(edge);
  }

  private deleteNode(node: MapNode) {
    this.currentMap.edges = this.currentMap.edges.filter(
      e => e.fromNodeId !== node.id && e.toNodeId !== node.id
    );
    this.currentMap.nodes = this.currentMap.nodes.filter(n => n.id !== node.id);
    this.selectedNode = null;
    this.updateMapBounds();
  }

  private deleteEdge(edge: MapEdge) {
    this.currentMap.edges = this.currentMap.edges.filter(e => e.id !== edge.id);
    this.selectedEdge = null;
  }

  private updateEdgeWeights(node: MapNode) {
    this.currentMap.edges.forEach(edge => {
      if (edge.fromNodeId === node.id || edge.toNodeId === node.id) {
        const fromNode = this.currentMap.nodes.find(n => n.id === edge.fromNodeId);
        const toNode = this.currentMap.nodes.find(n => n.id === edge.toNodeId);
        if (fromNode && toNode) {
          edge.weight = Math.hypot(
            toNode.position.x - fromNode.position.x,
            toNode.position.y - fromNode.position.y
          );
        }
      }
    });
  }

  private updateMapBounds() {
    if (this.currentMap.nodes.length === 0) {
      this.currentMap.width = 600;
      this.currentMap.height = 400;
      return;
    }

    const xs = this.currentMap.nodes.map(n => n.position.x);
    const ys = this.currentMap.nodes.map(n => n.position.y);
    this.currentMap.width = Math.max(...xs) + 50;
    this.currentMap.height = Math.max(...ys) + 50;
  }

  private getNodeAt(x: number, y: number): MapNode | null {
    for (const node of this.currentMap.nodes) {
      const dist = Math.hypot(x - node.position.x, y - node.position.y);
      if (dist < this.NODE_RADIUS) {
        return node;
      }
    }
    return null;
  }

  private getEdgeAt(x: number, y: number): MapEdge | null {
    for (const edge of this.currentMap.edges) {
      const fromNode = this.currentMap.nodes.find(n => n.id === edge.fromNodeId);
      const toNode = this.currentMap.nodes.find(n => n.id === edge.toNodeId);
      if (!fromNode || !toNode) continue;

      const dist = this.pointToLineDistance(
        x, y,
        fromNode.position.x, fromNode.position.y,
        toNode.position.x, toNode.position.y
      );

      if (dist < 6) {
        return edge;
      }
    }
    return null;
  }

  private pointToLineDistance(px: number, py: number, x1: number, y1: number, x2: number, y2: number): number {
    const A = px - x1;
    const B = py - y1;
    const C = x2 - x1;
    const D = y2 - y1;

    const dot = A * C + B * D;
    const lenSq = C * C + D * D;
    let param = lenSq !== 0 ? dot / lenSq : -1;

    let xx, yy;
    if (param < 0) { xx = x1; yy = y1; }
    else if (param > 1) { xx = x2; yy = y2; }
    else { xx = x1 + param * C; yy = y1 + param * D; }

    return Math.hypot(px - xx, py - yy);
  }

  private draw() {
    if (!this.ctx) return;

    this.ctx.save();
    this.ctx.scale(this.scale, this.scale);

    this.ctx.fillStyle = '#f8fafc';
    this.ctx.fillRect(0, 0, this.canvasWidth, this.canvasHeight);

    this.drawGrid();
    this.drawNoGoZones();
    this.drawEdges();
    this.drawNodes();

    if (this.currentTool === 'edge' && this.edgeStartNode) {
      this.drawEdgePreview();
    }

    if (this.isDrawingZone && this.zoneStartPoint && this.zoneEndPoint) {
      this.drawZonePreview();
    }

    this.ctx.restore();
  }

  private drawGrid() {
    this.ctx.strokeStyle = '#e2e8f0';
    this.ctx.lineWidth = 0.5;

    for (let x = 0; x <= this.canvasWidth; x += this.GRID_SIZE) {
      this.ctx.beginPath();
      this.ctx.moveTo(x, 0);
      this.ctx.lineTo(x, this.canvasHeight);
      this.ctx.stroke();
    }

    for (let y = 0; y <= this.canvasHeight; y += this.GRID_SIZE) {
      this.ctx.beginPath();
      this.ctx.moveTo(0, y);
      this.ctx.lineTo(this.canvasWidth, y);
      this.ctx.stroke();
    }
  }

  private drawNoGoZones() {
    for (const zone of this.noGoZones) {
      const color = this.getZoneColor(zone.type);
      const isSelected = this.selectedZone?.id === zone.id;

      this.ctx.fillStyle = color + '33';
      this.ctx.strokeStyle = color;
      this.ctx.lineWidth = isSelected ? 3 : 2;

      const x = zone.area.minX;
      const y = zone.area.minY;
      const w = zone.area.maxX - zone.area.minX;
      const h = zone.area.maxY - zone.area.minY;

      this.ctx.fillRect(x, y, w, h);
      this.ctx.strokeRect(x, y, w, h);

      this.ctx.fillStyle = color;
      this.ctx.font = 'bold 11px sans-serif';
      this.ctx.textAlign = 'left';
      this.ctx.textBaseline = 'top';
      this.ctx.fillText(zone.name, x + 4, y + 4);
    }
  }

  private drawZonePreview() {
    if (!this.zoneStartPoint || !this.zoneEndPoint) return;

    const minX = Math.min(this.zoneStartPoint.x, this.zoneEndPoint.x);
    const maxX = Math.max(this.zoneStartPoint.x, this.zoneEndPoint.x);
    const minY = Math.min(this.zoneStartPoint.y, this.zoneEndPoint.y);
    const maxY = Math.max(this.zoneStartPoint.y, this.zoneEndPoint.y);

    const color = this.getZoneColor(this.newZoneType);

    this.ctx.fillStyle = color + '22';
    this.ctx.strokeStyle = color;
    this.ctx.lineWidth = 2;
    this.ctx.setLineDash([5, 5]);

    this.ctx.fillRect(minX, minY, maxX - minX, maxY - minY);
    this.ctx.strokeRect(minX, minY, maxX - minX, maxY - minY);

    this.ctx.setLineDash([]);
  }

  private drawEdges() {
    for (const edge of this.currentMap.edges) {
      const fromNode = this.currentMap.nodes.find(n => n.id === edge.fromNodeId);
      const toNode = this.currentMap.nodes.find(n => n.id === edge.toNodeId);
      if (!fromNode || !toNode) continue;

      const isSelected = this.selectedEdge?.id === edge.id;

      this.ctx.beginPath();
      this.ctx.moveTo(fromNode.position.x, fromNode.position.y);
      this.ctx.lineTo(toNode.position.x, toNode.position.y);

      if (isSelected) {
        this.ctx.strokeStyle = '#3b82f6';
        this.ctx.lineWidth = 4;
      } else {
        this.ctx.strokeStyle = '#64748b';
        this.ctx.lineWidth = 2;
      }
      this.ctx.stroke();

      if (!edge.bidirectional) {
        this.drawArrow(fromNode.position, toNode.position, isSelected);
      }
    }
  }

  private drawArrow(from: Point, to: Point, isSelected: boolean) {
    const angle = Math.atan2(to.y - from.y, to.x - from.x);
    const midX = (from.x + to.x) / 2;
    const midY = (from.y + to.y) / 2;
    const arrowLength = 10;
    const arrowWidth = 6;

    this.ctx.fillStyle = isSelected ? '#3b82f6' : '#64748b';
    this.ctx.beginPath();
    this.ctx.moveTo(midX, midY);
    this.ctx.lineTo(
      midX - arrowLength * Math.cos(angle) + arrowWidth * Math.sin(angle),
      midY - arrowLength * Math.sin(angle) - arrowWidth * Math.cos(angle)
    );
    this.ctx.lineTo(
      midX - arrowLength * Math.cos(angle) - arrowWidth * Math.sin(angle),
      midY - arrowLength * Math.sin(angle) + arrowWidth * Math.cos(angle)
    );
    this.ctx.closePath();
    this.ctx.fill();
  }

  private drawNodes() {
    for (const node of this.currentMap.nodes) {
      const isSelected = this.selectedNode?.id === node.id;
      const isEdgeStart = this.edgeStartNode?.id === node.id;

      this.ctx.beginPath();
      this.ctx.arc(node.position.x, node.position.y, this.NODE_RADIUS, 0, Math.PI * 2);

      let fillColor = '#e2e8f0';
      let strokeColor = '#64748b';

      if (node.type === 'CHARGING' || node.isChargingStation) {
        fillColor = '#bbf7d0';
        strokeColor = '#16a34a';
      } else if (node.type === 'PICKUP') {
        fillColor = '#bfdbfe';
        strokeColor = '#2563eb';
      } else if (node.type === 'DROPOFF') {
        fillColor = '#fed7aa';
        strokeColor = '#ea580c';
      } else if (node.type === 'INTERSECTION') {
        fillColor = '#fecaca';
        strokeColor = '#dc2626';
      }

      if (isSelected) {
        strokeColor = '#3b82f6';
        this.ctx.lineWidth = 3;
      } else if (isEdgeStart) {
        strokeColor = '#f59e0b';
        this.ctx.lineWidth = 3;
      } else {
        this.ctx.lineWidth = 2;
      }

      this.ctx.fillStyle = fillColor;
      this.ctx.strokeStyle = strokeColor;
      this.ctx.fill();
      this.ctx.stroke();

      if (node.isChargingStation) {
        this.ctx.fillStyle = '#16a34a';
        this.ctx.font = 'bold 12px sans-serif';
        this.ctx.textAlign = 'center';
        this.ctx.textBaseline = 'middle';
        this.ctx.fillText('⚡', node.position.x, node.position.y);
      }
    }
  }

  private drawEdgePreview() {
    if (!this.edgeStartNode) return;

    this.ctx.beginPath();
    this.ctx.moveTo(this.edgeStartNode.position.x, this.edgeStartNode.position.y);
    this.ctx.lineTo(this.mousePosition.x, this.mousePosition.y);
    this.ctx.strokeStyle = '#f59e0b';
    this.ctx.lineWidth = 2;
    this.ctx.setLineDash([5, 5]);
    this.ctx.stroke();
    this.ctx.setLineDash([]);
  }
}
