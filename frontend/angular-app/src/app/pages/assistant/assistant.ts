import { DatePipe } from '@angular/common';
import { Component, ElementRef, effect, inject, input, signal, viewChild } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { FormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatMenuModule } from '@angular/material/menu';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSelectModule } from '@angular/material/select';
import { MatTooltipModule } from '@angular/material/tooltip';
import { Router, RouterLink } from '@angular/router';
import { firstValueFrom } from 'rxjs';

import { AssistantApi } from '../../core/api';
import { AuthService } from '../../core/auth/auth.service';
import { errorMessage } from '../../core/errors';
import { Citation, ConversationSummary, Message } from '../../core/models';
import { ReferenceData } from '../../core/reference-data';
import { Toast } from '../../core/toast.service';
import { Dialogs } from '../../shared/dialogs';

const EXAMPLES = [
  'Quand a lieu la session de rattrapage ?',
  'Comment demander une attestation de scolarité ?',
  'Quelles sont les règles en cas d’absence à un examen ?',
];

@Component({
  selector: 'app-assistant',
  imports: [DatePipe, FormsModule, RouterLink, MatButtonModule, MatFormFieldModule, MatIconModule, MatInputModule, MatMenuModule, MatProgressBarModule, MatSelectModule, MatTooltipModule],
  templateUrl: './assistant.html',
  styleUrl: './assistant.scss',
})
export class AssistantPage {
  protected readonly auth = inject(AuthService);
  private readonly api = inject(AssistantApi);
  private readonly router = inject(Router);
  private readonly toast = inject(Toast);
  private readonly dialogs = inject(Dialogs);
  readonly conversationId = input<string>();

  protected readonly examples = EXAMPLES;
  protected readonly categories = toSignal(inject(ReferenceData).categories());
  protected readonly conversations = signal<ConversationSummary[]>([]);
  protected readonly messages = signal<Message[]>([]);
  protected readonly title = signal('');
  protected readonly asking = signal(false);
  protected readonly pendingQuestion = signal('');
  protected readonly error = signal('');
  protected readonly openCitation = signal<string | null>(null);
  protected question = '';
  protected categoryCodes: string[] = [];
  private readonly scroller = viewChild<ElementRef<HTMLElement>>('scroller');

  constructor() {
    this.loadList();
    effect(() => {
      const id = this.conversationId();
      this.error.set('');
      if (id) {
        this.api.get(id).subscribe({
          next: (c) => {
            this.messages.set(c.messages);
            this.title.set(c.title);
            this.scrollDown();
          },
          error: (e) => {
            this.toast.error(e);
            void this.router.navigate(['/assistant']);
          },
        });
      } else {
        this.messages.set([]);
        this.title.set('');
      }
    });
  }

  protected newConversation(): void {
    void this.router.navigate(['/assistant']);
  }

  protected useExample(q: string): void {
    this.question = q;
    void this.ask();
  }

  protected onEnter(e: Event): void {
    const k = e as KeyboardEvent;
    if (!k.shiftKey) {
      k.preventDefault();
      void this.ask();
    }
  }

  protected async ask(): Promise<void> {
    const q = this.question.trim();
    if (!q || this.asking()) {
      return;
    }
    this.asking.set(true);
    this.error.set('');
    this.pendingQuestion.set(q);
    this.question = '';
    this.scrollDown();
    try {
      let id = this.conversationId();
      if (!id) {
        id = (await firstValueFrom(this.api.create())).id;
      }
      const exchange = await firstValueFrom(this.api.ask(id, q, this.categoryCodes));
      if (this.conversationId() !== id) {
        await this.router.navigate(['/assistant', id]);
      } else {
        this.messages.update((m) => [...m, exchange.question, exchange.answer]);
        this.title.set(exchange.conversationTitle);
      }
      this.loadList();
    } catch (e) {
      this.question = q;
      this.error.set(errorMessage(e, "L'assistant n'a pas pu répondre. Réessayez dans un instant."));
    } finally {
      this.pendingQuestion.set('');
      this.asking.set(false);
      this.scrollDown();
    }
  }

  protected rename(c: ConversationSummary): void {
    this.dialogs.prompt({ title: 'Renommer', label: 'Titre', value: c.title, required: true, maxLength: 200 }).subscribe(async (t) => {
      if (!t) {
        return;
      }
      try {
        await firstValueFrom(this.api.rename(c.id, t));
        if (c.id === this.conversationId()) {
          this.title.set(t);
        }
        this.loadList();
      } catch (e) {
        this.toast.error(e);
      }
    });
  }

  protected remove(c: ConversationSummary): void {
    this.dialogs
      .confirm({ title: 'Supprimer la conversation', message: `« ${c.title} » et ses messages seront supprimés.`, confirm: 'Supprimer', danger: true })
      .subscribe(async (ok) => {
        if (!ok) {
          return;
        }
        try {
          await firstValueFrom(this.api.delete(c.id));
          this.loadList();
          if (c.id === this.conversationId()) {
            await this.router.navigate(['/assistant']);
          }
        } catch (e) {
          this.toast.error(e);
        }
      });
  }

  protected toggleCitation(messageId: string, c: Citation): void {
    const key = `${messageId}:${c.index}`;
    this.openCitation.set(this.openCitation() === key ? null : key);
  }

  /** The answer text with [n] markers turned into superscripts (escaped first: no HTML from the model). */
  protected format(text: string): string {
    const escaped = text.replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;');
    return escaped.replace(/\[(\d+)\]/g, '<sup class="ref">[$1]</sup>');
  }

  private loadList(): void {
    this.api.list().subscribe({ next: (l) => this.conversations.set(l), error: () => undefined });
  }

  private scrollDown(): void {
    setTimeout(() => {
      const el = this.scroller()?.nativeElement;
      if (el) {
        el.scrollTop = el.scrollHeight;
      }
    });
  }
}
