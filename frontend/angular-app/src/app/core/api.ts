import { HttpClient, HttpParams, HttpResponse } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable, map } from 'rxjs';

import { PUBLIC_REQUEST } from './auth/auth.service';
import {
  Account,
  AppNotification,
  AuditEntry,
  Category,
  ConversationDetail,
  ConversationSummary,
  Department,
  Doc,
  DocumentVersion,
  Exchange,
  Me,
  NewUser,
  Page,
  Permission,
  Preference,
  RequestDetail,
  RequestStatus,
  RequestSummary,
  RequestType,
  RequestTypeForm,
  Role,
  RoleForm,
  StaffMember,
  User,
  UserForm,
  Visibility,
  ReportOverview,
} from './models';

/** Query parameters without empty values. */
export function params(values: Record<string, string | number | boolean | null | undefined>): HttpParams {
  let p = new HttpParams();
  for (const [k, v] of Object.entries(values)) {
    if (v !== null && v !== undefined && v !== '') {
      p = p.set(k, String(v));
    }
  }
  return p;
}

/** A downloaded file: its name from Content-Disposition. */
export interface DownloadedFile {
  blob: Blob;
  filename: string;
}

function toFile(res: HttpResponse<Blob>, fallback: string): DownloadedFile {
  const header = res.headers.get('Content-Disposition') ?? '';
  const star = /filename\*=UTF-8''([^;]+)/i.exec(header);
  const plain = /filename="?([^";]+)"?/i.exec(header);
  const filename = star ? decodeURIComponent(star[1]) : plain ? plain[1] : fallback;
  return { blob: res.body ?? new Blob(), filename };
}

/** Save a downloaded file through the browser. */
export function saveFile(file: DownloadedFile): void {
  const url = URL.createObjectURL(file.blob);
  const a = document.createElement('a');
  a.href = url;
  a.download = file.filename;
  a.click();
  setTimeout(() => URL.revokeObjectURL(url), 10_000);
}

// ------------------------------------------------------------------ identity
@Injectable({ providedIn: 'root' })
export class IdentityApi {
  private readonly http = inject(HttpClient);

  me(): Observable<Me> {
    return this.http.get<Me>('/api/v1/auth/me');
  }
  activate(token: string, password: string): Observable<void> {
    return this.http.post<void>('/api/v1/auth/activate', { token, password }, { context: PUBLIC_REQUEST });
  }
  requestPasswordReset(email: string): Observable<void> {
    return this.http.post<void>('/api/v1/auth/password-reset/request', { email }, { context: PUBLIC_REQUEST });
  }
  confirmPasswordReset(token: string, newPassword: string): Observable<void> {
    return this.http.post<void>(
      '/api/v1/auth/password-reset/confirm',
      { token, newPassword },
      { context: PUBLIC_REQUEST },
    );
  }
  changePassword(currentPassword: string, newPassword: string): Observable<void> {
    return this.http.post<void>('/api/v1/auth/password', { currentPassword, newPassword });
  }

  permissions(): Observable<Permission[]> {
    return this.http.get<Permission[]>('/api/v1/access/permissions');
  }
  roles(): Observable<Role[]> {
    return this.http.get<Role[]>('/api/v1/access/roles');
  }
  createRole(body: RoleForm): Observable<Role> {
    return this.http.post<Role>('/api/v1/access/roles', body);
  }
  updateRole(id: string, body: RoleForm): Observable<Role> {
    return this.http.put<Role>(`/api/v1/access/roles/${id}`, body);
  }
  deleteRole(id: string): Observable<void> {
    return this.http.delete<void>(`/api/v1/access/roles/${id}`);
  }

  account(userId: string): Observable<Account> {
    return this.http.get<Account>(`/api/v1/access/accounts/${userId}`);
  }
  assignRole(userId: string, roleId: string, departmentScope: string | null): Observable<unknown> {
    return this.http.post(`/api/v1/access/accounts/${userId}/roles`, { roleId, departmentScope });
  }
  revokeRole(userId: string, assignmentId: string): Observable<void> {
    return this.http.delete<void>(`/api/v1/access/accounts/${userId}/roles/${assignmentId}`);
  }
  deactivate(userId: string): Observable<unknown> {
    return this.http.post(`/api/v1/access/accounts/${userId}/deactivate`, {});
  }
  reactivate(userId: string): Observable<unknown> {
    return this.http.post(`/api/v1/access/accounts/${userId}/reactivate`, {});
  }
  newActivationLink(userId: string): Observable<unknown> {
    return this.http.post(`/api/v1/access/accounts/${userId}/activation-link`, {});
  }
}

// ------------------------------------------------------------------ users
@Injectable({ providedIn: 'root' })
export class UsersApi {
  private readonly http = inject(HttpClient);

