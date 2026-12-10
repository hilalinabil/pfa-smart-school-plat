import { AccountStatus, IndexingStatus, NotificationCategory, RequestStatus, UserType, Visibility } from './models';

export const REQUEST_STATUS: Record<RequestStatus, string> = {
  SUBMITTED: 'Soumise',
  UNDER_REVIEW: "En cours d'examen",
  NEED_MORE_INFORMATION: 'Informations demandées',
  APPROVED: 'Approuvée',
  REJECTED: 'Refusée',
  CLOSED: 'Clôturée',
  CANCELLED: 'Annulée',
};

/** Button text for moving a request to a status. */
export const REQUEST_ACTION: Record<RequestStatus, string> = {
  SUBMITTED: 'Soumettre',
  UNDER_REVIEW: 'Prendre en examen',
  NEED_MORE_INFORMATION: 'Demander des informations',
  APPROVED: 'Approuver',
  REJECTED: 'Refuser',
  CLOSED: 'Clôturer',
  CANCELLED: 'Annuler la demande',
};

export const REQUEST_STATUS_TONE: Record<RequestStatus, 'info' | 'warn' | 'ok' | 'bad' | 'muted'> = {
  SUBMITTED: 'info',
  UNDER_REVIEW: 'info',
  NEED_MORE_INFORMATION: 'warn',
  APPROVED: 'ok',
  REJECTED: 'bad',
  CLOSED: 'muted',
  CANCELLED: 'muted',
};

/** Moves that need a reason (StatusWorkflow.NEED_REASON). */
export const NEEDS_REASON: ReadonlySet<RequestStatus> = new Set<RequestStatus>(['REJECTED', 'NEED_MORE_INFORMATION']);

export const USER_TYPE: Record<UserType, string> = {
  STUDENT: 'Étudiant',
  TEACHER: 'Enseignant',
  STAFF: 'Personnel',
};

export const ACCOUNT_STATUS: Record<AccountStatus, string> = {
  PENDING_ACTIVATION: 'En attente d’activation',
  ACTIVE: 'Actif',
  DEACTIVATED: 'Désactivé',
};

export const VISIBILITY: Record<Visibility, string> = {
  PUBLIC: 'Public',
  RESTRICTED: 'Restreint',
};

export const INDEXING_STATUS: Record<IndexingStatus, string> = {
  PENDING: 'Indexation en cours',
  INDEXED: 'Indexé',
  FAILED: 'Échec de l’indexation',
};

export const NOTIFICATION_CATEGORY: Record<NotificationCategory, string> = {
  ACCOUNT: 'Mon compte',
  DOCUMENT_INDEXING: 'Indexation de mes documents',
  REQUEST: 'Mes demandes administratives',
};

export function fileSize(bytes: number): string {
  if (bytes < 1024) {
    return `${bytes} o`;
  }
  if (bytes < 1024 * 1024) {
    return `${(bytes / 1024).toFixed(0)} Ko`;
  }
  return `${(bytes / 1024 / 1024).toFixed(1)} Mo`;
}
