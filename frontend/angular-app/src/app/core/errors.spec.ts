import { HttpErrorResponse } from '@angular/common/http';

import { errorMessage } from './errors';
import { NEEDS_REASON, REQUEST_ACTION, REQUEST_STATUS, fileSize } from './labels';

describe('errorMessage', () => {
  it('prefers field errors, then the server message', () => {
    const fields = new HttpErrorResponse({ status: 400, error: { status: 400, fieldErrors: [{ field: 'subject', message: 'must not be blank' }] } });
    expect(errorMessage(fields)).toBe('subject : obligatoire');
    const msg = new HttpErrorResponse({ status: 409, error: { status: 409, message: 'A request in status CLOSED cannot move to APPROVED.' } });
    expect(errorMessage(msg)).toContain("Action impossible dans l'état actuel");
  });

  it('translates known backend messages, never shows unknown English text', () => {
    const reset = new HttpErrorResponse({ status: 400, error: { status: 400, message: 'This password reset link is invalid or has expired.' } });
    expect(errorMessage(reset)).toContain('lien de réinitialisation est invalide');
    vi.spyOn(console, 'warn').mockImplementation(() => undefined);
    const unknown = new HttpErrorResponse({ status: 409, error: { status: 409, message: 'Some new English message' } });
    expect(errorMessage(unknown)).toBe("Action impossible dans l'état actuel.");
  });

  it('falls back to a French message per status', () => {
    expect(errorMessage(new HttpErrorResponse({ status: 0 }))).toContain('injoignable');
    expect(errorMessage(new HttpErrorResponse({ status: 403, error: 'x' }))).toContain('droit');
    expect(errorMessage(new Error('boom'), 'Oups')).toBe('Oups');
  });
});

describe('labels', () => {
  it('cover every request status', () => {
    const statuses = ['SUBMITTED', 'UNDER_REVIEW', 'NEED_MORE_INFORMATION', 'APPROVED', 'REJECTED', 'CLOSED', 'CANCELLED'];
    expect(Object.keys(REQUEST_STATUS).sort()).toEqual([...statuses].sort());
    expect(Object.keys(REQUEST_ACTION).sort()).toEqual([...statuses].sort());
    expect([...NEEDS_REASON].sort()).toEqual(['NEED_MORE_INFORMATION', 'REJECTED']);
  });

  it('format file sizes', () => {
    expect(fileSize(500)).toBe('500 o');
    expect(fileSize(2048)).toBe('2 Ko');
    expect(fileSize(3 * 1024 * 1024)).toBe('3.0 Mo');
  });
});
