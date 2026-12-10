import { Pipe, PipeTransform } from '@angular/core';

import { PersonRef } from '../core/models';

/** A person's name, or a short form of their ID while the name is unknown. */
@Pipe({ name: 'person' })
export class PersonPipe implements PipeTransform {
  transform(p: PersonRef | null | undefined, empty = '—'): string {
    if (!p) {
      return empty;
    }
    return p.name ?? `Utilisateur ${p.id.slice(0, 8)}`;
  }
}
