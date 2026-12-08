-- Permission catalogue and default roles (README §8.1).
-- Permissions change only with the code that checks them (a new migration).
-- Roles below are seed data: administrators may edit, rename or delete them afterwards.

INSERT INTO permission (code, owning_service, description) VALUES
    -- Identity & Access
    ('role:read',                  'identity-service',     'View roles and their permissions'),
    ('role:manage',                'identity-service',     'Create, rename, delete roles and change their permissions'),
    ('role:assign',                'identity-service',     'Assign roles to users and revoke them'),
    ('account:manage',             'identity-service',     'Deactivate, reactivate accounts and resend activation links'),
    -- User Profile
    ('user:read:own',              'user-service',         'View one''s own profile'),
    ('user:update:own',            'user-service',         'Update one''s own profile'),
    ('user:read:all',              'user-service',         'Search and view every user profile'),
    ('user:create',                'user-service',         'Register new users'),
    ('user:update:all',            'user-service',         'Update any user profile'),
    -- Document
    ('document:read:public',       'document-service',     'Read public documents'),
    ('document:read:restricted',   'document-service',     'Read restricted documents'),
    ('document:upload',            'document-service',     'Upload documents'),
    ('document:update',            'document-service',     'Update document metadata and versions'),
    ('document:delete',            'document-service',     'Delete documents'),
    ('document:manage-access',     'document-service',     'Change document access rules'),
    -- Assistant
    ('assistant:use',              'assistant-service',    'Use the AI assistant'),
    -- Request
    ('request:create',             'request-service',      'Submit administrative requests'),
    ('request:read:own',           'request-service',      'View one''s own requests'),
    ('request:read:assigned',      'request-service',      'View requests assigned to oneself'),
    ('request:read:department',    'request-service',      'View requests of one''s department(s)'),
    ('request:read:all',           'request-service',      'View every request'),
    ('request:process',            'request-service',      'Change the status of requests one can see'),
    ('request:assign',             'request-service',      'Assign requests to staff'),
    ('request:comment',            'request-service',      'Comment on requests one can see'),
    -- Audit
    ('audit:read:department',      'audit-service',        'Read audit logs of one''s department(s)'),
    ('audit:read:all',             'audit-service',        'Read every audit log'),
    -- Reporting
    ('report:read:department',     'reporting-service',    'Read statistics of one''s department(s)'),
    ('report:read:all',            'reporting-service',    'Read every statistic'),
    -- Platform
    ('platform:configure',         'platform',             'Change platform settings and reference data');

-- Fixed IDs so other services and configuration (e.g. the bootstrap administrator) can refer to them.
INSERT INTO role (id, name, description, created_at, updated_at) VALUES
    ('a0000000-0000-4000-8000-000000000001', 'Étudiant',                'Student',                                  now(), now()),
    ('a0000000-0000-4000-8000-000000000002', 'Agent administratif',     'Administrative staff processing requests', now(), now()),
    ('a0000000-0000-4000-8000-000000000003', 'Responsable pédagogique', 'Academic manager of a department',         now(), now()),
    ('a0000000-0000-4000-8000-000000000004', 'Administrateur',          'Platform administrator',                   now(), now());

-- Étudiant
INSERT INTO role_permission (role_id, permission_code)
SELECT 'a0000000-0000-4000-8000-000000000001', code FROM permission WHERE code IN (
    'document:read:public', 'assistant:use',
    'user:read:own', 'user:update:own',
    'request:create', 'request:read:own', 'request:comment');

-- Agent administratif
INSERT INTO role_permission (role_id, permission_code)
SELECT 'a0000000-0000-4000-8000-000000000002', code FROM permission WHERE code IN (
    'document:read:public', 'assistant:use',
    'user:read:own', 'user:update:own',
    'request:read:assigned', 'request:process', 'request:comment');

-- Responsable pédagogique (department-scoped through the role assignment)
INSERT INTO role_permission (role_id, permission_code)
SELECT 'a0000000-0000-4000-8000-000000000003', code FROM permission WHERE code IN (
    'document:read:public', 'document:read:restricted', 'assistant:use',
    'user:read:own', 'user:update:own',
    'request:read:department', 'request:process', 'request:assign', 'request:comment',
    'document:upload', 'document:update', 'document:delete', 'document:manage-access',
    'report:read:department');

-- Administrateur
INSERT INTO role_permission (role_id, permission_code)
SELECT 'a0000000-0000-4000-8000-000000000004', code FROM permission WHERE code IN (
    'document:read:public', 'document:read:restricted', 'assistant:use',
    'user:read:own', 'user:update:own', 'user:read:all', 'user:create', 'user:update:all',
    'request:read:all', 'request:process', 'request:assign', 'request:comment',
    'document:upload', 'document:update', 'document:delete', 'document:manage-access',
    'audit:read:all', 'report:read:all',
    'role:read', 'role:manage', 'role:assign', 'account:manage',
    'platform:configure');
