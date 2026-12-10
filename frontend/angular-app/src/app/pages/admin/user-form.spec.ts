import { cleanUserForm, emptyUserForm, userFormValid } from './user-form';

describe('user form rules (user-service UserDirectoryService)', () => {
  it('a student needs a programme and has no staff unit', () => {
    const f = { ...emptyUserForm(), firstName: 'A', lastName: 'B', staffUnit: 'x', studentNumber: ' E1 ' };
    expect(userFormValid(f)).toBe(false);
    f.programmeCode = 'ing-info';
    expect(userFormValid(f)).toBe(true);
    const clean = cleanUserForm(f);
    expect(clean.staffUnit).toBeNull();
    expect(clean.studentNumber).toBe('E1');
    expect(clean.phone).toBeNull();
  });

  it('staff and teachers have no programme or student number', () => {
    const f = { ...emptyUserForm(), firstName: 'A', lastName: 'B', userType: 'STAFF' as const, programmeCode: 'ing-info', studentNumber: 'E1', staffUnit: 'Scolarité' };
    expect(userFormValid(f)).toBe(true);
    const clean = cleanUserForm(f);
    expect(clean.programmeCode).toBeNull();
    expect(clean.studentNumber).toBeNull();
    expect(clean.staffUnit).toBe('Scolarité');
  });
});
