import { Component, Injectable, inject } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MAT_DIALOG_DATA, MatDialog, MatDialogModule } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { Observable } from 'rxjs';

export interface ConfirmData {
  title: string;
  message: string;
  confirm?: string;
  danger?: boolean;
}

@Component({
  selector: 'app-confirm-dialog',
  imports: [MatDialogModule, MatButtonModule],
  template: `
    <h2 mat-dialog-title>{{ data.title }}</h2>
    <mat-dialog-content><p class="pre">{{ data.message }}</p></mat-dialog-content>
    <mat-dialog-actions align="end">
      <button mat-button mat-dialog-close>Annuler</button>
      <button mat-flat-button [class.danger]="data.danger" [mat-dialog-close]="true">{{ data.confirm ?? 'Confirmer' }}</button>
    </mat-dialog-actions>
  `,
  styles: `.danger { --mat-button-filled-container-color: var(--mat-sys-error); }`,
})
export class ConfirmDialog {
  protected readonly data = inject<ConfirmData>(MAT_DIALOG_DATA);
}

export interface PromptData {
  title: string;
  label: string;
  hint?: string;
  value?: string;
  required?: boolean;
  multiline?: boolean;
  confirm?: string;
  maxLength?: number;
}

@Component({
  selector: 'app-prompt-dialog',
  imports: [MatDialogModule, MatButtonModule, MatFormFieldModule, MatInputModule, FormsModule],
  template: `
    <h2 mat-dialog-title>{{ data.title }}</h2>
    <mat-dialog-content>
      <mat-form-field class="full">
        <mat-label>{{ data.label }}</mat-label>
        @if (data.multiline) {
          <textarea matInput [(ngModel)]="value" rows="4" [attr.maxlength]="data.maxLength ?? 2000" cdkFocusInitial></textarea>
        } @else {
          <input matInput [(ngModel)]="value" [attr.maxlength]="data.maxLength ?? 200" cdkFocusInitial />
        }
        @if (data.hint) { <mat-hint>{{ data.hint }}</mat-hint> }
      </mat-form-field>
    </mat-dialog-content>
    <mat-dialog-actions align="end">
      <button mat-button mat-dialog-close>Annuler</button>
      <button mat-flat-button [disabled]="data.required && !value.trim()" [mat-dialog-close]="value.trim()">
        {{ data.confirm ?? 'Valider' }}
      </button>
    </mat-dialog-actions>
  `,
  styles: `mat-form-field { min-width: min(420px, 80vw); margin-top: 8px; }`,
})
export class PromptDialog {
  protected readonly data = inject<PromptData>(MAT_DIALOG_DATA);
  protected value = this.data.value ?? '';
}

@Injectable({ providedIn: 'root' })
export class Dialogs {
  private readonly dialog = inject(MatDialog);

  confirm(data: ConfirmData): Observable<boolean | undefined> {
    return this.dialog.open<ConfirmDialog, ConfirmData, boolean>(ConfirmDialog, { data }).afterClosed();
  }

  /** The text typed, or undefined if cancelled. */
  prompt(data: PromptData): Observable<string | undefined> {
    return this.dialog.open<PromptDialog, PromptData, string>(PromptDialog, { data }).afterClosed();
  }
}
