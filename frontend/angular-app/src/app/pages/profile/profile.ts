import { DatePipe } from '@angular/common';
import { Component, inject, signal } from '@angular/core';
import { FormControl, NonNullableFormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { firstValueFrom } from 'rxjs';

import { IdentityApi, UsersApi } from '../../core/api';
import { AuthService } from '../../core/auth/auth.service';
import { USER_TYPE } from '../../core/labels';
import { User } from '../../core/models';
import { Toast } from '../../core/toast.service';
import { PASSWORD_MAX, PASSWORD_MIN, sameAs } from '../auth/set-password';

const PHONE = /^\+?[0-9 ().-]{6,30}$/;

@Component({
  selector: 'app-profile',
  imports: [ReactiveFormsModule, DatePipe, MatFormFieldModule, MatInputModule, MatButtonModule],
  templateUrl: './profile.html',
  styles: `
    dl { display: grid; grid-template-columns: max-content 1fr; gap: 8px 16px; margin: 0; }
    dt { color: var(--mat-sys-on-surface-variant); }
    dd { margin: 0; }
    h2 { font: var(--mat-sys-title-medium); margin: 0 0 12px; }
    form { display: flex; flex-direction: column; gap: 12px; max-width: 420px; }
  `,
})
export class ProfilePage {
  protected readonly auth = inject(AuthService);
  private readonly users = inject(UsersApi);
  private readonly identity = inject(IdentityApi);
  private readonly toast = inject(Toast);

  protected readonly userTypes = USER_TYPE;
  protected readonly user = signal<User | null>(null);
  protected readonly phone = new FormControl('', { nonNullable: true, validators: Validators.pattern(PHONE) });
  protected readonly passwords = inject(NonNullableFormBuilder).group(
    {
      currentPassword: ['', Validators.required],
      newPassword: ['', [Validators.required, Validators.minLength(PASSWORD_MIN), Validators.maxLength(PASSWORD_MAX)]],
      confirm: ['', Validators.required],
    },
    { validators: sameAs('newPassword', 'confirm') },
  );
  protected readonly min = PASSWORD_MIN;
  protected readonly busy = signal(false);

  constructor() {
    if (this.auth.has('user:read:own')) {
      this.users.me().subscribe({
        next: (u) => {
          this.user.set(u);
          this.phone.setValue(u.phone ?? '');
        },
        error: (e) => this.toast.error(e),
      });
    }
  }

  protected async savePhone(): Promise<void> {
    try {
      const u = await firstValueFrom(this.users.updateMyPhone(this.phone.value.trim() || null));
      this.user.set(u);
      this.phone.markAsPristine();
      this.toast.ok('Téléphone enregistré.');
    } catch (e) {
      this.toast.error(e);
    }
  }

  protected async changePassword(): Promise<void> {
    if (this.passwords.invalid) {
      return;
    }
    this.busy.set(true);
    const { currentPassword, newPassword } = this.passwords.getRawValue();
    try {
      await firstValueFrom(this.identity.changePassword(currentPassword, newPassword));
      this.toast.ok('Mot de passe changé. Reconnectez-vous avec le nouveau mot de passe.');
      // Changing the password signs out every session, this one included.
      this.auth.clear();
      await this.auth.logout();
    } catch (e) {
      this.toast.error(e);
    } finally {
      this.busy.set(false);
    }
  }
}