  search(q: { q?: string; type?: string; department?: string; page?: number; size?: number }): Observable<Page<User>> {
    return this.http.get<Page<User>>('/api/v1/users', { params: params(q) });
  }
  get(id: string): Observable<User> {
    return this.http.get<User>(`/api/v1/users/${id}`);
  }
  me(): Observable<User> {
    return this.http.get<User>('/api/v1/users/me');
  }
  updateMyPhone(phone: string | null): Observable<User> {
    return this.http.patch<User>('/api/v1/users/me', { phone });
  }
  create(body: NewUser): Observable<User> {
    return this.http.post<User>('/api/v1/users', body);
  }
  update(id: string, body: UserForm): Observable<User> {
    return this.http.put<User>(`/api/v1/users/${id}`, body);
  }
  departments(): Observable<Department[]> {
    return this.http.get<Department[]>('/api/v1/users/departments');
  }
}

// ------------------------------------------------------------------ documents
export interface DocumentQuery {
  q?: string;
  category?: string;
  department?: string;
  visibility?: Visibility | '';
  indexingStatus?: string;
  page?: number;
  size?: number;
}

@Injectable({ providedIn: 'root' })
export class DocumentsApi {
  private readonly http = inject(HttpClient);

  search(q: DocumentQuery): Observable<Page<Doc>> {
    return this.http.get<Page<Doc>>('/api/v1/documents', { params: params({ ...q }) });
  }
  get(id: string): Observable<Doc> {
    return this.http.get<Doc>(`/api/v1/documents/${id}`);
  }
  categories(): Observable<Category[]> {
    return this.http.get<Category[]>('/api/v1/documents/categories');
  }
  createCategory(body: { code: string; name: string; description?: string | null }): Observable<Category> {
    return this.http.post<Category>('/api/v1/documents/categories', body);
  }
  upload(form: {
    file: File;
    title: string;
    description?: string | null;
    categoryCode: string;
    visibility: Visibility;
    departmentCode?: string | null;
  }): Observable<Doc> {
    const data = new FormData();
    data.append('file', form.file);
    data.append('title', form.title);
    data.append('categoryCode', form.categoryCode);
    data.append('visibility', form.visibility);
    if (form.description) {
      data.append('description', form.description);
    }
    if (form.departmentCode) {
      data.append('departmentCode', form.departmentCode);
    }
    return this.http.post<Doc>('/api/v1/documents', data);
  }
  update(id: string, body: { title: string; description: string | null; categoryCode: string }): Observable<Doc> {
    return this.http.put<Doc>(`/api/v1/documents/${id}`, body);
  }
  changeAccess(id: string, body: { visibility: Visibility; departmentCode: string | null }): Observable<Doc> {
    return this.http.put<Doc>(`/api/v1/documents/${id}/access`, body);
  }
  delete(id: string): Observable<void> {
    return this.http.delete<void>(`/api/v1/documents/${id}`);
  }
  versions(id: string): Observable<DocumentVersion[]> {
    return this.http.get<DocumentVersion[]>(`/api/v1/documents/${id}/versions`);
  }
  newVersion(id: string, file: File): Observable<Doc> {
    const data = new FormData();
    data.append('file', file);
    return this.http.post<Doc>(`/api/v1/documents/${id}/versions`, data);
  }
  reindex(id: string): Observable<Doc> {
    return this.http.post<Doc>(`/api/v1/documents/${id}/reindex`, {});
  }
  download(id: string, version?: number): Observable<DownloadedFile> {
    const url = version ? `/api/v1/documents/${id}/versions/${version}/content` : `/api/v1/documents/${id}/content`;
    return this.http.get(url, { observe: 'response', responseType: 'blob' }).pipe(map((r) => toFile(r, 'document')));
  }
}

// ------------------------------------------------------------------ assistant
const CONVERSATIONS = '/api/v1/assistant/conversations';

@Injectable({ providedIn: 'root' })
export class AssistantApi {
  private readonly http = inject(HttpClient);

  list(): Observable<ConversationSummary[]> {
    return this.http
      .get<Page<ConversationSummary>>(CONVERSATIONS, { params: params({ size: 100 }) })
      .pipe(map((p) => p.content));
  }
  get(id: string): Observable<ConversationDetail> {
    return this.http.get<ConversationDetail>(`${CONVERSATIONS}/${id}`);
  }
  create(title?: string): Observable<ConversationSummary> {
    return this.http.post<ConversationSummary>(CONVERSATIONS, title ? { title } : {});
  }
  rename(id: string, title: string): Observable<ConversationSummary> {
    return this.http.patch<ConversationSummary>(`${CONVERSATIONS}/${id}`, { title });
  }
  delete(id: string): Observable<void> {
    return this.http.delete<void>(`${CONVERSATIONS}/${id}`);
  }
  ask(id: string, question: string, categoryCodes: string[] = []): Observable<Exchange> {
    return this.http.post<Exchange>(`${CONVERSATIONS}/${id}/messages`, {
      question,
      ...(categoryCodes.length ? { categoryCodes } : {}),
    });
  }
}

// ------------------------------------------------------------------ notifications
@Injectable({ providedIn: 'root' })
export class NotificationsApi {
  private readonly http = inject(HttpClient);

