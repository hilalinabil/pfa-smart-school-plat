import { Injectable, inject } from '@angular/core';
import { Observable, shareReplay } from 'rxjs';

import { DocumentsApi, UsersApi } from './api';
import { Category, Department } from './models';

/** Lists that rarely change, loaded once per session. */
@Injectable({ providedIn: 'root' })
export class ReferenceData {
  private readonly users = inject(UsersApi);
  private readonly docs = inject(DocumentsApi);
  private departments$?: Observable<Department[]>;
  private categories$?: Observable<Category[]>;

  departments(): Observable<Department[]> {
    return (this.departments$ ??= this.users.departments().pipe(shareReplay(1)));
  }

  categories(reload = false): Observable<Category[]> {
    if (reload || !this.categories$) {
      this.categories$ = this.docs.categories().pipe(shareReplay(1));
    }
    return this.categories$;
  }
}
