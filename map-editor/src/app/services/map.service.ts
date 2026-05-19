import { Injectable } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable } from 'rxjs';
import { TopologyMap } from '../models/map.model';

@Injectable({ providedIn: 'root' })
export class MapService {
  private apiUrl = 'http://localhost:8080/api/maps';

  constructor(private http: HttpClient) {}

  getAllMaps(): Observable<TopologyMap[]> {
    return this.http.get<TopologyMap[]>(this.apiUrl);
  }

  getMap(id: string): Observable<TopologyMap> {
    return this.http.get<TopologyMap>(`${this.apiUrl}/${id}`);
  }

  createMap(map: TopologyMap): Observable<TopologyMap> {
    return this.http.post<TopologyMap>(this.apiUrl, map);
  }

  updateMap(id: string, map: TopologyMap): Observable<TopologyMap> {
    return this.http.put<TopologyMap>(`${this.apiUrl}/${id}`, map);
  }

  deleteMap(id: string): Observable<void> {
    return this.http.delete<void>(`${this.apiUrl}/${id}`);
  }
}
