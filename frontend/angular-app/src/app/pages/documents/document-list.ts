import { DatePipe } from '@angular/common';
import { Component, inject, signal } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { FormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatDialog } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatPaginatorModule, PageEvent } from '@angular/material/paginator';
import { MatSelectModule } from '@angular/material/select';
import { MatTableModule } from '@angular/material/table';
import { Router } from '@angular/router';
import { Subject, debounceTime } from 'rxjs';

import { DocumentQuery, DocumentsApi } from '../../core/api';
import { AuthService } from '../../core/auth/auth.service';
import { INDEXING_STATUS, VISIBILITY } from '../../core/labels';
import { Doc, Page } from '../../core/models';
import { ReferenceData } from '../../core/reference-data';
import { Toast } from '../../core/toast.service';
import { Chip } from '../../shared/status-chip';
import { UploadDialog } from './upload-dialog';

@Component({
  selector: 'app-document-list',
  imports: [DatePipe, FormsModule, MatButtonModule, MatFormFieldModule, MatIconModule, MatInputModule, MatPaginatorModule, MatSelectModule, MatTableModule, Chip],
  templateUrl: './document-list.html',
})
export class DocumentListPage {
  protected readonly auth = inject(AuthService);
  private readonly api = inject(DocumentsApi);
  private readonly dialog = inject(MatDialog);
  private readonly router = inject(Router);
  private readonly toast = inject(Toast);
  private readonly reference = inject(ReferenceData);

  protected readonly categories = toSignal(this.reference.categories());
  protected readonly page = signal<Page<Doc> | null>(null);
  protected readonly columns = ['title', 'category', 'visibility', 'status', 'updated'];
  protected query: DocumentQuery = { q: '', category: '', visibility: '', page: 0, size: 20 };
  private readonly typing = new Subject<void>();

  constructor() {
    this.typing.pipe(debounceTime(300)).subscribe(() => this.search());
    this.load();
  }

  protected searchSoon(): void {
    this.typing.next();
  }

  protected search(): void {
    this.query.page = 0;
    this.load();
  }

  protected paginate(e: PageEvent): void {
    this.query.page = e.pageIndex;
    this.query.size = e.pageSize;
    this.load();
  }

  protected open(d: Doc): void {
    void this.router.navigate(['/documents', d.id]);
  }

  protected upload(): void {
    this.dialog
      .open(UploadDialog, { width: '640px' })
      .afterClosed()
      .subscribe((doc?: Doc) => {
        if (doc) {
          this.toast.ok('Document envoyé. Vous serez prévenu quand il sera prêt pour l’assistant.');
          this.open(doc);
        }
      });
  }

  protected visibilityLabel(d: Doc): string {
    return VISIBILITY[d.visibility];
  }

  protected indexingLabel(d: Doc): string {
    return INDEXING_STATUS[d.indexingStatus];
  }

  protected tone(d: Doc): 'ok' | 'warn' | 'bad' {
    return d.indexingStatus === 'INDEXED' ? 'ok' : d.indexingStatus === 'FAILED' ? 'bad' : 'warn';
  }

  private load(): void {
    this.api.search(this.query).subscribe({ next: (p) => this.page.set(p), error: (e) => this.toast.error(e) });
  }
}
