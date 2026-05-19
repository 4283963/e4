import { Component, OnInit } from '@angular/core';
import { CommonModule } from '@angular/common';
import { RouterModule } from '@angular/router';
import { MapService } from '../services/map.service';
import { TopologyMap } from '../models/map.model';

@Component({
  selector: 'app-map-list',
  standalone: true,
  imports: [CommonModule, RouterModule],
  template: `
    <div class="map-list-container">
      <div class="header">
        <h2>拓扑地图列表</h2>
        <a routerLink="/editor" class="btn-primary">新建地图</a>
      </div>
      <div class="map-grid" *ngIf="maps.length > 0; else emptyState">
        <div class="map-card" *ngFor="let map of maps">
          <div class="map-card-header">
            <h3>{{ map.name }}</h3>
            <span class="node-count">{{ map.nodes.length }} 节点</span>
          </div>
          <div class="map-card-body">
            <p>路径: {{ map.edges.length }} 条</p>
            <p>尺寸: {{ map.width.toFixed(0) }} × {{ map.height.toFixed(0) }} m</p>
          </div>
          <div class="map-card-actions">
            <a [routerLink]="['/editor', map.id]" class="btn-secondary">编辑</a>
            <button (click)="deleteMap(map.id)" class="btn-danger">删除</button>
          </div>
        </div>
      </div>
      <ng-template #emptyState>
        <div class="empty-state">
          <p>暂无地图，点击"新建地图"开始创建</p>
        </div>
      </ng-template>
    </div>
  `,
  styles: [`
    .map-list-container {
      max-width: 1200px;
      margin: 0 auto;
    }
    .header {
      display: flex;
      justify-content: space-between;
      align-items: center;
      margin-bottom: 2rem;
    }
    .header h2 {
      margin: 0;
      color: #1f2937;
    }
    .btn-primary {
      background: #3b82f6;
      color: white;
      padding: 0.75rem 1.5rem;
      border-radius: 8px;
      text-decoration: none;
      font-weight: 500;
      transition: background 0.3s;
    }
    .btn-primary:hover {
      background: #2563eb;
    }
    .map-grid {
      display: grid;
      grid-template-columns: repeat(auto-fill, minmax(300px, 1fr));
      gap: 1.5rem;
    }
    .map-card {
      background: white;
      border-radius: 12px;
      box-shadow: 0 4px 6px rgba(0,0,0,0.05);
      overflow: hidden;
      transition: transform 0.2s, box-shadow 0.2s;
    }
    .map-card:hover {
      transform: translateY(-2px);
      box-shadow: 0 10px 25px rgba(0,0,0,0.1);
    }
    .map-card-header {
      padding: 1.5rem;
      border-bottom: 1px solid #e5e7eb;
      display: flex;
      justify-content: space-between;
      align-items: center;
    }
    .map-card-header h3 {
      margin: 0;
      color: #1f2937;
    }
    .node-count {
      background: #dbeafe;
      color: #1e40af;
      padding: 0.25rem 0.75rem;
      border-radius: 20px;
      font-size: 0.875rem;
    }
    .map-card-body {
      padding: 1.5rem;
      color: #6b7280;
    }
    .map-card-body p {
      margin: 0.5rem 0;
    }
    .map-card-actions {
      padding: 1rem 1.5rem;
      background: #f9fafb;
      display: flex;
      gap: 1rem;
    }
    .btn-secondary {
      flex: 1;
      text-align: center;
      background: #e5e7eb;
      color: #374151;
      padding: 0.5rem 1rem;
      border-radius: 6px;
      text-decoration: none;
      font-weight: 500;
    }
    .btn-secondary:hover {
      background: #d1d5db;
    }
    .btn-danger {
      flex: 1;
      background: #fee2e2;
      color: #dc2626;
      border: none;
      padding: 0.5rem 1rem;
      border-radius: 6px;
      cursor: pointer;
      font-weight: 500;
    }
    .btn-danger:hover {
      background: #fecaca;
    }
    .empty-state {
      text-align: center;
      padding: 4rem 2rem;
      color: #6b7280;
    }
  `]
})
export class MapListComponent implements OnInit {
  maps: TopologyMap[] = [];

  constructor(private mapService: MapService) {}

  ngOnInit() {
    this.loadMaps();
  }

  loadMaps() {
    this.mapService.getAllMaps().subscribe({
      next: (maps) => this.maps = maps,
      error: () => this.maps = []
    });
  }

  deleteMap(id: string) {
    if (confirm('确定要删除此地图吗？')) {
      this.mapService.deleteMap(id).subscribe({
        next: () => this.loadMaps()
      });
    }
  }
}
