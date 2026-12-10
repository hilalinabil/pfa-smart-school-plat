import { Routes } from '@angular/router';

import { permissionGuard, signedInGuard, signedOutGuard } from './core/auth/guards';
import { Shell } from './layout/shell';

const DOCUMENT_READ = ['document:read:public', 'document:read:restricted'];
const REQUEST_READ = ['request:read:own', 'request:read:assigned', 'request:read:department', 'request:read:all'];

export const routes: Routes = [
  // Public pages (links in the activation and reset emails: ACTIVATION_LINK_BASE_URL, PASSWORD_RESET_LINK_BASE_URL)
  {
    path: 'login',
    canActivate: [signedOutGuard],
    loadComponent: () => import('./pages/auth/login').then((m) => m.LoginPage),
    title: 'Connexion',
  },
  {
    path: 'activate',
    loadComponent: () => import('./pages/auth/set-password').then((m) => m.SetPasswordPage),
    data: { mode: 'activate' },
    title: 'Activer mon compte',
  },
  {
    path: 'reset-password',
    loadComponent: () => import('./pages/auth/set-password').then((m) => m.SetPasswordPage),
    data: { mode: 'reset' },
    title: 'Nouveau mot de passe',
  },
  {
    path: 'forgot-password',
    canActivate: [signedOutGuard],
    loadComponent: () => import('./pages/auth/forgot-password').then((m) => m.ForgotPasswordPage),
    title: 'Mot de passe oublié',
  },
  {
    path: '',
    component: Shell,
    canActivate: [signedInGuard],
    children: [
      { path: '', loadComponent: () => import('./pages/home/home').then((m) => m.HomePage), title: 'Accueil' },
      {
        path: 'assistant',
        canMatch: [permissionGuard],
        data: { anyOf: ['assistant:use'] },
        loadComponent: () => import('./pages/assistant/assistant').then((m) => m.AssistantPage),
        title: 'Assistant',
      },
      {
        path: 'assistant/:conversationId',
        canMatch: [permissionGuard],
        data: { anyOf: ['assistant:use'] },
        loadComponent: () => import('./pages/assistant/assistant').then((m) => m.AssistantPage),
        title: 'Assistant',
      },
      {
        path: 'documents',
        canMatch: [permissionGuard],
        data: { anyOf: DOCUMENT_READ },
        loadComponent: () => import('./pages/documents/document-list').then((m) => m.DocumentListPage),
        title: 'Documents',
      },
      {
        path: 'documents/:id',
        canMatch: [permissionGuard],
        data: { anyOf: DOCUMENT_READ },
        loadComponent: () => import('./pages/documents/document-detail').then((m) => m.DocumentDetailPage),
        title: 'Document',
      },
      {
        path: 'requests',
        canMatch: [permissionGuard],
        data: { anyOf: REQUEST_READ },
        loadComponent: () => import('./pages/requests/request-list').then((m) => m.RequestListPage),
        title: 'Demandes',
      },
      {
        path: 'requests/new',
        canMatch: [permissionGuard],
        data: { anyOf: ['request:create'] },
        loadComponent: () => import('./pages/requests/request-new').then((m) => m.RequestNewPage),
        title: 'Nouvelle demande',
      },
      {
        path: 'requests/:id',
        canMatch: [permissionGuard],
        data: { anyOf: REQUEST_READ },
        loadComponent: () => import('./pages/requests/request-detail').then((m) => m.RequestDetailPage),
        title: 'Demande',
      },
      {
        path: 'notifications',
        loadComponent: () => import('./pages/notifications/notifications').then((m) => m.NotificationsPage),
        title: 'Notifications',
      },
      {
        path: 'profile',
        loadComponent: () => import('./pages/profile/profile').then((m) => m.ProfilePage),
        title: 'Mon profil',
      },
      {
        path: 'admin',
        children: [
          {
            path: '',
            canMatch: [permissionGuard],
            data: { anyOf: ['user:read:all', 'request:read:all', 'request:read:department', 'audit:read:all'] },
            loadComponent: () => import('./pages/admin/dashboard').then((m) => m.DashboardPage),
            title: 'Tableau de bord',
          },
          {
            path: 'users',
            canMatch: [permissionGuard],
            data: { anyOf: ['user:read:all'] },
            loadComponent: () => import('./pages/admin/users').then((m) => m.UsersPage),
            title: 'Utilisateurs',
          },
          {
            path: 'users/:id',
            canMatch: [permissionGuard],
            data: { anyOf: ['user:read:all'] },
            loadComponent: () => import('./pages/admin/user-detail').then((m) => m.UserDetailPage),
            title: 'Utilisateur',
          },
          {
            path: 'roles',
            canMatch: [permissionGuard],
            data: { anyOf: ['role:read'] },
            loadComponent: () => import('./pages/admin/roles').then((m) => m.RolesPage),
            title: 'Rôles',
          },
          {
            path: 'request-types',
            canMatch: [permissionGuard],
            data: { anyOf: ['platform:configure'] },
            loadComponent: () => import('./pages/admin/request-types').then((m) => m.RequestTypesPage),
            title: 'Types de demandes',
          },
          {
            path: 'categories',
            canMatch: [permissionGuard],
            data: { anyOf: ['document:update'] },
            loadComponent: () => import('./pages/admin/categories').then((m) => m.CategoriesPage),
            title: 'Catégories de documents',
          },
          {
            path: 'audit',
            canMatch: [permissionGuard],
            data: { anyOf: ['audit:read:all', 'audit:read:department'] },
            loadComponent: () => import('./pages/admin/audit').then((m) => m.AuditPage),
            title: "Journal d'audit",
          },
        ],
      },
      {
        path: 'forbidden',
        loadComponent: () => import('./pages/misc/forbidden').then((m) => m.ForbiddenPage),
        title: 'Accès refusé',
      },
      {
        path: '**',
        loadComponent: () => import('./pages/misc/not-found').then((m) => m.NotFoundPage),
        title: 'Page introuvable',
      },
    ],
  },
];
