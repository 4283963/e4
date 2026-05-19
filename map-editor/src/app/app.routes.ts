import { Routes } from '@angular/router';
import { MapEditorComponent } from './components/map-editor/map-editor.component';
import { MapListComponent } from './components/map-list/map-list.component';

export const routes: Routes = [
  { path: '', component: MapListComponent },
  { path: 'editor/:id', component: MapEditorComponent },
  { path: 'editor', component: MapEditorComponent }
];
