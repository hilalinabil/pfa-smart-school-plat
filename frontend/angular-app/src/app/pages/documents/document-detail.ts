import { DatePipe } from '@angular/common';
import { Component, computed, inject, input, signal } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { FormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { MatTableModule } from '@angular/material/table';
import { Router, RouterLink } from '@angular/router';
import { firstValueFrom } from 'rxjs';

import { DocumentsApi, saveFile } from '../../core/api';
import { AuthService } from '../../core/auth/auth.service';
import { INDEXING_STATUS, VISIBILITY, fileSize } from '../../core/labels';
import { Doc, DocumentVersion, Visibility } from '../../core/models';
import { ReferenceData } from '../../core/reference-data';
import { Toast } from '../../core/toast.service';
import { Dialogs } from '../../shared/dialogs';
import { Chip } from '../../shared/status-chip';
import { DOCUMENT_ACCEPT } from './upload-dialog';

@Component({
  selector: 'app-document-detail',
  imports: [DatePipe, FormsModule, RouterLink, MatButtonModule, MatFormFieldModule, MatIconModule, MatInputModule, MatSelectModule, MatTableModule, Chip],
  templateUrl: './document-detail.html',
  styles: `
    dl { display: grid; grid-template-columns: max-content 1fr; gap: 8px 16px; margin: 0; }
    dt { color: var(--mat-sys-on-surface-variant); } dd { margin: 0; }
    h2 { font: var(--mat-sys-title-medium); margin: 0 0 12px; }
    .stack mat-form-field { width: 100%; }
  `,
})
export class DocumentDetailPage {
  protected readonly auth = inject(AuthService);
  private readonly api = inject(DocumentsApi);
  private readonly toast = inject(Toast);
  private readonly dialogs = inject(Dialogs);
  private readonly router = inject(Router);
  private readonly reference = inject(ReferenceData);
  readonly id = input.required<string>();

  protected readonly visibility = VISIBILITY;
  protected readonly indexing = INDEXING_STATUS;
  protected readonly accept = DOCUMENT_ACCEPT;
  protected readonly categories = toSignal(this.reference.categories());
  protected readonly departments = toSignal(this.reference.departments());
  protected readonly doc = signal<Doc | null>(null);
  protected readonly versions = signal<DocumentVersion[]>([]);
  protected readonly editing = signal(false);
  protected readonly notFound = signal(false);
  protected edit = { title: '', description: '', categoryCode: '' };
  protected access: { visibility: Visibility; departmentCode: string } = { visibility: 'PUBLIC', departmentCode: '' };
  protected readonly versionColumns = ['number', 'filename', 'size', 'uploaded', 'download'];
  protected readonly tone = computed(() => {
    const s = this.doc()?.indexingStatus;
    return s === 'INDEXED' ? 'ok' : s === 'FAILED' ? 'bad' : 'warn';
  });

  ngOnInit(): void {
    this.load();
  }

  protected size(n: number): string {
    return fileSize(n);
  }

  protected load(): void {
    this.api.get(this.id()).subscribe({
      next: (d) => this.set(d),
      error: () => this.notFound.set(true),
    });
    this.api.versions(this.id()).subscribe({ next: (v) => this.versions.set(v), error: () => undefined });
  }

  protected startEdit(): void {
    const d = this.doc();
    if (d) {
      this.edit = { title: d.title, description: d.description ?? '', categoryCode: d.category.code };
      this.editing.set(true);
    }
  }

  protected async saveEdit(): Promise<void> {
    try {
      this.set(
        await firstValueFrom(
          this.api.update(this.id(), {
            title: this.edit.title.trim(),
            description: this.edit.description.trim() || null,
            categoryCode: this.edit.categoryCode,
          }),
        ),
      );
      this.editing.set(false);
      this.toast.ok('Document mis à jour.');
    } catch (e) {
      this.toast.error(e);
    }
  }

  protected async saveAccess(): Promise<void> {
    try {
      this.set(
        await firstValueFrom(
          this.api.changeAccess(this.id(), {
            visibility: this.access.visibility,
            departmentCode: this.access.departmentCode || null,
          }),
        ),
      );
      this.toast.ok('Accès mis à jour.');
    } catch (e) {
      this.toast.error(e);
    }
  }

  protected async newVersion(input: HTMLInputElement): Promise<void> {
    const file = input.files?.[0];
    input.value = '';
    if (!file) {
      return;
    }
    try {
      this.set(await firstValueFrom(this.api.newVersion(this.id(), file)));
      this.api.versions(this.id()).subscribe((v) => this.versions.set(v));
      this.toast.ok('Nouvelle version envoyée. Indexation en cours.');
    } catch (e) {
      this.toast.error(e);
    }
  }

  protected async reindex(): Promise<void> {
    try {
      this.set(await firstValueFrom(this.api.reindex(this.id())));
      this.toast.ok('Indexation relancée.');
    } catch (e) {
      this.toast.error(e);
    }
  }

  protected download(version?: number): void {
    this.api.download(this.id(), version).subscribe({ next: saveFile, error: (e) => this.toast.error(e) });
  }

  protected remove(): void {
    const d = this.doc();
    if (!d) {
      return;
    }
    this.dialogs
      .confirm({
        title: 'Supprimer le document',
        message: `« ${d.title} » ne sera plus visible ni utilisé par l'assistant.`,
        confirm: 'Supprimer',
        danger: true,
      })
      .subscribe(async (ok) => {
        if (!ok) {
          return;
        }
        try {
          await firstValueFrom(this.api.delete(d.id));
          this.toast.ok('Document supprimé.');
          await this.router.navigate(['/documents']);
        } catch (e) {
          this.toast.error(e);
        }
      });
  }

  private set(d: Doc): void {
    this.doc.set(d);
    this.access = { visibility: d.visibility, departmentCode: d.departmentCode ?? '' };
  }
}