  list(unreadOnly = false, page = 0, size = 20): Observable<Page<AppNotification>> {
    return this.http.get<Page<AppNotification>>('/api/v1/notifications', {
      params: params({ unreadOnly, page, size }),
    });
  }
  unreadCount(): Observable<number> {
    return this.http
      .get<{ unread: number }>('/api/v1/notifications/unread-count')
      .pipe(map((r) => r.unread));
  }
  markRead(id: string): Observable<AppNotification> {
    return this.http.post<AppNotification>(`/api/v1/notifications/${id}/read`, {});
  }
  markAllRead(): Observable<unknown> {
    return this.http.post('/api/v1/notifications/read-all', {});
  }
  preferences(): Observable<Preference[]> {
    return this.http
      .get<{ preferences: Preference[] }>('/api/v1/notifications/preferences')
      .pipe(map((r) => r.preferences));
  }
  savePreferences(preferences: Preference[]): Observable<Preference[]> {
    return this.http
      .put<{ preferences: Preference[] }>('/api/v1/notifications/preferences', { preferences })
      .pipe(map((r) => r.preferences));
  }
}

// ------------------------------------------------------------------ requests
export type RequestView = 'ALL' | 'MINE' | 'ASSIGNED_TO_ME';

export interface RequestQuery {
  view?: RequestView;
  status?: RequestStatus | '';
  typeCode?: string;
  departmentCode?: string;
  unassigned?: boolean | null;
  page?: number;
  size?: number;
}

const REQUESTS = '/api/v1/requests';

@Injectable({ providedIn: 'root' })
export class RequestsApi {
  private readonly http = inject(HttpClient);

  types(includeInactive = false): Observable<RequestType[]> {
    return this.http.get<RequestType[]>(`${REQUESTS}/types`, { params: params({ includeInactive }) });
  }
  createType(code: string, details: RequestTypeForm): Observable<RequestType> {
    return this.http.post<RequestType>(`${REQUESTS}/types`, { code, details });
  }
  updateType(code: string, details: RequestTypeForm): Observable<RequestType> {
    return this.http.put<RequestType>(`${REQUESTS}/types/${code}`, details);
  }
  list(q: RequestQuery): Observable<Page<RequestSummary>> {
    return this.http.get<Page<RequestSummary>>(REQUESTS, { params: params({ ...q }) });
  }
  get(id: string): Observable<RequestDetail> {
    return this.http.get<RequestDetail>(`${REQUESTS}/${id}`);
  }
  submit(typeCode: string, subject: string, description: string, files: File[]): Observable<RequestDetail> {
    const data = new FormData();
    data.append('typeCode', typeCode);
    data.append('subject', subject);
    data.append('description', description);
    files.forEach((f) => data.append('files', f));
    return this.http.post<RequestDetail>(REQUESTS, data);
  }
  transition(id: string, status: RequestStatus, reason?: string | null): Observable<RequestDetail> {
    return this.http.post<RequestDetail>(`${REQUESTS}/${id}/transitions`, reason ? { status, reason } : { status });
  }
  assign(id: string, assigneeId: string | null): Observable<RequestDetail> {
    return this.http.put<RequestDetail>(`${REQUESTS}/${id}/assignee`, { assigneeId });
  }
  staff(departmentCode?: string | null): Observable<StaffMember[]> {
    return this.http.get<StaffMember[]>(`${REQUESTS}/staff`, { params: params({ departmentCode }) });
  }
  comment(id: string, body: string, internal: boolean): Observable<RequestDetail> {
    return this.http.post<RequestDetail>(`${REQUESTS}/${id}/comments`, { body, internal });
  }
  addAttachment(id: string, file: File): Observable<RequestDetail> {
    const data = new FormData();
    data.append('file', file);
    return this.http.post<RequestDetail>(`${REQUESTS}/${id}/attachments`, data);
  }
  download(id: string, attachmentId: string): Observable<DownloadedFile> {
    return this.http
      .get(`${REQUESTS}/${id}/attachments/${attachmentId}/content`, { observe: 'response', responseType: 'blob' })
      .pipe(map((r) => toFile(r, 'piece-jointe')));
  }
}

// ------------------------------------------------------------------ audit
export interface AuditQuery {
  actorId?: string;
  subjectId?: string;
  eventType?: string;
  departmentCode?: string;
  from?: string;
  to?: string;
  page?: number;
  size?: number;
}

@Injectable({ providedIn: 'root' })
export class AuditApi {
  private readonly http = inject(HttpClient);

  search(q: AuditQuery): Observable<Page<AuditEntry>> {
    return this.http.get<Page<AuditEntry>>('/api/v1/audit/events', { params: params({ ...q }) });
  }
}

@Injectable({ providedIn: 'root' })
export class ReportsApi {
  private readonly http = inject(HttpClient);

  overview(days = 30): Observable<ReportOverview> {
    return this.http.get<ReportOverview>('/api/v1/reports/overview', { params: { days } });
  }
}
