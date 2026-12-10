import { Component, inject, signal } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { FormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatDialog, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatPaginatorModule, PageEvent } from '@angular/material/paginator';
import { MatSelectModule } from '@angular/material/select';
import { MatTableModule } from '@angular/material/table';
import { Router } from '@angular/router';
import { Subject, debounceTime, firstValueFrom } from 'rxjs';

import { IdentityApi, UsersApi } from '../../core/api';
import { AuthService } from '../../core/auth/auth.service';
import { errorMessage } from '../../core/errors';
import { USER_TYPE } from '../../core/labels';
import { Page, User, UserForm, UserType } from '../../core/models';
import { ReferenceData } from '../../core/reference-data';
import { Toast } from '../../core/toast.service';
import { Chip } from '../../shared/status-chip';
import { UserFormFields, cleanUserForm, emptyUserForm, userFormValid } from './user-form';

@Component({
  selector: 'app-new-user-dialog',
  imports: [FormsModule, MatDialogModule, MatButtonModule, MatFormFieldModule, MatInputModule, MatSelectModule, UserFormFields],
  template: `
    <h2 mat-dialog-title>Nouvel utilisateur</h2>
    <mat-dialog-content>
      <div class="stack">
        <mat-form-field><mat-label>E-mail</mat-label><input matInput type="email" [(ngModel)]="email" maxlength="254" required /></mat-form-field>
        <app-user-form [(value)]="form" />
        <div class="row">
          <mat-form-field class="grow">
            <mat-label>Rôle initial</mat-label>
            <mat-select [(ngModel)]="roleId">
              <mat-option [value]="''">Aucun</mat-option>
              @for (r of roles(); track r.id) { <mat-option [value]="r.id">{{ r.name }}</mat-option> }
            </mat-select>
          </mat-form-field>
          <mat-form-field>
            <mat-label>Limité au département</mat-label>
            <mat-select [(ngModel)]="scope" [disabled]="!roleId">
              <mat-option [value]="''">Non</mat-option>
              @for (d of departments() ?? []; track d.code) { <mat-option [value]="d.code">{{ d.name }}</mat-option> }
            </mat-select>
          </mat-form-field>
        </div>
        <p class="muted small">Un e-mail d'activation sera envoyé à l'utilisateur (lien valable 72 h).</p>
        @if (error()) { <div class="chip bad">{{ error() }}</div> }
      </div>
    </mat-dialog-content>
    <mat-dialog-actions align="end">
      <button mat-button mat-dialog-close>Annuler</button>
      <button mat-flat-button (click)="save()" [disabled]="!valid() || busy()">Créer</button>
    </mat-dialog-actions>
  `,
  styles: `.stack { min-width: min(640px, 85vw); padding-top: 8px; } .grow { flex: 1; }`,
})
export class NewUserDialog {
  private readonly api = inject(UsersApi);
  private readonly ref = inject(MatDialogRef<NewUserDialog, User>);
  protected readonly roles = toSignal(inject(IdentityApi).roles(), { initialValue: [] });
  protected readonly departments = toSignal(inject(ReferenceData).departments());
  protected email = '';
  protected form: UserForm = emptyUserForm();
  protected roleId = '';
  protected scope = '';
  protected readonly busy = signal(false);
  protected readonly error = signal('');

  protected valid(): boolean {
    return /^\S+@\S+\.\S+$/.test(this.email.trim()) && userFormValid(this.form);
  }

  protected async save(): Promise<void> {
    this.busy.set(true);
    this.error.set('');
    try {
      const user = await firstValueFrom(
        this.api.create({
          ...cleanUserForm(this.form),
          email: this.email.trim(),
          initialRoles: this.roleId ? [{ roleId: this.roleId, departmentScope: this.scope || null }] : [],
        }),
      );
      this.ref.close(user);
    } catch (e) {
      this.error.set(errorMessage(e));
    } finally {
      this.busy.set(false);
    }
  }
}

