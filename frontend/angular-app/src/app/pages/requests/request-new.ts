import { Component, computed, inject, signal } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { FormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { Router, RouterLink } from '@angular/router';
import { firstValueFrom } from 'rxjs';

import { RequestsApi } from '../../core/api';
import { errorMessage } from '../../core/errors';
import { RequestType } from '../../core/models';
import { Toast } from '../../core/toast.service';
import { FilePicker } from '../../shared/file-picker';

export const ATTACHMENT_ACCEPT = '.pdf,.docx,.jpg,.jpeg,.png';
export const MAX_FILE_BYTES = 10 * 1024 * 1024;

@Component({
  selector: 'app-request-new',
  imports: [FormsModule, RouterLink, MatButtonModule, MatFormFieldModule, MatIconModule, MatInputModule, MatProgressBarModule, FilePicker],
  templateUrl: './request-new.html',
  styleUrl: './request-new.scss',
})
export class RequestNewPage {
  private readonly api = inject(RequestsApi);
  private readonly router = inject(Router);
  private readonly toast = inject(Toast);

  protected readonly accept = ATTACHMENT_ACCEPT;
  protected readonly types = toSignal(this.api.types(), { initialValue: [] as RequestType[] });
  protected readonly type = signal<RequestType | null>(null);
  protected readonly files = signal<File[]>([]);
  protected readonly busy = signal(false);
  protected readonly error = signal('');
  protected subject = '';
  protected description = '';

  protected readonly tooBig = computed(() => this.files().filter((f) => f.size > MAX_FILE_BYTES).map((f) => f.name));
  protected readonly missingFile = computed(() => !!this.type()?.requiresAttachment && this.files().length === 0);

  protected choose(t: RequestType): void {
    this.type.set(t);
    if (!this.subject) {
      this.subject = t.label;
    }
  }

  protected valid(): boolean {
    return !!this.type() && !!this.subject.trim() && !!this.description.trim() && !this.missingFile() && !this.tooBig().length;
  }

  protected async submit(): Promise<void> {
    const t = this.type();
    if (!t || !this.valid()) {
      return;
    }
    this.busy.set(true);
    this.error.set('');
    try {
      const created = await firstValueFrom(this.api.submit(t.code, this.subject.trim(), this.description.trim(), this.files()));
      this.toast.ok(`Demande ${created.summary.reference} enregistrée.`);
      await this.router.navigate(['/requests', created.summary.id]);
    } catch (e) {
      this.error.set(errorMessage(e));
    } finally {
      this.busy.set(false);
    }
  }
}
