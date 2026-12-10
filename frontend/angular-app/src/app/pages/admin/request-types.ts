import { Component, inject, signal } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { FormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { MatTableModule } from '@angular/material/table';
import { firstValueFrom } from 'rxjs';

import { RequestsApi } from '../../core/api';
import { RequestType, RequestTypeForm } from '../../core/models';
import { ReferenceData } from '../../core/reference-data';
import { Toast } from '../../core/toast.service';
import { Chip } from '../../shared/status-chip';

const CODE = /^[a-z0-9][a-z0-9-]{0,49}$/;

@Component({
  selector: 'app-request-types',
  imports: [FormsModule, MatButtonModule, MatCheckboxModule, MatFormFieldModule, MatIconModule, MatInputModule, MatSelectModule, MatTableModule, Chip],
  template: `
    <div class="page">
      <div class="page-header">
        <h1>Types de demandes</h1>
        <button mat-flat-button (click)="edit(null)"><mat-icon>add</mat-icon>Nouveau type</button>
      </div>
      @if (draft(); as d) {
        <section class="card stack editor">
          <h2>{{ isNew() ? 'Nouveau type' : 'Modifier « ' + d.form.label + ' »' }}</h2>
          <div class="grid-2">
            <mat-form-field>
              <mat-label>Code</mat-label>
              <input matInput [(ngModel)]="d.code" [disabled]="!isNew()" maxlength="50" />
              <mat-hint>minuscules, chiffres et tirets (ex. attestation-stage)</mat-hint>
            </mat-form-field>
            <mat-form-field><mat-label>Libellé</mat-label><input matInput [(ngModel)]="d.form.label" maxlength="150" /></mat-form-field>
            <mat-form-field>
              <mat-label>Service qui traite</mat-label>
              <mat-select [(ngModel)]="d.form.handlingDepartment">
                <mat-option [value]="null">Département du demandeur</mat-option>
                @for (dep of departments() ?? []; track dep.code) { <mat-option [value]="dep.code">{{ dep.name }}</mat-option> }
              </mat-select>
            </mat-form-field>
            <mat-form-field><mat-label>Ordre d'affichage</mat-label><input matInput type="number" min="0" max="10000" [(ngModel)]="d.form.sortOrder" /></mat-form-field>
          </div>
          <mat-form-field><mat-label>Description (montrée aux étudiants)</mat-label><textarea matInput rows="2" [(ngModel)]="d.form.description" maxlength="2000"></textarea></mat-form-field>
          <div class="row">
            <mat-checkbox [(ngModel)]="d.form.requiresAttachment">Pièce jointe obligatoire</mat-checkbox>
            <mat-checkbox [(ngModel)]="d.form.active">Actif (proposé aux demandeurs)</mat-checkbox>
            <span class="spacer"></span>
            <button mat-button (click)="draft.set(null)">Annuler</button>
            <button mat-flat-button (click)="save(d.code, d.form)" [disabled]="!valid(d.code, d.form)">Enregistrer</button>
          </div>
        </section>
      }
      <div class="card" style="padding:0">
        <table mat-table [dataSource]="types()" class="full">
          <ng-container matColumnDef="label"><th mat-header-cell *matHeaderCellDef>Type</th>
            <td mat-cell *matCellDef="let t"><div>{{ t.label }}</div><div class="muted small">{{ t.code }}</div></td></ng-container>
          <ng-container matColumnDef="department"><th mat-header-cell *matHeaderCellDef>Traité par</th>
            <td mat-cell *matCellDef="let t">{{ t.handlingDepartment ?? 'Département du demandeur' }}</td></ng-container>
          <ng-container matColumnDef="attachment"><th mat-header-cell *matHeaderCellDef>Pièce jointe</th>
            <td mat-cell *matCellDef="let t">{{ t.requiresAttachment ? 'Obligatoire' : 'Facultative' }}</td></ng-container>
          <ng-container matColumnDef="active"><th mat-header-cell *matHeaderCellDef>État</th>
            <td mat-cell *matCellDef="let t"><app-chip [tone]="t.active ? 'ok' : 'muted'">{{ t.active ? 'Actif' : 'Inactif' }}</app-chip></td></ng-container>
          <tr mat-header-row *matHeaderRowDef="columns"></tr>
          <tr mat-row *matRowDef="let t; columns: columns" class="clickable" (click)="edit(t)"></tr>
        </table>
      </div>
    </div>
  `,
  styles: `.editor { margin-bottom: 16px; } h2 { font: var(--mat-sys-title-medium); margin: 0; }`,
})
export class RequestTypesPage {
  private readonly api = inject(RequestsApi);
  private readonly toast = inject(Toast);
  protected readonly departments = toSignal(inject(ReferenceData).departments());
  protected readonly types = signal<RequestType[]>([]);
  protected readonly draft = signal<{ code: string; form: RequestTypeForm } | null>(null);
  protected readonly isNew = signal(false);
  protected readonly columns = ['label', 'department', 'attachment', 'active'];

  constructor() {
    this.load();
  }

  protected edit(t: RequestType | null): void {
    this.isNew.set(!t);
    this.draft.set({
      code: t?.code ?? '',
      form: {
        label: t?.label ?? '',
        description: t?.description ?? '',
        handlingDepartment: t?.handlingDepartment ?? null,
        requiresAttachment: t?.requiresAttachment ?? false,
        active: t?.active ?? true,
        sortOrder: t?.sortOrder ?? (this.types().length + 1) * 10,
      },
    });
  }

  protected valid(code: string, f: RequestTypeForm): boolean {
    return CODE.test(code) && !!f.label.trim() && f.sortOrder >= 0 && f.sortOrder <= 10000;
  }

  protected async save(code: string, f: RequestTypeForm): Promise<void> {
    const body = { ...f, label: f.label.trim(), description: f.description?.trim() || null };
    try {
      await firstValueFrom(this.isNew() ? this.api.createType(code, body) : this.api.updateType(code, body));
      this.toast.ok('Type enregistré.');
      this.draft.set(null);
      this.load();
    } catch (e) {
      this.toast.error(e);
    }
  }

  private load(): void {
    this.api.types(true).subscribe({ next: (t) => this.types.set(t), error: (e) => this.toast.error(e) });
  }
}
