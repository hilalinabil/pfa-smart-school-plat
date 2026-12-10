import { Component, inject, signal } from '@angular/core';
import { NonNullableFormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { RouterLink } from '@angular/router';
import { firstValueFrom } from 'rxjs';

import { IdentityApi } from '../../core/api';
import { errorMessage } from '../../core/errors';

@Component({
  selector: 'app-forgot-password',
  imports: [ReactiveFormsModule, RouterLink, MatFormFieldModule, MatInputModule, MatButtonModule, MatIconModule],
  template: `
    <div class="box">
      <div class="logo"><mat-icon>school</mat-icon>Plateforme universitaire</div>
      <h1>Mot de passe oublié</h1>
      @if (sent()) {
        <div class="message">
          Si un compte existe pour cette adresse, un e-mail avec un lien de réinitialisation vient d'être envoyé.
          Le lien est valable 30 minutes.
        </div>
        <div class="actions"><span></span><a mat-flat-button routerLink="/login">Retour à la connexion</a></div>
      } @else {
        <form [formGroup]="form" (ngSubmit)="submit()">
          <p class="muted">Indiquez votre adresse e-mail : nous vous enverrons un lien pour choisir un nouveau mot de passe.</p>
          <mat-form-field>
            <mat-label>Adresse e-mail</mat-label>
            <input matInput type="email" formControlName="email" autocomplete="username" required />
          </mat-form-field>
          @if (error()) { <div class="message error" role="alert">{{ error() }}</div> }
          <div class="actions">
            <a routerLink="/login">Retour</a>
            <button mat-flat-button type="submit" [disabled]="form.invalid || busy()">Envoyer le lien</button>
          </div>
        </form>
      }
    </div>
  `,
  styleUrl: './auth-layout.scss',
})
export class ForgotPasswordPage {
  private readonly api = inject(IdentityApi);
  protected readonly form = inject(NonNullableFormBuilder).group({ email: ['', [Validators.required, Validators.email]] });
  protected readonly busy = signal(false);
  protected readonly sent = signal(false);
  protected readonly error = signal('');

  protected async submit(): Promise<void> {
    this.busy.set(true);
    this.error.set('');
    try {
      await firstValueFrom(this.api.requestPasswordReset(this.form.getRawValue().email.trim()));
      this.sent.set(true);
    } catch (err) {
      this.error.set(errorMessage(err));
    } finally {
      this.busy.set(false);
    }
  }
}
