import { Component, input, model } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';

import { fileSize } from '../core/labels';

/** Pick one or more files; shows them with their size and lets the user remove them. */
@Component({
  selector: 'app-file-picker',
  imports: [MatButtonModule, MatIconModule],
  template: `
    <div class="picker" (dragover)="$event.preventDefault()" (drop)="drop($event)">
      <button type="button" mat-stroked-button (click)="input.click()">
        <mat-icon>attach_file</mat-icon>{{ multiple() ? 'Ajouter des fichiers' : 'Choisir un fichier' }}
      </button>
      <span class="muted small">{{ hint() }}</span>
      <input #input type="file" hidden [accept]="accept()" [multiple]="multiple()" (change)="picked(input)" />
    </div>
    @for (f of files(); track $index) {
      <div class="file">
        <mat-icon>description</mat-icon>
        <span class="name">{{ f.name }}</span>
        <span class="muted small">{{ size(f.size) }}</span>
        <button type="button" mat-icon-button (click)="remove($index)" aria-label="Retirer"><mat-icon>close</mat-icon></button>
      </div>
    }
  `,
  styles: `
    .picker { display: flex; align-items: center; gap: 12px; flex-wrap: wrap; padding: 12px; border: 1px dashed var(--mat-sys-outline); border-radius: 8px; }
    .file { display: flex; align-items: center; gap: 8px; padding: 4px 8px; }
    .name { flex: 1; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
  `,
})
export class FilePicker {
  readonly files = model<File[]>([]);
  readonly multiple = input(false);
  readonly accept = input('');
  readonly hint = input('');

  protected picked(el: HTMLInputElement): void {
    this.add(Array.from(el.files ?? []));
    el.value = '';
  }

  protected drop(e: DragEvent): void {
    e.preventDefault();
    this.add(Array.from(e.dataTransfer?.files ?? []));
  }

  protected remove(i: number): void {
    this.files.update((fs) => fs.filter((_, j) => j !== i));
  }

  protected size(n: number): string {
    return fileSize(n);
  }

  private add(list: File[]): void {
    if (!list.length) {
      return;
    }
    this.files.update((fs) => (this.multiple() ? [...fs, ...list] : [list[0]]));
  }
}
