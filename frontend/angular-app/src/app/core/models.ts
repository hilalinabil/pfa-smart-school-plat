// Types matching contracts/openapi/*.yaml (the contracts are the source of truth).

export interface Page<T> {
  content: T[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
}

export interface FieldViolation {
  field: string;
  message: string;
}

/** Uniform error body (contracts/openapi/common.yaml). */
export interface ApiError {
  timestamp?: string;
  status: number;
  error?: string;
  message?: string;
  path?: string;
  requestId?: string;
  fieldErrors?: FieldViolation[];
}

// ------------------------------------------------------------------ identity
export interface TokenResponse {
  tokenType: string;
  accessToken: string;
  expiresIn: number;
  accessTokenExpiresAt: string;
  refreshToken: string;
  refreshTokenExpiresAt: string;
}

export type AccountStatus = 'PENDING_ACTIVATION' | 'ACTIVE' | 'DEACTIVATED';

export interface Me {
  userId: string;
  email: string;
  status: AccountStatus;
  roles: string[];
  permissions: string[];
  scopes: { department?: string[] } & Record<string, unknown>;
}

export interface Permission {
  code: string;
  owningService: string;
  description: string;
}

export interface Role {
  id: string;
  name: string;
  description: string | null;
  permissions: string[];
  createdAt: string;
  updatedAt: string;
}

export interface RoleForm {
  name: string;
  description: string | null;
  permissions: string[];
}

export interface Assignment {
  id: string;
  roleId: string;
  roleName: string;
  scope: { department?: string } | null;
  assignedAt: string;
  assignedBy: string | null;
}

export interface Account {
  userId: string;
  email: string;
  status: AccountStatus;
  createdAt: string;
  activatedAt: string | null;
  deactivatedAt: string | null;
  assignments: Assignment[];
}

// ------------------------------------------------------------------ users
export type UserType = 'STUDENT' | 'TEACHER' | 'STAFF';

export interface CodeName {
  code: string;
  name: string;
}

export interface User {
  id: string;
  email: string;
  firstName: string;
  lastName: string;
  userType: UserType;
  department: CodeName | null;
  programme: CodeName | null;
  staffUnit: string | null;
  studentNumber: string | null;
  phone: string | null;
  accountStatus: string;
  createdAt: string;
  updatedAt: string;
}

export interface UserForm {
  firstName: string;
  lastName: string;
  userType: UserType;
  departmentCode?: string | null;
  programmeCode?: string | null;
  staffUnit?: string | null;
  studentNumber?: string | null;
  phone?: string | null;
}

export interface NewUser extends UserForm {
  email: string;
  initialRoles: { roleId: string; departmentScope?: string | null }[];
}

export interface Department {
  code: string;
  name: string;
  programmes: CodeName[];
}

// ------------------------------------------------------------------ documents
export type Visibility = 'PUBLIC' | 'RESTRICTED';
export type IndexingStatus = 'PENDING' | 'INDEXED' | 'FAILED';

export interface Category {
  code: string;
  name: string;
  description: string | null;
}

export interface DocumentVersion {
  number: number;
  filename: string;
  contentType: string;
  sizeBytes: number;
  sha256: string;
  uploadedAt: string;
  uploadedBy: string;
}

export interface Doc {
  id: string;
  title: string;
  description: string | null;
  category: { code: string; name: string };
  visibility: Visibility;
  departmentCode: string | null;
  indexingStatus: IndexingStatus;
  indexingError: string | null;
  currentVersion: DocumentVersion;
  createdAt: string;
  createdBy: string;
  updatedAt: string;
  updatedBy: string;
}

// ------------------------------------------------------------------ assistant
export interface ConversationSummary {
  id: string;
  title: string;
  messageCount: number;
  createdAt: string;
  updatedAt: string;
}

export interface Citation {
  index: number;
  documentId: string;
  versionNumber: number;
  title: string;
  filename: string;
  pageNumber: number | null;
  excerpt: string;
  score: number;
}

export interface Message {
  id: string;
  seq: number;
  role: 'USER' | 'ASSISTANT';
  content: string;
  answerStatus?: 'ANSWERED' | 'NO_CONTEXT' | null;
  model?: string | null;
  latencyMs?: number | null;
  createdAt: string;
  citations?: Citation[];
}

export interface ConversationDetail extends ConversationSummary {
  messages: Message[];
}

export interface Exchange {
  conversationId: string;
  conversationTitle: string;
  question: Message;
  answer: Message;
}

// ------------------------------------------------------------------ notifications
export type NotificationCategory = 'ACCOUNT' | 'DOCUMENT_INDEXING' | 'REQUEST';

export interface AppNotification {
  id: string;
  category: NotificationCategory;
  title: string;
  body: string;
  link: string | null;
  createdAt: string;
  readAt: string | null;
}

export interface Preference {
  category: NotificationCategory;
  enabled: boolean;
}

// ------------------------------------------------------------------ requests
export type RequestStatus =
  | 'SUBMITTED'
  | 'UNDER_REVIEW'
  | 'NEED_MORE_INFORMATION'
  | 'APPROVED'
  | 'REJECTED'
  | 'CLOSED'
  | 'CANCELLED';

export interface RequestType {
  code: string;
  label: string;
  description: string | null;
  handlingDepartment: string | null;
  requiresAttachment: boolean;
  active: boolean;
  sortOrder: number;
}

export interface RequestTypeForm {
  label: string;
  description: string | null;
  handlingDepartment: string | null;
  requiresAttachment: boolean;
  active: boolean;
  sortOrder: number;
}

export interface PersonRef {
  id: string;
  name: string | null;
}

export interface RequestSummary {
  id: string;
  reference: string;
  type: { code: string; label: string };
  subject: string;
  status: RequestStatus;
  requester: PersonRef;
  assignee: PersonRef | null;
  departmentCode: string | null;
  createdAt: string;
  updatedAt: string;
  closedAt: string | null;
}

export interface HistoryEntry {
  fromStatus: RequestStatus | null;
  toStatus: RequestStatus;
  changedBy: PersonRef;
  reason: string | null;
  changedAt: string;
}

export interface RequestComment {
  id: string;
  author: PersonRef;
  body: string;
  internal: boolean;
  createdAt: string;
}

export interface RequestAttachment {
  id: string;
  filename: string;
  contentType: string;
  sizeBytes: number;
  sha256: string;
  uploadedBy: PersonRef;
  uploadedAt: string;
}

export interface RequestActions {
  transitions: RequestStatus[];
  comment: boolean;
  commentInternal: boolean;
  assign: boolean;
  addAttachment: boolean;
}

export interface RequestDetail {
  summary: RequestSummary;
  description: string;
  history: HistoryEntry[];
  comments: RequestComment[];
  attachments: RequestAttachment[];
  actions: RequestActions;
}

export interface StaffMember {
  id: string;
  name: string;
  email: string;
  userType: UserType;
  departmentCode: string | null;
}

// ------------------------------------------------------------------ audit
export interface AuditEntry {
  id: string;
  eventId: string;
  eventType: string;
  eventVersion?: number;
  sourceTopic: string;
  producer: string | null;
  actorId: string | null;
  subjectType: 'USER' | 'ROLE' | 'DOCUMENT' | 'REQUEST' | 'CONVERSATION' | 'OTHER';
  subjectId: string | null;
  departmentCode: string | null;
  correlationId: string | null;
  occurredAt: string;
  recordedAt: string;
  details: Record<string, unknown>;
}

// ---- Reporting (contracts/openapi/reporting-service.yaml) ----------------------------------

export interface DayCount {
  date: string;
  count: number;
}

export interface ReportOverview {
  generatedAt: string;
  periodDays: number;
  timeZone: string;
  scope: { all: boolean; departments: string[] };
  requests: {
    total: number;
    open: number;
    unassigned: number;
    decided: number;
    averageDecisionHours: number | null;
    byStatus: Record<string, number>;
    byType: { code: string; label: string; count: number }[];
    byDepartment: { departmentCode: string | null; count: number }[];
    submittedPerDay: DayCount[];
  };
  documents: { total: number; byIndexingStatus: Record<string, number>; byCategory: { code: string; count: number }[] };
  users: { total: number; byType: Record<string, number>; byAccountStatus: Record<string, number> };
  assistant: { questions: number; noContext: number; averageLatencyMs: number | null; perDay: DayCount[] } | null;
}
