import { DatePipe } from '@angular/common';
import { Component, inject, input, signal } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { FormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatSelectModule } from '@angular/material/select';
import { RouterLink } from '@angular/router';
import { Observable, firstValueFrom } from 'rxjs';

import { IdentityApi, UsersApi } from '../../core/api';
import { AuthService } from '../../core/auth/auth.service';
import { ACCOUNT_STATUS, USER_TYPE } from '../../core/labels';
import { Account, User, UserForm } from '../../core/models';
import { ReferenceData } from '../../core/reference-data';
import { Toast } from '../../core/toast.service';
import { Dialogs } from '../../shared/dialogs';
import { Chip } from '../../shared/status-chip';
import { UserFormFields, cleanUserForm, userFormValid } from './user-form';

@Component({
  selector: 'app-user-detail',
  imports: [DatePipe, FormsModule, RouterLink, MatButtonModule, MatFormFieldModule, MatIconModule, MatSelectModule, Chip, UserFormFields],
  templateUrl: './user-detail.html',
  styles: `
    h2 { font: var(--mat-sys-title-medium); margin: 0 0 12px; }
    dl { display: grid; grid-template-columns: max-content 1fr; gap: 8px 16px; margin: 0 0 12px; }
    dt { color: var(--mat-sys-on-surface-variant); } dd { margin: 0; }
    .assignment { display: flex; align-items: center; gap: 8px; padding: 6px 0; border-top: 1px solid var(--mat-sys-outline-variant); }
    .grow { flex: 1; }
  `,
})
export class UserDetailPage {
  protected readonly auth = inject(AuthService);
  private readonly users = inject(UsersApi);
  private readonly identity = inject(IdentityApi);
  private readonly toast = inject(Toast);
  private readonly dialogs = inject(Dialogs);
  readonly id = input.required<string>();

  protected readonly userTypes = USER_TYPE;
  protected readonly accountStatus = ACCOUNT_STATUS;
  protected readonly departments = toSignal(inject(ReferenceData).departments());
  protected readonly roles = toSignal(this.identity.roles(), { initialValue: [] });
  protected readonly user = signal<User | null>(null);
  protected readonly account = signal<Account | null>(null);
  protected readonly editing = signal(false);
  protected readonly notFound = signal(false);
  protected form!: UserForm;
  protected newRole = '';
  protected newScope = '';

  ngOnInit(): void {
    this.users.get(this.id()).subscribe({ next: (u) => this.user.set(u), error: () => this.notFound.set(true) });
    this.loadAccount();
  }

  protected loadAccount(): void {
    if (this.auth.hasAny('account:manage', 'role:assign')) {
      this.identity.account(this.id()).subscribe({ next: (a) => this.account.set(a), error: () => undefined });
    }
  }

  protected startEdit(): void {
    const u = this.user();
    if (!u) {
      return;
    }
    this.form = {
      firstName: u.firstName,
      lastName: u.lastName,
      userType: u.userType,
      departmentCode: u.department?.code ?? '',
      programmeCode: u.programme?.code ?? '',
      staffUnit: u.staffUnit ?? '',
      studentNumber: u.studentNumber ?? '',
      phone: u.phone ?? '',
    };
    this.editing.set(true);
  }

  protected valid(): boolean {
    return userFormValid(this.form);
  }

  protected async save(): Promise<void> {
    try {
      this.user.set(await firstValueFrom(this.users.update(this.id(), cleanUserForm(this.form))));
      this.editing.set(false);
      this.toast.ok('Profil enregistré.');
    } catch (e) {
      this.toast.error(e);
    }
  }

  protected async assign(): Promise<void> {
    await this.act(this.identity.assignRole(this.id(), this.newRole, this.newScope || null), 'Rôle attribué.');
    this.newRole = '';
    this.newScope = '';
  }

  protected revoke(assignmentId: string, name: string): void {
    this.dialogs
      .confirm({ title: 'Retirer le rôle', message: `Retirer le rôle « ${name} » ? L'utilisateur perd ces droits au prochain renouvellement de sa session.`, confirm: 'Retirer', danger: true })
      .subscribe((ok) => ok && void this.act(this.identity.revokeRole(this.id(), assignmentId), 'Rôle retiré.'));
  }

  protected deactivate(): void {
    this.dialogs
      .confirm({ title: 'Désactiver le compte', message: 'Le compte ne pourra plus se connecter et ses sessions sont fermées.', confirm: 'Désactiver', danger: true })
      .subscribe((ok) => ok && void this.act(this.identity.deactivate(this.id()), 'Compte désactivé.'));
  }

  protected reactivate(): void {
    void this.act(this.identity.reactivate(this.id()), 'Compte réactivé.');
  }

  protected resendActivation(): void {
    void this.act(this.identity.newActivationLink(this.id()), "Nouveau lien d'activation envoyé.");
  }

  protected scopeLabel(scope: { department?: string } | null): string {
    return scope?.department ? `département ${scope.department}` : 'toute l’université';
  }

  private async act(call: Observable<unknown>, done: string): Promise<void> {
    try {
      await firstValueFrom(call);
      this.toast.ok(done);
    } catch (e) {
      this.toast.error(e);
    }
    this.loadAccount();
    this.users.get(this.id()).subscribe({ next: (u) => this.user.set(u), error: () => undefined });
  }
}
