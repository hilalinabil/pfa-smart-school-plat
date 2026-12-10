import { Injectable, inject } from '@angular/core';
import { MatSnackBar } from '@angular/material/snack-bar';

import { errorMessage } from './errors';

@Injectable({ providedIn: 'root' })
export class Toast {
  private readonly snack = inject(MatSnackBar);

  ok(message: string): void {
    this.snack.open(message, 'OK', { duration: 3500 });
  }

  error(err: unknown, fallback?: string): void {
    this.snack.open(errorMessage(err, fallback), 'Fermer', { duration: 7000, panelClass: 'toast-error' });
  }
}
