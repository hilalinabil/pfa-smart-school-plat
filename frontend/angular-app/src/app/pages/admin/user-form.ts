import { Component, computed, inject, input, model } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { FormsModule } from '@angular/forms';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';

import { USER_TYPE } from '../../core/labels';
import { UserForm, UserType } from '../../core/models';
import { ReferenceData } from '../../core/reference-data';

export function emptyUserForm(): UserForm {
  return { firstName: '', lastName: '', userType: 'STUDENT', departmentCode: '', programmeCode: '', staffUnit: '', studentNumber: '', phone: '' };
}

/** The fields user-service accepts for each type (UserDirectoryService rules), without empty strings. */
export function cleanUserForm(f: UserForm): UserForm {
  const student = f.userType === 'STUDENT';
  const blank = (v?: string | null) => (v && v.trim() ? v.trim() : null);
  return {
    firstName: f.firstName.trim(),
    lastName: f.lastName.trim(),
    userType: f.userType,
    departmentCode: blank(f.departmentCode),
    programmeCode: student ? blank(f.programmeCode) : null,
    studentNumber: student ? blank(f.studentNumber) : null,
    staffUnit: student ? null : blank(f.staffUnit),
    phone: blank(f.phone),
  };
}

export function userFormValid(f: UserForm): boolean {
  return !!f.firstName.trim() && !!f.lastName.trim() && (f.userType !== 'STUDENT' || !!f.programmeCode);
}

@Component({
  selector: 'app-user-form',
  imports: [FormsModule, MatFormFieldModule, MatInputModule, MatSelectModule],
  template: `
    <div class="grid">
      <mat-form-field><mat-label>Prénom</mat-label><input matInput [(ngModel)]="value().firstName" (ngModelChange)="touch()" maxlength="100" required /></mat-form-field>
      <mat-form-field><mat-label>Nom</mat-label><input matInput [(ngModel)]="value().lastName" (ngModelChange)="touch()" maxlength="100" required /></mat-form-field>
      <mat-form-field>
        <mat-label>Profil</mat-label>
        <mat-select [(ngModel)]="value().userType" (ngModelChange)="touch()" [disabled]="lockType()">
          @for (t of types; track t[0]) { <mat-option [value]="t[0]">{{ t[1] }}</mat-option> }
        </mat-select>
      </mat-form-field>
      <mat-form-field>
        <mat-label>Département</mat-label>
        <mat-select [(ngModel)]="value().departmentCode" (ngModelChange)="departmentChanged()">
          <mat-option [value]="''">Aucun</mat-option>
          @for (d of departments() ?? []; track d.code) { <mat-option [value]="d.code">{{ d.name }}</mat-option> }
        </mat-select>
      </mat-form-field>
      @if (value().userType === 'STUDENT') {
        <mat-form-field>
          <mat-label>Filière</mat-label>
          <mat-select [(ngModel)]="value().programmeCode" (ngModelChange)="programmeChanged($event)" required>
            @for (p of programmes(); track p.code) { <mat-option [value]="p.code">{{ p.name }}</mat-option> }
          </mat-select>
        </mat-form-field>
        <mat-form-field><mat-label>N° étudiant</mat-label><input matInput [(ngModel)]="value().studentNumber" (ngModelChange)="touch()" maxlength="50" /></mat-form-field>
      } @else {
        <mat-form-field><mat-label>Service / unité</mat-label><input matInput [(ngModel)]="value().staffUnit" (ngModelChange)="touch()" maxlength="200" /></mat-form-field>
      }
      <mat-form-field><mat-label>Téléphone</mat-label><input matInput [(ngModel)]="value().phone" (ngModelChange)="touch()" maxlength="30" /></mat-form-field>
    </div>
  `,
  styles: `.grid { display: grid; grid-template-columns: repeat(auto-fill, minmax(220px, 1fr)); gap: 12px; }`,
})
export class UserFormFields {
  readonly value = model.required<UserForm>();
  readonly lockType = input(false);
  protected readonly types = Object.entries(USER_TYPE) as [UserType, string][];
  protected readonly departments = toSignal(inject(ReferenceData).departments());

  protected readonly programmes = computed(() => {
    const deps = this.departments() ?? [];
    const dep = this.value().departmentCode;
    const all = deps.flatMap((d) => d.programmes.map((p) => ({ ...p, department: d.code })));
    return dep ? all.filter((p) => p.department === dep) : all;
  });

  protected touch(): void {
    this.value.set({ ...this.value() });
  }

  protected departmentChanged(): void {
    const v = this.value();
    if (v.programmeCode && !this.programmes().some((p) => p.code === v.programmeCode)) {
      v.programmeCode = '';
    }
    this.touch();
  }

  /** A programme fixes the department (user-service checks they match). */
  protected programmeChanged(code: string): void {
    const dep = (this.departments() ?? []).find((d) => d.programmes.some((p) => p.code === code));
    if (dep) {
      this.value().departmentCode = dep.code;
    }
    this.touch();
  }
}
