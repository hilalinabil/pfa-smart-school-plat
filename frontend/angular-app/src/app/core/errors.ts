import { HttpErrorResponse } from '@angular/common/http';

import { ApiError } from './models';

/**
 * The services answer in English (contracts/openapi/common.yaml ErrorResponse). The interface is
 * in French: known messages are translated (matched on their start), others fall back to a French
 * message for their HTTP status. The original text goes to the console for support.
 */
const MESSAGES: [string, string][] = [
  // identity
  ['This activation link is invalid or has expired', "Ce lien d'activation est invalide ou a expiré. Demandez-en un nouveau à l'administration."],
  ['This password reset link is invalid or has expired', 'Ce lien de réinitialisation est invalide ou a expiré. Refaites une demande.'],
  ['The current password is incorrect', 'Le mot de passe actuel est incorrect.'],
  ['The new password must differ from the current one', "Le nouveau mot de passe doit être différent de l'actuel."],
  ['This account is deactivated', 'Ce compte est désactivé. Contactez un administrateur.'],
  ['This account has no password yet', "Ce compte n'est pas encore activé : utilisez le lien reçu par e-mail."],
  ['A role with this name already exists', 'Un rôle porte déjà ce nom.'],
  ['This role is still assigned to', 'Ce rôle est encore attribué à des utilisateurs : retirez-le-leur d’abord.'],
  ['The user already holds this role with this scope', "L'utilisateur a déjà ce rôle pour ce périmètre."],
  ['This change would leave no active account with', 'Impossible : plus aucun compte actif ne pourrait administrer la plateforme.'],
  ['Only accounts waiting for activation can receive an activation link', 'Seuls les comptes en attente d’activation peuvent recevoir un lien.'],
  ['The account is already deactivated', 'Le compte est déjà désactivé.'],
  ['The account is not deactivated', "Le compte n'est pas désactivé."],
  ['Unknown permission', 'Permission inconnue.'],
  // users
  ['A user with this email already exists', 'Un utilisateur a déjà cette adresse e-mail.'],
  ['A user with this student number already exists', 'Un étudiant a déjà ce numéro.'],
  ['A student must belong to a programme', 'Un étudiant doit avoir une filière.'],
  ['A student has no staff unit', "Un étudiant n'a pas de service."],
  ['Only students belong to a programme', 'Seuls les étudiants ont une filière.'],
  ['Only students have a student number', 'Seuls les étudiants ont un numéro étudiant.'],
  ['The programme does not belong to this department', "La filière n'appartient pas à ce département."],
  ['Unknown department', 'Département inconnu.'],
  ['Unknown programme', 'Filière inconnue.'],
  // documents
  ['A category with this code or name already exists', 'Une catégorie a déjà ce code ou ce nom.'],
  ['Unknown category', 'Catégorie inconnue.'],
  ['Only a document whose indexing failed can be resubmitted', "Seul un document dont l'indexation a échoué peut être relancé."],
  ['You cannot give documents to department', 'Vous ne pouvez pas attribuer de documents à ce département.'],
  ['You do not have permission', "Vous n'avez pas le droit de faire cette action."],
  // assistant
  ['This conversation is full', 'Cette conversation est pleine : commencez-en une nouvelle.'],
  // requests
  ['Unknown or inactive request type', 'Ce type de demande n’est pas disponible.'],
  ['This request type needs at least one attachment', 'Ce type de demande nécessite au moins une pièce jointe.'],
  ['A reason is required', 'Un motif est obligatoire.'],
  ['A request in status', "Action impossible dans l'état actuel de la demande. Actualisez la page."],
  ['A request can only be assigned to an active staff member or teacher', 'Une demande ne peut être assignée qu’à un membre du personnel actif.'],
  ['This request already has the maximum of', 'Cette demande a déjà le nombre maximal de pièces jointes.'],
  ['A request type with this code already exists', 'Un type de demande a déjà ce code.'],
  ['Only staff can write internal comments', 'Seul le personnel peut écrire des notes internes.'],
  ['You may not', "Vous n'avez pas le droit de faire cette action."],
  ['At most', 'Trop de fichiers pour une seule demande.'],
  ['Unknown user', 'Utilisateur inconnu.'],
  // files
  ['The file is empty', 'Le fichier est vide.'],
  ['The file name says', "L'extension du fichier ne correspond pas à son contenu."],
  ['The file is larger than', 'Fichier trop volumineux.'],
  ['Unsupported file type', 'Type de fichier non accepté (PDF, DOCX, JPEG ou PNG).'],
];

const FIELD_MESSAGES: [RegExp, string][] = [
  [/must not be (blank|null|empty)/, 'obligatoire'],
  [/well-formed email/, 'adresse e-mail invalide'],
  [/size must be between (\d+) and (\d+)/, 'entre $1 et $2 caractères'],
  [/must match/, 'format invalide'],
];

export function translate(message: string): string | null {
  const hit = MESSAGES.find(([en]) => message.startsWith(en));
  return hit ? hit[1] : null;
}

function translateField(message: string): string {
  for (const [re, fr] of FIELD_MESSAGES) {
    if (re.test(message)) {
      return message.replace(re, fr).replace(/^.*?(obligatoire|adresse e-mail invalide|entre \d+ et \d+ caractères|format invalide).*$/, '$1');
    }
  }
  return 'valeur invalide';
}

const BY_STATUS: Record<number, string> = {
  0: 'Serveur injoignable. Vérifiez votre connexion.',
  400: 'Certaines informations sont invalides.',
  401: 'Session expirée. Reconnectez-vous.',
  403: "Vous n'avez pas le droit de faire cette action.",
  404: 'Élément introuvable.',
  409: "Action impossible dans l'état actuel.",
  413: 'Fichier trop volumineux.',
  415: 'Type de fichier non accepté (PDF, DOCX, JPEG ou PNG).',
  429: 'Trop de tentatives. Patientez un peu.',
  502: 'Service momentanément indisponible. Réessayez dans un instant.',
  503: 'Service momentanément indisponible. Réessayez dans un instant.',
  504: 'Le service met trop de temps à répondre. Réessayez dans un instant.',
};

/** A message for people from any failed call (uniform error body, or a network failure). */
export function errorMessage(err: unknown, fallback = 'Une erreur est survenue. Réessayez.'): string {
  if (!(err instanceof HttpErrorResponse)) {
    return fallback;
  }
  const body = err.error as Partial<ApiError> | string | null;
  if (body && typeof body === 'object') {
    if (body.fieldErrors?.length) {
      return body.fieldErrors.map((f) => `${f.field} : ${translateField(f.message)}`).join(' · ');
    }
    if (body.message) {
      const fr = translate(body.message);
      if (fr) {
        return fr;
      }
      console.warn(`API ${err.status}: ${body.message}`, body.requestId ?? '');
    }
  }
  return BY_STATUS[err.status] ?? fallback;
}
