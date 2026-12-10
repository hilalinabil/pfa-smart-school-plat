import { DatePipe } from '@angular/common';
import { Component, computed, inject, input, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { MatTooltipModule } from '@angular/material/tooltip';
import { RouterLink } from '@angular/router';
import { Observable, firstValueFrom, of } from 'rxjs';

import { RequestsApi, saveFile } from '../../core/api';
import { AuthService } from '../../core/auth/auth.service';
import { NEEDS_REASON, REQUEST_ACTION, REQUEST_STATUS, fileSize } from '../../core/labels';
import { RequestAttachment, RequestDetail, RequestStatus, StaffMember } from '../../core/models';
import { Toast } from '../../core/toast.service';
import { Dialogs } from '../../shared/dialogs';
import { PersonPipe } from '../../shared/person.pipe';
import { StatusChip } from '../../shared/status-chip';
import { ATTACHMENT_ACCEPT, MAX_FILE_BYTES } from './request-new';

/** Order and look of the status buttons. */
const ACTION_ORDER: RequestStatus[] = ['UNDER_REVIEW', 'NEED_MORE_INFORMATION', 'APPROVED', 'CLOSED', 'REJECTED', 'CANCELLED'];
const DANGER: ReadonlySet<RequestStatus> = new Set<RequestStatus>(['REJECTED', 'CANCELLED']);

@Component({
  selector: 'app-request-detail',
  imports: [DatePipe, FormsModule, RouterLink, MatButtonModule, MatCheckboxModule, MatFormFieldModule, MatIconModule, MatInputModule, MatSelectModule, MatTooltipModule, StatusChip, PersonPipe],
  templateUrl: './request-detail.html',
  styleUrl: './request-detail.scss',
})
export class RequestDetailPage {
  protected readonly auth = inject(AuthService);
  private readonly api = inject(RequestsApi);
  private readonly toast = inject(Toast);
  private readonly dialogs = inject(Dialogs);
  readonly id = input.required<string>();

  protected readonly statusLabel = REQUEST_STATUS;
  protected readonly accept = ATTACHMENT_ACCEPT;
  protected readonly request = signal<RequestDetail | null>(null);
  protected readonly notFound = signal(false);
  protected readonly staff = signal<StaffMember[]>([]);
  protected readonly busy = signal(false);
  protected comment = '';
  protected internal = false;
  protected assignee: string | null = null;

  protected readonly actions = computed(() => {
    const allowed = new Set(this.request()?.actions.transitions ?? []);
    return ACTION_ORDER.filter((s) => allowed.has(s)).map((s) => ({ status: s, label: REQUEST_ACTION[s], danger: DANGER.has(s) }));
  });
  protected readonly isRequester = computed(() => this.request()?.summary.requester.id === this.auth.userId());
  protected readonly waitingForMe = computed(
    () => this.request()?.summary.status === 'NEED_MORE_INFORMATION' && this.isRequester(),
  );

  ngOnInit(): void {
    this.load();
  }

  protected load(): void {
    this.api.get(this.id()).subscribe({
      next: (r) => this.set(r),
      error: () => this.notFound.set(true),
    });
  }

  protected size(n: number): string {
    return fileSize(n);
  }

  protected move(status: RequestStatus): void {
    const r = this.request();
    if (!r) {
      return;
    }
    let reason$: Observable<string | undefined | null>;
    if (NEEDS_REASON.has(status)) {
      reason$ = this.dialogs.prompt({
        title: REQUEST_ACTION[status],
        label: status === 'REJECTED' ? 'Motif du refus' : 'Informations à fournir',
        hint: 'Ce texte sera visible par le demandeur.',
        multiline: true,
        required: true,
        confirm: REQUEST_ACTION[status],
      });
    } else if (status === 'CANCELLED' || status === 'CLOSED' || status === 'APPROVED') {
      reason$ = new Observable((sub) => {
        this.dialogs
          .confirm({
            title: REQUEST_ACTION[status],
            message: `La demande ${r.summary.reference} passera au statut « ${REQUEST_STATUS[status]} ».`,
            confirm: REQUEST_ACTION[status],
            danger: DANGER.has(status),
          })
          .subscribe((ok) => {
            sub.next(ok ? null : undefined);
            sub.complete();
          });
      });
    } else {
      reason$ = of(null);
    }
    reason$.subscribe(async (reason) => {
      if (reason === undefined) {
        return;
      }
      await this.run(() => this.api.transition(r.summary.id, status, reason), `Statut : ${REQUEST_STATUS[status]}.`);
    });
  }

  protected async assign(to: string | null): Promise<void> {
    const r = this.request();
    if (r) {
      await this.run(() => this.api.assign(r.summary.id, to), to ? 'Demande assignée.' : 'Demande désassignée.');
    }
  }

  protected takeIt(): void {
    void this.assign(this.auth.userId());
  }

  protected async sendComment(): Promise<void> {
    const r = this.request();
    const text = this.comment.trim();
    if (!r || !text) {
      return;
    }
    const ok = await this.run(() => this.api.comment(r.summary.id, text, this.internal), 'Message envoyé.');
    if (ok) {
      this.comment = '';
      this.internal = false;
    }
  }

  protected async addFile(input: HTMLInputElement): Promise<void> {
    const file = input.files?.[0];
    input.value = '';
    const r = this.request();
    if (!file || !r) {
      return;
    }
    if (file.size > MAX_FILE_BYTES) {
      this.toast.error(null, 'Fichier trop volumineux (10 Mo maximum).');
      return;
    }
    await this.run(() => this.api.addAttachment(r.summary.id, file), 'Fichier ajouté.');
  }

  protected download(a: RequestAttachment): void {
    const r = this.request();
    if (r) {
      this.api.download(r.summary.id, a.id).subscribe({ next: saveFile, error: (e) => this.toast.error(e) });
    }
  }

  private async run(call: () => Observable<RequestDetail>, done: string): Promise<boolean> {
    this.busy.set(true);
    try {
      this.set(await firstValueFrom(call()));
      this.toast.ok(done);
      return true;
    } catch (e) {
      this.toast.error(e);
      this.load();
      return false;
    } finally {
      this.busy.set(false);
    }
  }

  private set(r: RequestDetail): void {
    this.request.set(r);
    this.assignee = r.summary.assignee?.id ?? null;
    if (r.actions.assign && !this.staff().length) {
      this.api.staff(r.summary.departmentCode).subscribe({ next: (s) => this.staff.set(s), error: () => undefined });
    }
  }
}
