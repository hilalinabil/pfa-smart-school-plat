export interface NavItem {
  label: string;
  icon: string;
  link: string;
  /** Shown if the user holds any of these (empty = everyone signed in). */
  anyOf: string[];
  exact?: boolean;
}

export const MAIN_NAV: NavItem[] = [
  { label: 'Accueil', icon: 'home', link: '/', anyOf: [], exact: true },
  { label: 'Assistant', icon: 'smart_toy', link: '/assistant', anyOf: ['assistant:use'] },
  { label: 'Documents', icon: 'description', link: '/documents', anyOf: ['document:read:public', 'document:read:restricted'] },
  {
    label: 'Demandes',
    icon: 'assignment',
    link: '/requests',
    anyOf: ['request:read:own', 'request:read:assigned', 'request:read:department', 'request:read:all'],
  },
  { label: 'Notifications', icon: 'notifications', link: '/notifications', anyOf: [] },
];

export const ADMIN_NAV: NavItem[] = [
  {
    label: 'Tableau de bord',
    icon: 'dashboard',
    link: '/admin',
    anyOf: ['user:read:all', 'request:read:all', 'request:read:department', 'audit:read:all'],
    exact: true,
  },
  { label: 'Utilisateurs', icon: 'group', link: '/admin/users', anyOf: ['user:read:all'] },
  { label: 'Rôles', icon: 'admin_panel_settings', link: '/admin/roles', anyOf: ['role:read'] },
  { label: 'Types de demandes', icon: 'category', link: '/admin/request-types', anyOf: ['platform:configure'] },
  { label: 'Catégories de documents', icon: 'folder', link: '/admin/categories', anyOf: ['document:update'] },
  { label: "Journal d'audit", icon: 'history', link: '/admin/audit', anyOf: ['audit:read:all', 'audit:read:department'] },
];
