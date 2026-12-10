import { Component, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatTableModule } from '@angular/material/table';
import { firstValueFrom } from 'rxjs';

import { DocumentsApi } from '../../core/api';
import { Category } from '../../core/models';
import { ReferenceData } from '../../core/reference-data';
import { Toast } from '../../core/toast.service';

@Component({
  selector: 'app-categories',
  imports: [FormsModule, MatButtonModule, MatFormFieldModule, MatIconModule, MatInputModule, MatTableModule],
  template: `
    <div class="page">
      <div class="page-header"><h1>Catégories de documents</h1></div>
      <form class="card row add" (ngSubmit)="add()">
        <mat-form-field><mat-label>Code</mat-label><input matInput [(ngModel)]="code" name="code" maxlength="50" /><mat-hint>ex. emplois-du-temps</mat-hint></mat-form-field>
        <mat-form-field><mat-label>Nom</mat-label><input matInput [(ngModel)]="name" name="name" maxlength="100" /></mat-form-field>
        <mat-form-field class="grow"><mat-label>Description</mat-label><input matInput [(ngModel)]="description" name="description" maxlength="500" /></mat-form-field>
        <button mat-flat-button type="submit" [disabled]="!valid()"><mat-icon>add</mat-icon>Ajouter</button>
      </form>
      <div class="card" style="padding:0">
        <table mat-table [dataSource]="categories()" class="full">
          <ng-container matColumnDef="name"><th mat-header-cell *matHeaderCellDef>Nom</th><td mat-cell *matCellDef="let c">{{ c.name }}</td></ng-container>
          <ng-container matColumnDef="code"><th mat-header-cell *matHeaderCellDef>Code</th><td mat-cell *matCellDef="let c"><code>{{ c.code }}</code></td></ng-container>
          <ng-container matColumnDef="description"><th mat-header-cell *matHeaderCellDef>Description</th><td mat-cell *matCellDef="let c">{{ c.description ?? '' }}</td></ng-container>
          <tr mat-header-row *matHeaderRowDef="columns"></tr>
          <tr mat-row *matRowDef="let c; columns: columns"></tr>
        </table>
      </div>
    </div>
  `,
  styles: `.add { margin-bottom: 16px; } .grow { flex: 1; }`,
})
export class CategoriesPage {
  private readonly api = inject(DocumentsApi);
  private readonly reference = inject(ReferenceData);
  private readonly toast = inject(Toast);
  protected readonly categories = signal<Category[]>([]);
  protected readonly columns = ['name', 'code', 'description'];
  protected code = '';
  protected name = '';
  protected description = '';

  constructor() {
    this.load();
  }

  protected valid(): boolean {
    return /^[a-z0-9][a-z0-9-]{0,49}$/.test(this.code) && !!this.name.trim();
  }

  protected async add(): Promise<void> {
    try {
      await firstValueFrom(this.api.createCategory({ code: this.code, name: this.name.trim(), description: this.description.trim() || null }));
      this.toast.ok('Catégorie ajoutée.');
      this.code = this.name = this.description = '';
      this.load(true);
    } catch (e) {
      this.toast.error(e);
    }
  }

  private load(reload = false): void {
    this.reference.categories(reload).subscribe({ next: (c) => this.categories.set(c), error: (e) => this.toast.error(e) });
  }
}
