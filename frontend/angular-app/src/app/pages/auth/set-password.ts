import { Component, computed, inject, input, signal } from '@angular/core';
import { AbstractControl, NonNullableFormBuilder, ReactiveFormsModule, ValidationErrors, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { RouterLink } from '@angular/router';
import { firstValueFrom } from 'rxjs';

import { IdentityApi } from '../../core/api';
import { AuthService } from '../../core/auth/auth.service';
import { errorMessage } from '../../core/errors';

export const PASSWORD_MIN = 10;
export const PASSWORD_MAX = 128;

export function sameAs(other: string, self: string) {
  return (group: AbstractControl): ValidationErrors | null =>
    group.get(other)?.value === group.get(self)?.value ? null : { mismatch: true };
}

/** The link in the activation email (?token=) and in the reset email: choose a password. */
@Component({
  selector: 'app-set-password',
  imports: [ReactiveFormsModule, RouterLink, MatFormFieldModule, MatInputModule, MatButtonModule, MatIconModule, MatProgressBarModule],
  template: `
    <div class="box">
      <div class="logo"><mat-icon>school</mat-icon>Plateforme universitaire</div>
      <h1>{{ activating() ? 'Activer mon compte' : 'Nouveau mot de passe' }}</h1>
      @if (done()) {
        <div class="message">
          {{ activating() ? 'Votre compte est activé.' : 'Votre mot de passe a été changé. Toutes vos sessions ont été fermées.' }}
        </div>
        <div class="actions"><span></span><a mat-flat-button routerLink="/login">Se connecter</a></div>
      } @else if (!token()) {
        <div class="message error">Ce lien est incomplet. Ouvrez le lien reçu par e-mail.</div>
      } @else {
        <p class="muted">Choisissez un mot de passe d'au moins {{ min }} caractères.</p>
        <form [formGroup]="form" (ngSubmit)="submit()">
          <mat-form-field>
            <mat-label>Mot de passe</mat-label>
            <input matInput type="password" formControlName="password" autocomplete="new-password" required />
            <mat-hint>{{ form.controls.password.value.length }} / {{ min }} minimum</mat-hint>
          </mat-form-field>
          <mat-form-field>
            <mat-label>Confirmer le mot de passe</mat-label>
            <input matInput type="password" formControlName="confirm" autocomplete="new-password" required />
            @if (form.hasError('mismatch') && form.controls.confirm.dirty) {
              <mat-hint class="mat-error">Les deux mots de passe sont différents.</mat-hint>
            }
          </mat-form-field>
          @if (error()) { <div class="message error" role="alert">{{ error() }}</div> }
          @if (busy()) { <mat-progress-bar mode="indeterminate" /> }
          <div class="actions">
            <a routerLink="/login">Retour</a>
            <button mat-flat-button type="submit" [disabled]="form.invalid || busy()">Valider</button>
          </div>
        </form>
      }
    </div>
  `,
  styleUrl: './auth-layout.scss',
})
export class SetPasswordPage {
  private readonly api = inject(IdentityApi);
  private readonly auth = inject(AuthService);
  readonly token = input<string>();
  readonly mode = input<'activate' | 'reset'>('activate');

  protected readonly min = PASSWORD_MIN;
  protected readonly activating = computed(() => this.mode() === 'activate');
  protected readonly form = inject(NonNullableFormBuilder).group(
    {
      password: ['', [Validators.required, Validators.minLength(PASSWORD_MIN), Validators.maxLength(PASSWORD_MAX)]],
      confirm: ['', Validators.required],
    },
    { validators: sameAs('password', 'confirm') },
  );
  protected readonly busy = signal(false);
  protected readonly error = signal('');
  protected readonly done = signal(false);

  protected async submit(): Promise<void> {
    const token = this.token();
    if (this.form.invalid || !token) {
      return;
    }
    this.busy.set(true);
    this.error.set('');
    const password = this.form.getRawValue().password;
    try {
      await firstValueFrom(
        this.activating() ? this.api.activate(token, password) : this.api.confirmPasswordReset(token, password),
      );
      this.auth.clear();
      this.done.set(true);
    } catch (err) {
      this.error.set(errorMessage(err, 'Ce lien est invalide ou a expiré. Demandez-en un nouveau.'));
    } finally {
      this.busy.set(false);
    }
  }
}