@Component({
  selector: 'app-users',
  imports: [FormsModule, MatButtonModule, MatFormFieldModule, MatIconModule, MatInputModule, MatPaginatorModule, MatSelectModule, MatTableModule, Chip],
  template: `
    <div class="page">
      <div class="page-header">
        <h1>Utilisateurs</h1>
        @if (auth.has('user:create')) { <button mat-flat-button (click)="create()"><mat-icon>person_add</mat-icon>Nouvel utilisateur</button> }
      </div>
      <div class="filters">
        <mat-form-field>
          <mat-label>Rechercher</mat-label>
          <input matInput [(ngModel)]="q" (ngModelChange)="typing.next()" placeholder="Nom, e-mail" />
          <mat-icon matSuffix>search</mat-icon>
        </mat-form-field>
        <mat-form-field>
          <mat-label>Profil</mat-label>
          <mat-select [(ngModel)]="type" (selectionChange)="search()">
            <mat-option value="">Tous</mat-option>
            @for (t of types; track t[0]) { <mat-option [value]="t[0]">{{ t[1] }}</mat-option> }
          </mat-select>
        </mat-form-field>
        <mat-form-field>
          <mat-label>Département</mat-label>
          <mat-select [(ngModel)]="department" (selectionChange)="search()">
            <mat-option value="">Tous</mat-option>
            @for (d of departments() ?? []; track d.code) { <mat-option [value]="d.code">{{ d.name }}</mat-option> }
          </mat-select>
        </mat-form-field>
      </div>
      <div class="card" style="padding:0">
        <table mat-table [dataSource]="page()?.content ?? []" class="full">
          <ng-container matColumnDef="name">
            <th mat-header-cell *matHeaderCellDef>Nom</th>
            <td mat-cell *matCellDef="let u"><div>{{ u.firstName }} {{ u.lastName }}</div><div class="muted small">{{ u.email }}</div></td>
          </ng-container>
          <ng-container matColumnDef="type">
            <th mat-header-cell *matHeaderCellDef>Profil</th>
            <td mat-cell *matCellDef="let u">{{ typeLabel(u) }}</td>
          </ng-container>
          <ng-container matColumnDef="department">
            <th mat-header-cell *matHeaderCellDef>Département</th>
            <td mat-cell *matCellDef="let u">{{ u.department?.name ?? '—' }}@if (u.programme) { <div class="muted small">{{ u.programme.name }}</div> }</td>
          </ng-container>
          <ng-container matColumnDef="status">
            <th mat-header-cell *matHeaderCellDef>Compte</th>
            <td mat-cell *matCellDef="let u"><app-chip [tone]="tone(u)">{{ statusLabel(u) }}</app-chip></td>
          </ng-container>
          <tr mat-header-row *matHeaderRowDef="columns"></tr>
          <tr mat-row *matRowDef="let u; columns: columns" class="clickable" (click)="open(u)"></tr>
        </table>
        @if (page() && !page()!.content.length) { <div class="empty">Aucun utilisateur.</div> }
        <mat-paginator [length]="page()?.totalElements ?? 0" [pageIndex]="pageIndex" [pageSize]="pageSize" [pageSizeOptions]="[20, 50, 100]" (page)="paginate($event)" />
      </div>
    </div>
  `,
})
export class UsersPage {
  protected readonly auth = inject(AuthService);
  private readonly api = inject(UsersApi);
  private readonly dialog = inject(MatDialog);
  private readonly router = inject(Router);
  private readonly toast = inject(Toast);

  protected readonly types = Object.entries(USER_TYPE) as [UserType, string][];
  protected readonly departments = toSignal(inject(ReferenceData).departments());
  protected readonly page = signal<Page<User> | null>(null);
  protected readonly columns = ['name', 'type', 'department', 'status'];
  protected readonly typing = new Subject<void>();
  protected q = '';
  protected type = '';
  protected department = '';
  protected pageIndex = 0;
  protected pageSize = 20;

  constructor() {
    this.typing.pipe(debounceTime(300)).subscribe(() => this.search());
    this.load();
  }

  protected typeLabel(u: User): string {
    return USER_TYPE[u.userType];
  }

  protected statusLabel(u: User): string {
    return { ACTIVE: 'Actif', PENDING_ACTIVATION: 'À activer', DEACTIVATED: 'Désactivé' }[u.accountStatus] ?? u.accountStatus;
  }

  protected tone(u: User): 'ok' | 'warn' | 'muted' {
    return u.accountStatus === 'ACTIVE' ? 'ok' : u.accountStatus === 'PENDING_ACTIVATION' ? 'warn' : 'muted';
  }

  protected search(): void {
    this.pageIndex = 0;
    this.load();
  }

  protected paginate(e: PageEvent): void {
    this.pageIndex = e.pageIndex;
    this.pageSize = e.pageSize;
    this.load();
  }

  protected open(u: User): void {
    void this.router.navigate(['/admin/users', u.id]);
  }

  protected create(): void {
    this.dialog
      .open(NewUserDialog, { width: '720px' })
      .afterClosed()
      .subscribe((u?: User) => {
        if (u) {
          this.toast.ok(`${u.firstName} ${u.lastName} créé(e). E-mail d'activation envoyé.`);
          this.open(u);
        }
      });
  }

  private load(): void {
    this.api
      .search({ q: this.q.trim(), type: this.type, department: this.department, page: this.pageIndex, size: this.pageSize })
      .subscribe({ next: (p) => this.page.set(p), error: (e) => this.toast.error(e) });
  }
}
