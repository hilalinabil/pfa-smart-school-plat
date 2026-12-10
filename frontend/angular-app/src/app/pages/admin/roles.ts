import { Component, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { firstValueFrom } from 'rxjs';

import { IdentityApi } from '../../core/api';
import { AuthService } from '../../core/auth/auth.service';
import { Permission, Role } from '../../core/models';
import { Toast } from '../../core/toast.service';
import { Dialogs } from '../../shared/dialogs';

interface Draft {
  id: string | null;
  name: string;
  description: string;
  permissions: Set<string>;
}

@Component({
  selector: 'app-roles',
  imports: [FormsModule, MatButtonModule, MatCheckboxModule, MatFormFieldModule, MatIconModule, MatInputModule],
  template: `
    <div class="page">
      <div class="page-header">
        <h1>Rôles</h1>
        @if (canManage) { <button mat-flat-button (click)="edit(null)"><mat-icon>add</mat-icon>Nouveau rôle</button> }
      </div>
      <div class="layout">
        <section class="card list">
          @for (r of roles(); track r.id) {
            <button type="button" class="role" [class.active]="draft()?.id === r.id" (click)="edit(r)">
              <strong>{{ r.name }}</strong>
              <span class="muted small">{{ r.permissions.length }} permissions</span>
            </button>
          }
        </section>
        @if (draft(); as d) {
          <section class="card">
            <div class="row">
              <mat-form-field class="grow"><mat-label>Nom</mat-label><input matInput [(ngModel)]="d.name" maxlength="100" [disabled]="!canManage" /></mat-form-field>
              <mat-form-field class="grow"><mat-label>Description</mat-label><input matInput [(ngModel)]="d.description" maxlength="500" [disabled]="!canManage" /></mat-form-field>
            </div>
            @for (g of groups(); track g.service) {
              <h3>{{ g.service }}</h3>
              <div class="perms">
                @for (p of g.items; track p.code) {
                  <mat-checkbox [checked]="d.permissions.has(p.code)" (change)="toggle(p.code, $event.checked)" [disabled]="!canManage">
                    <code>{{ p.code }}</code><div class="muted small">{{ p.description }}</div>
                  </mat-checkbox>
                }
              </div>
            }
            @if (canManage) {
              <div class="row actions">
                @if (d.id) { <button mat-stroked-button class="danger" (click)="remove(d)"><mat-icon>delete</mat-icon>Supprimer</button> }
                <span class="spacer"></span>
                <button mat-button (click)="draft.set(null)">Annuler</button>
                <button mat-flat-button (click)="save(d)" [disabled]="!d.name.trim()">Enregistrer</button>
              </div>
              <p class="muted small">Les changements s'appliquent aux utilisateurs au prochain renouvellement de leur session.</p>
            }
          </section>
        } @else {
          <div class="empty">Choisissez un rôle pour voir ses permissions.</div>
        }
      </div>
    </div>
  `,
  styles: `
    .layout { display: grid; grid-template-columns: 280px 1fr; gap: 16px; align-items: start; }
    @media (max-width: 900px) { .layout { grid-template-columns: 1fr; } }
    .list { padding: 8px; display: flex; flex-direction: column; }
    .role { display: flex; flex-direction: column; align-items: flex-start; gap: 2px; padding: 10px 12px; border: 0; border-radius: 8px; background: none; cursor: pointer; font: inherit; color: inherit; text-align: left; }
    .role:hover, .role.active { background: var(--mat-sys-secondary-container); }
    h3 { font: var(--mat-sys-title-small); margin: 16px 0 8px; text-transform: capitalize; }
    .perms { display: grid; grid-template-columns: repeat(auto-fill, minmax(260px, 1fr)); gap: 4px 12px; }
    .grow { flex: 1; }
    .actions { margin-top: 16px; }
    .danger { --mat-button-outlined-label-text-color: var(--mat-sys-error); }
  `,
})
export class RolesPage {
  private readonly api = inject(IdentityApi);
  private readonly toast = inject(Toast);
  private readonly dialogs = inject(Dialogs);
  protected readonly canManage = inject(AuthService).has('role:manage');

  protected readonly roles = signal<Role[]>([]);
  protected readonly permissions = signal<Permission[]>([]);
  protected readonly draft = signal<Draft | null>(null);
  protected readonly groups = computed(() => {
    const by = new Map<string, Permission[]>();
    for (const p of this.permissions()) {
      by.set(p.owningService, [...(by.get(p.owningService) ?? []), p]);
    }
    return [...by.entries()].map(([service, items]) => ({ service, items }));
  });

  constructor() {
    this.load();
    this.api.permissions().subscribe({ next: (p) => this.permissions.set(p), error: (e) => this.toast.error(e) });
  }

  protected edit(r: Role | null): void {
    this.draft.set({ id: r?.id ?? null, name: r?.name ?? '', description: r?.description ?? '', permissions: new Set(r?.permissions ?? []) });
  }

  protected toggle(code: string, on: boolean): void {
    const d = this.draft();
    if (d) {
      if (on) {
        d.permissions.add(code);
      } else {
        d.permissions.delete(code);
      }
    }
  }

  protected async save(d: Draft): Promise<void> {
    const body = { name: d.name.trim(), description: d.description.trim() || null, permissions: [...d.permissions] };
    try {
      const saved = await firstValueFrom(d.id ? this.api.updateRole(d.id, body) : this.api.createRole(body));
      this.toast.ok('Rôle enregistré.');
      this.load();
      this.edit(saved);
    } catch (e) {
      this.toast.error(e);
    }
  }

  protected remove(d: Draft): void {
    if (!d.id) {
      return;
    }
    const id = d.id;
    this.dialogs.confirm({ title: 'Supprimer le rôle', message: `Supprimer « ${d.name} » ?`, confirm: 'Supprimer', danger: true }).subscribe(async (ok) => {
      if (!ok) {
        return;
      }
      try {
        await firstValueFrom(this.api.deleteRole(id));
        this.toast.ok('Rôle supprimé.');
        this.draft.set(null);
        this.load();
      } catch (e) {
        this.toast.error(e);
      }
    });
  }

  private load(): void {
    this.api.roles().subscribe({ next: (r) => this.roles.set(r), error: (e) => this.toast.error(e) });
  }
}
