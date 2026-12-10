import { Component, computed, input } from '@angular/core';

import { REQUEST_STATUS, REQUEST_STATUS_TONE } from '../core/labels';
import { RequestStatus } from '../core/models';

@Component({
  selector: 'app-status-chip',
  template: `<span class="chip" [class]="tone()">{{ label() }}</span>`,
})
export class StatusChip {
  readonly status = input.required<RequestStatus>();
  protected readonly label = computed(() => REQUEST_STATUS[this.status()]);
  protected readonly tone = computed(() => 'chip ' + REQUEST_STATUS_TONE[this.status()]);
}

@Component({
  selector: 'app-chip',
  template: `<span [class]="'chip ' + tone()"><ng-content /></span>`,
})
export class Chip {
  readonly tone = input<'info' | 'warn' | 'ok' | 'bad' | 'muted'>('muted');
}
