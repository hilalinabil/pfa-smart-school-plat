-- Default request types (editable by administrators with platform:configure).
-- Department codes match the sample data: "scolarite" (registrar's office); null = the
-- requester's department.
INSERT INTO request_type (code, label, description, handling_department, requires_attachment, sort_order, created_at, updated_at) VALUES
    ('attestation-scolarite', 'Attestation de scolarité',
     'Certificat attestant votre inscription pour l''année en cours.', 'scolarite', FALSE, 10, now(), now()),
    ('releve-notes', 'Relevé de notes',
     'Relevé officiel des notes d''un semestre ou d''une année.', 'scolarite', FALSE, 20, now(), now()),
    ('reclamation-note', 'Réclamation de note',
     'Contestation d''une note : précisez le module, l''évaluation et joignez votre copie si possible.', NULL, FALSE, 30, now(), now()),
    ('convention-stage', 'Convention de stage',
     'Signature d''une convention de stage : joignez la convention remplie par l''entreprise.', NULL, TRUE, 40, now(), now()),
    ('conge-academique', 'Congé académique',
     'Suspension temporaire des études : joignez les justificatifs.', 'scolarite', TRUE, 50, now(), now());
