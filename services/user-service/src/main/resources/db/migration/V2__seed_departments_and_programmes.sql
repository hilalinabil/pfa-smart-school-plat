-- Initial organisation. Codes are stable identifiers (also used as department scopes in role
-- assignments); names can be edited later. Adjust to the real university structure.

INSERT INTO department (code, name) VALUES
    ('scolarite', 'Service de scolarité'),
    ('info',      'Département informatique'),
    ('math',      'Département de mathématiques'),
    ('gc',        'Département génie civil');

INSERT INTO programme (code, name, department_code) VALUES
    ('ing-info',     'Cycle ingénieur - Génie informatique', 'info'),
    ('master-data',  'Master - Science des données',         'info'),
    ('lic-math',     'Licence - Mathématiques appliquées',   'math'),
    ('ing-gc',       'Cycle ingénieur - Génie civil',        'gc');
