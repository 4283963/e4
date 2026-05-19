import { Injectable, OnDestroy } from '@angular/core';
import { Subject, BehaviorSubject, Observable } from 'rxjs';
import { NoGoZone } from '../models/map.model';

@Injectable({ providedIn: 'root' })
export class NoGoZoneWebSocketService implements OnDestroy {
  private ws: WebSocket | null = null;
  private zonesSubject = new BehaviorSubject<NoGoZone[]>([]);
  private errorSubject = new Subject<string>();
  private reconnectAttempts = 0;
  private maxReconnectAttempts = 5;
  private reconnectDelay = 2000;

  zones$ = this.zonesSubject.asObservable();
  errors$ = this.errorSubject.asObservable();

  connect(mapId: string) {
    const protocol = window.location.protocol === 'https:' ? 'wss:' : 'ws:';
    const wsUrl = `${protocol}//${window.location.host}/ws/nogo-zones`;

    try {
      this.ws = new WebSocket(wsUrl);

      this.ws.onopen = () => {
        console.log('NoGoZone WebSocket connected');
        this.reconnectAttempts = 0;
      };

      this.ws.onmessage = (event) => {
        try {
          const message = JSON.parse(event.data);
          this.handleMessage(message);
        } catch (e) {
          console.error('Failed to parse WebSocket message', e);
        }
      };

      this.ws.onerror = (error) => {
        console.error('WebSocket error', error);
        this.errorSubject.next('WebSocket连接错误');
      };

      this.ws.onclose = () => {
        console.log('NoGoZone WebSocket disconnected');
        this.attemptReconnect(mapId);
      };
    } catch (e) {
      console.error('Failed to connect WebSocket', e);
      this.errorSubject.next('无法连接到服务器');
    }
  }

  private handleMessage(message: any) {
    switch (message.type) {
      case 'INITIAL_ZONES':
        this.zonesSubject.next(message.zones || []);
        break;
      case 'ZONE_CREATED':
        this.addZone(message.zone);
        break;
      case 'ZONE_UPDATED':
        this.updateZone(message.zone);
        break;
      case 'ZONE_DELETED':
        this.removeZone(message.zoneId);
        break;
      case 'ALL_ZONES_CLEARED':
        this.zonesSubject.next([]);
        break;
      case 'SUCCESS':
        console.log('Operation success:', message.message);
        break;
      case 'ERROR':
        console.error('Server error:', message.error);
        this.errorSubject.next(message.error);
        break;
    }
  }

  private addZone(zone: NoGoZone) {
    const current = this.zonesSubject.value;
    if (!current.find(z => z.id === zone.id)) {
      this.zonesSubject.next([...current, zone]);
    }
  }

  private updateZone(zone: NoGoZone) {
    const current = this.zonesSubject.value;
    this.zonesSubject.next(current.map(z => z.id === zone.id ? zone : z));
  }

  private removeZone(zoneId: string) {
    const current = this.zonesSubject.value;
    this.zonesSubject.next(current.filter(z => z.id !== zoneId));
  }

  private attemptReconnect(mapId: string) {
    if (this.reconnectAttempts < this.maxReconnectAttempts) {
      this.reconnectAttempts++;
      console.log(`Attempting reconnect (${this.reconnectAttempts}/${this.maxReconnectAttempts})...`);
      setTimeout(() => this.connect(mapId), this.reconnectDelay);
    } else {
      this.errorSubject.next('连接已断开，请刷新页面重试');
    }
  }

  createZone(zone: Partial<NoGoZone>) {
    if (this.ws && this.ws.readyState === WebSocket.OPEN) {
      this.ws.send(JSON.stringify({
        action: 'CREATE_ZONE',
        zone: zone,
        createdBy: 'map-editor'
      }));
    }
  }

  updateZone(zoneId: string, zone: Partial<NoGoZone>) {
    if (this.ws && this.ws.readyState === WebSocket.OPEN) {
      this.ws.send(JSON.stringify({
        action: 'UPDATE_ZONE',
        zoneId: zoneId,
        zone: zone
      }));
    }
  }

  deleteZone(zoneId: string) {
    if (this.ws && this.ws.readyState === WebSocket.OPEN) {
      this.ws.send(JSON.stringify({
        action: 'DELETE_ZONE',
        zoneId: zoneId
      }));
    }
  }

  clearAllZones(mapId: string) {
    if (this.ws && this.ws.readyState === WebSocket.OPEN) {
      this.ws.send(JSON.stringify({
        action: 'CLEAR_ALL',
        mapId: mapId
      }));
    }
  }

  getZones() {
    if (this.ws && this.ws.readyState === WebSocket.OPEN) {
      this.ws.send(JSON.stringify({ action: 'GET_ZONES' }));
    }
  }

  getCurrentZones(): NoGoZone[] {
    return this.zonesSubject.value;
  }

  disconnect() {
    if (this.ws) {
      this.ws.close();
      this.ws = null;
    }
  }

  ngOnDestroy() {
    this.disconnect();
    this.zonesSubject.complete();
    this.errorSubject.complete();
  }
}
