-- Default categories (editable reference data, README §4.2). Not tied to any document:
-- administrators can add more through the API.
INSERT INTO category (code, name, description) VALUES
    ('reglements',             'Règlements',                'Règlements des études, des examens et de la vie universitaire'),
    ('examens-calendrier',     'Examens et calendrier',     'Calendrier universitaire, sessions d''examens et rattrapages'),
    ('inscription-procedures', 'Inscription et procédures', 'Inscription, réinscription et démarches administratives'),
    ('formations',             'Formations',                'Descriptifs des filières, programmes et modules'),
    ('vie-etudiante',          'Vie étudiante',             'Bibliothèque, bourses, logement, activités et services aux étudiants'),
    ('formulaires',            'Formulaires',               'Formulaires de demandes et modèles à remplir');
