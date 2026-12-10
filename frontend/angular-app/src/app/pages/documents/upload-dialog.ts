import { Component, inject, signal } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { NonNullableFormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSelectModule } from '@angular/material/select';
import { firstValueFrom } from 'rxjs';

import { DocumentsApi } from '../../core/api';
import { errorMessage } from '../../core/errors';
import { Doc, Visibility } from '../../core/models';
import { ReferenceData } from '../../core/reference-data';
import { FilePicker } from '../../shared/file-picker';

export const DOCUMENT_ACCEPT = '.pdf,.docx,.txt,application/pdf,text/plain';

@Component({
  selector: 'app-upload-dialog',
  imports: [ReactiveFormsModule, MatDialogModule, MatButtonModule, MatFormFieldModule, MatInputModule, MatSelectModule, MatProgressBarModule, FilePicker],
  template: `
    <h2 mat-dialog-title>Ajouter un document</h2>
    <mat-dialog-content>
      <form [formGroup]="form" class="stack">
        <app-file-picker [(files)]="files" [accept]="accept" hint="PDF, DOCX ou texte" />
        <mat-form-field><mat-label>Titre</mat-label><input matInput formControlName="title" maxlength="200" required /></mat-form-field>
        <mat-form-field><mat-label>Description</mat-label><textarea matInput formControlName="description" rows="2"></textarea></mat-form-field>
        <mat-form-field>
          <mat-label>Catégorie</mat-label>
          <mat-select formControlName="categoryCode" required>
            @for (c of categories() ?? []; track c.code) { <mat-option [value]="c.code">{{ c.name }}</mat-option> }
          </mat-select>
        </mat-form-field>
        <div class="row">
          <mat-form-field>
            <mat-label>Visibilité</mat-label>
            <mat-select formControlName="visibility">
              <mat-option value="PUBLIC">Public (tous les utilisateurs)</mat-option>
              <mat-option value="RESTRICTED">Restreint (personnel)</mat-option>
            </mat-select>
          </mat-form-field>
          <mat-form-field>
            <mat-label>Département</mat-label>
            <mat-select formControlName="departmentCode">
              <mat-option [value]="''">Aucun</mat-option>
              @for (d of departments() ?? []; track d.code) { <mat-option [value]="d.code">{{ d.name }}</mat-option> }
            </mat-select>
          </mat-form-field>
        </div>
        @if (error()) { <div class="chip bad">{{ error() }}</div> }
        @if (busy()) { <mat-progress-bar mode="indeterminate" /> }
      </form>
    </mat-dialog-content>
    <mat-dialog-actions align="end">
      <button mat-button mat-dialog-close>Annuler</button>
      <button mat-flat-button (click)="submit()" [disabled]="form.invalid || !files().length || busy()">Envoyer</button>
    </mat-dialog-actions>
  `,
  styles: `.stack { min-width: min(520px, 80vw); padding-top: 8px; }`,
})
export class UploadDialog {
  private readonly api = inject(DocumentsApi);
  private readonly ref = inject(MatDialogRef<UploadDialog, Doc>);
  private readonly reference = inject(ReferenceData);

  protected readonly accept = DOCUMENT_ACCEPT;
  protected readonly categories = toSignal(this.reference.categories());
  protected readonly departments = toSignal(this.reference.departments());
  protected readonly files = signal<File[]>([]);
  protected readonly busy = signal(false);
  protected readonly error = signal('');
  protected readonly form = inject(NonNullableFormBuilder).group({
    title: ['', [Validators.required, Validators.maxLength(200)]],
    description: [''],
    categoryCode: ['', Validators.required],
    visibility: ['PUBLIC' as Visibility],
    departmentCode: [''],
  });

  protected async submit(): Promise<void> {
    const file = this.files()[0];
    if (!file || this.form.invalid) {
      return;
    }
    this.busy.set(true);
    this.error.set('');
    const v = this.form.getRawValue();
    try {
      const doc = await firstValueFrom(
        this.api.upload({ file, ...v, title: v.title.trim(), departmentCode: v.departmentCode || null }),
      );
      this.ref.close(doc);
    } catch (e) {
      this.error.set(errorMessage(e));
    } finally {
      this.busy.set(false);
    }
  }
}
