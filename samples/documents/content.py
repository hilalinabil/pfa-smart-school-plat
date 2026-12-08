"""
Content of the sample documents (fictional "Université Exemple", French).

Everything here is invented for development and demonstrations. The facts are kept consistent
across documents (dates, rules, contacts) so that the AI assistant (Phases 5-6) can be tested on
questions whose answers are known. Contacts use the reserved ".example" domain.

Each document: file (relative path, extension decides the format), title, category, visibility,
department (or None), description, and blocks: ("h", heading) / ("p", paragraph) / ("li", item).
"""

UNIVERSITY = "Université Exemple"
NOTICE = "Document fictif créé pour le développement de la plateforme. Ne pas utiliser comme référence officielle."

DOCUMENTS = [
    # ------------------------------------------------------------------ règlements
    {
        "file": "reglements/reglement-des-examens.pdf",
        "title": "Règlement des examens 2026-2027",
        "category": "reglements",
        "visibility": "PUBLIC",
        "department": None,
        "description": "Organisation des sessions, validation des modules, rattrapage, fraude et réclamations.",
        "blocks": [
            ("h", "Article 1 - Champ d'application"),
            ("p", "Le présent règlement s'applique à tous les étudiants inscrits en licence, master et cycle "
                  "ingénieur de l'Université Exemple pour l'année universitaire 2026-2027."),
            ("h", "Article 2 - Sessions d'examens"),
            ("p", "Chaque semestre comporte une session normale et une session de rattrapage. La session normale "
                  "du semestre 1 se déroule du 11 au 22 janvier 2027 et celle du semestre 2 du 7 au 18 juin 2027. "
                  "La session de rattrapage des deux semestres a lieu du 5 au 16 juillet 2027."),
            ("h", "Article 3 - Validation d'un module"),
            ("p", "Un module est validé lorsque la note finale est supérieure ou égale à 10 sur 20. La note finale "
                  "combine le contrôle continu (40 %) et l'examen final (60 %), sauf indication contraire dans le "
                  "descriptif du module."),
            ("p", "Un semestre est validé lorsque tous ses modules sont validés, ou par compensation lorsque la "
                  "moyenne du semestre est supérieure ou égale à 10 et qu'aucune note de module n'est inférieure à 7."),
            ("h", "Article 4 - Rattrapage"),
            ("p", "L'étudiant dont la note finale d'un module est comprise entre 5 et 10 est autorisé à passer "
                  "l'examen de rattrapage de ce module. Une note inférieure à 5 entraîne l'obligation de suivre de "
                  "nouveau le module l'année suivante."),
            ("p", "Après le rattrapage, la note retenue est la meilleure des deux notes, plafonnée à 10 sur 20."),
            ("h", "Article 5 - Absences"),
            ("p", "Toute absence à un examen doit être justifiée auprès du service de scolarité dans un délai de "
                  "48 heures. Une absence non justifiée entraîne la note de 0 pour l'épreuve concernée."),
            ("h", "Article 6 - Fraude"),
            ("p", "Toute tentative de fraude est signalée au conseil de discipline. Les téléphones et montres "
                  "connectées doivent être éteints et rangés dans les sacs pendant les épreuves."),
            ("h", "Article 7 - Réclamations"),
            ("p", "Les résultats sont publiés sur l'espace étudiant. Une réclamation sur une note peut être déposée "
                  "dans un délai de 5 jours ouvrables après la publication, à l'aide du formulaire de réclamation "
                  "de note, auprès du service de scolarité."),
        ],
    },
    {
        "file": "reglements/charte-vie-universitaire.docx",
        "title": "Charte de la vie universitaire",
        "category": "reglements",
        "visibility": "PUBLIC",
        "department": None,
        "description": "Droits et devoirs des étudiants, respect des locaux, usage du numérique.",
        "blocks": [
            ("h", "Préambule"),
            ("p", "La charte rappelle les règles de vie commune au sein de l'Université Exemple. Elle s'applique à "
                  "tous les usagers des campus : étudiants, enseignants et personnels."),
            ("h", "Droits des étudiants"),
            ("li", "Accéder aux informations sur leur scolarité et à leurs notes."),
            ("li", "Être représentés dans les conseils de l'université."),
            ("li", "Bénéficier d'un environnement d'études respectueux et sans discrimination."),
            ("h", "Devoirs des étudiants"),
            ("li", "Respecter les horaires et l'assiduité : la présence aux travaux dirigés et aux travaux "
                   "pratiques est obligatoire."),
            ("li", "Respecter les locaux et le matériel mis à disposition."),
            ("li", "Présenter la carte d'étudiant à toute demande du personnel."),
            ("h", "Usage du numérique"),
            ("p", "Chaque étudiant dispose d'un compte personnel sur la plateforme. Le mot de passe ne doit jamais "
                  "être communiqué. Toute utilisation frauduleuse d'un compte est passible de sanctions."),
        ],
    },
    # ------------------------------------------------------------------ examens et calendrier
    {
        "file": "examens-calendrier/calendrier-universitaire-2026-2027.pdf",
        "title": "Calendrier universitaire 2026-2027",
        "category": "examens-calendrier",
        "visibility": "PUBLIC",
        "department": None,
        "description": "Dates de rentrée, vacances, sessions d'examens et délibérations.",
        "blocks": [
            ("h", "Semestre 1"),
            ("li", "Réinscriptions en ligne : du 1er au 25 septembre 2026."),
            ("li", "Rentrée universitaire : lundi 14 septembre 2026."),
            ("li", "Vacances d'automne : du 31 octobre au 8 novembre 2026."),
            ("li", "Vacances de fin d'année : du 19 décembre 2026 au 3 janvier 2027."),
            ("li", "Session normale du semestre 1 : du 11 au 22 janvier 2027."),
            ("h", "Semestre 2"),
            ("li", "Début des cours du semestre 2 : lundi 1er février 2027."),
            ("li", "Vacances de printemps : du 27 mars au 4 avril 2027."),
            ("li", "Session normale du semestre 2 : du 7 au 18 juin 2027."),
            ("li", "Délibérations de la session normale : 28 juin 2027."),
            ("h", "Rattrapage et fin d'année"),
            ("li", "Session de rattrapage (semestres 1 et 2) : du 5 au 16 juillet 2027."),
            ("li", "Délibérations finales : 23 juillet 2027."),
            ("li", "Fermeture administrative estivale : du 26 juillet au 22 août 2027."),
        ],
    },
    {
        "file": "examens-calendrier/modalites-du-rattrapage.docx",
        "title": "Modalités de la session de rattrapage",
        "category": "examens-calendrier",
        "visibility": "PUBLIC",
        "department": None,
        "description": "Qui peut passer le rattrapage, inscription, calcul de la note.",
        "blocks": [
            ("h", "Conditions"),
            ("p", "Peuvent se présenter au rattrapage les étudiants dont la note finale d'un module est comprise "
                  "entre 5 et 10 sur 20 à la session normale."),
            ("h", "Inscription"),
            ("p", "L'inscription au rattrapage est automatique pour les modules concernés. La convocation est "
                  "disponible sur l'espace étudiant au plus tard le 30 juin 2027."),
            ("h", "Calcul de la note"),
            ("p", "Le contrôle continu n'est pas repris : seule la note de l'examen de rattrapage est prise en compte. "
                  "La note retenue est la meilleure des deux notes (session normale ou rattrapage), plafonnée à 10."),
            ("h", "Absence"),
            ("p", "Un étudiant absent au rattrapage conserve la note obtenue à la session normale."),
        ],
    },
    {
        "file": "examens-calendrier/planning-surveillances-departement-info.txt",
        "title": "Planning des surveillances - Département informatique",
        "category": "examens-calendrier",
        "visibility": "RESTRICTED",
        "department": "info",
        "description": "Répartition des surveillances de la session de janvier 2027 (enseignants du département).",
        "blocks": [
            ("p", "Document interne au département informatique. Ne pas diffuser aux étudiants."),
            ("h", "Principes"),
            ("li", "Chaque enseignant assure au minimum 4 surveillances par session."),
            ("li", "Deux surveillants par salle de 40 places, trois pour l'amphithéâtre A."),
            ("li", "Les échanges de surveillance se font par courriel à surveillances.info@univ-exemple.example "
                   "au plus tard 72 heures avant l'épreuve."),
            ("h", "Session de janvier 2027 (extrait)"),
            ("li", "11 janvier, 9 h - Algorithmique avancée - Amphi A - Pr. Benali, Dr. Moreau, Dr. Haddad."),
            ("li", "12 janvier, 14 h - Bases de données - Salle B12 - Dr. Laurent, Dr. Ait Ouali."),
            ("li", "14 janvier, 9 h - Réseaux - Salle B14 - Pr. Kettani, Dr. Moreau."),
            ("li", "18 janvier, 9 h - Génie logiciel - Amphi A - Dr. Haddad, Dr. Laurent, Pr. Benali."),
        ],
    },
    # ------------------------------------------------------------------ inscription et procédures
    {
        "file": "inscription-procedures/procedure-de-reinscription.pdf",
        "title": "Procédure de réinscription 2026-2027",
        "category": "inscription-procedures",
        "visibility": "PUBLIC",
        "department": None,
        "description": "Étapes, pièces à fournir, droits d'inscription et cas particuliers.",
        "blocks": [
            ("h", "Calendrier"),
            ("p", "La réinscription se fait en ligne du 1er au 25 septembre 2026. Après cette date, une "
                  "réinscription tardive reste possible jusqu'au 9 octobre 2026 avec une majoration de 200 dirhams."),
            ("h", "Étapes"),
            ("li", "Se connecter à l'espace étudiant avec son adresse institutionnelle."),
            ("li", "Vérifier et mettre à jour ses informations personnelles (téléphone, adresse)."),
            ("li", "Choisir les modules optionnels du semestre, le cas échéant."),
            ("li", "Régler les droits d'inscription de 800 dirhams (paiement en ligne ou à l'agence bancaire)."),
            ("li", "Télécharger le certificat de scolarité une fois le paiement validé."),
            ("h", "Pièces à fournir"),
            ("p", "Aucune pièce n'est demandée pour une réinscription simple. Les boursiers doivent déposer "
                  "l'attestation de bourse de l'année en cours."),
            ("h", "Cas particuliers"),
            ("p", "Les étudiants ayant un ou plusieurs modules non validés doivent se réinscrire dans ces modules. "
                  "Les demandes de changement de filière suivent une procédure distincte, examinée par la "
                  "commission pédagogique avant le 30 septembre 2026."),
            ("h", "Contact"),
            ("p", "Service de scolarité : bâtiment administratif, guichets 1 à 4, du lundi au vendredi de 8 h 30 "
                  "à 16 h 30. Courriel : scolarite@univ-exemple.example."),
        ],
    },
    {
        "file": "inscription-procedures/demande-de-releve-de-notes.txt",
        "title": "Demander un relevé de notes",
        "category": "inscription-procedures",
        "visibility": "PUBLIC",
        "department": None,
        "description": "Délais et démarches pour obtenir un relevé de notes ou une attestation de réussite.",
        "blocks": [
            ("h", "Relevé de notes"),
            ("p", "Le relevé de notes semestriel est disponible sur l'espace étudiant deux semaines après les "
                  "délibérations. Une version signée et cachetée peut être demandée au service de scolarité."),
            ("h", "Démarche pour une version signée"),
            ("li", "Déposer une demande via la plateforme (type de demande : relevé de notes)."),
            ("li", "Indiquer le semestre et le nombre d'exemplaires (3 au maximum)."),
            ("li", "Délai de traitement : 5 jours ouvrables."),
            ("li", "Retrait au guichet 2 sur présentation de la carte d'étudiant, ou envoi par courrier sur demande."),
            ("h", "Attestation de réussite"),
            ("p", "L'attestation de réussite est délivrée après la délibération finale (23 juillet 2027 pour "
                  "l'année en cours). Le diplôme définitif est disponible environ six mois plus tard."),
        ],
    },
    {
        "file": "inscription-procedures/procedure-interne-traitement-des-dossiers.docx",
        "title": "Procédure interne de traitement des dossiers",
        "category": "inscription-procedures",
        "visibility": "RESTRICTED",
        "department": "scolarite",
        "description": "Circuit interne des demandes étudiantes au service de scolarité (agents).",
        "blocks": [
            ("p", "Document interne réservé aux agents du service de scolarité."),
            ("h", "Réception et affectation"),
            ("p", "Chaque demande déposée sur la plateforme est affectée automatiquement au guichet compétent. "
                  "Le responsable du service réaffecte les demandes en attente depuis plus de 3 jours ouvrables."),
            ("h", "Délais cibles"),
            ("li", "Certificat de scolarité : 1 jour ouvrable."),
            ("li", "Relevé de notes signé : 5 jours ouvrables."),
            ("li", "Réclamation de note : transmission à l'enseignant sous 2 jours, réponse sous 10 jours."),
            ("li", "Demande de congé académique : avis de la commission sous 15 jours."),
            ("h", "Vérifications"),
            ("p", "Avant toute délivrance, l'agent vérifie l'identité de l'étudiant, la situation financière "
                  "(droits réglés) et l'absence de blocage administratif. Les documents signés sont enregistrés "
                  "dans le registre de délivrance."),
            ("h", "Escalade"),
            ("p", "Les cas litigieux sont transmis au responsable pédagogique de la filière concernée."),
        ],
    },
    # ------------------------------------------------------------------ formations
    {
        "file": "formations/cycle-ingenieur-genie-informatique.pdf",
        "title": "Cycle ingénieur - Génie informatique",
        "category": "formations",
        "visibility": "PUBLIC",
        "department": "info",
        "description": "Objectifs, organisation sur 3 ans, modules principaux et stages.",
        "blocks": [
            ("h", "Présentation"),
            ("p", "Le cycle ingénieur en génie informatique forme en trois ans des ingénieurs capables de "
                  "concevoir, développer et exploiter des systèmes logiciels. Il est rattaché au département "
                  "informatique."),
            ("h", "Admission"),
            ("p", "Admission sur concours après deux années de classes préparatoires ou sur dossier après un "
                  "diplôme bac+2 scientifique. Capacité d'accueil : 60 étudiants par promotion."),
            ("h", "Organisation"),
            ("li", "1re année : algorithmique avancée, bases de données, réseaux, mathématiques pour l'ingénieur."),
            ("li", "2e année : génie logiciel, systèmes distribués, sécurité informatique, intelligence artificielle."),
            ("li", "3e année : options (science des données, cloud et DevOps, cybersécurité) et projet de fin d'études."),
            ("h", "Stages"),
            ("p", "Stage d'initiation de 4 semaines en 1re année, stage technique de 8 semaines en 2e année et "
                  "projet de fin d'études de 4 à 6 mois en 3e année."),
            ("h", "Responsable"),
            ("p", "Responsable pédagogique : Pr. Benali, département informatique. "
                  "Courriel : ing-info@univ-exemple.example."),
        ],
    },
    {
        "file": "formations/master-science-des-donnees.docx",
        "title": "Master - Science des données",
        "category": "formations",
        "visibility": "PUBLIC",
        "department": "info",
        "description": "Programme du master en deux ans, prérequis et débouchés.",
        "blocks": [
            ("h", "Objectifs"),
            ("p", "Le master forme des spécialistes de l'analyse de données, de l'apprentissage automatique et "
                  "de l'ingénierie des données."),
            ("h", "Prérequis"),
            ("p", "Licence en informatique, mathématiques appliquées ou statistiques. Bonnes bases en programmation "
                  "Python et en algèbre linéaire."),
            ("h", "Programme"),
            ("li", "M1 : statistiques avancées, apprentissage automatique, bases de données massives, visualisation."),
            ("li", "M2 : apprentissage profond, traitement automatique des langues, éthique et droit des données, "
                   "stage de 6 mois."),
            ("h", "Débouchés"),
            ("p", "Data scientist, ingénieur données, analyste décisionnel, poursuite en doctorat."),
        ],
    },
    {
        "file": "formations/licence-mathematiques-appliquees.pdf",
        "title": "Licence - Mathématiques appliquées",
        "category": "formations",
        "visibility": "PUBLIC",
        "department": "math",
        "description": "Parcours en trois ans, modules et poursuites d'études.",
        "blocks": [
            ("h", "Présentation"),
            ("p", "La licence de mathématiques appliquées du département de mathématiques propose une formation "
                  "solide en analyse, algèbre, probabilités et calcul scientifique."),
            ("h", "Parcours"),
            ("li", "L1 : analyse 1 et 2, algèbre linéaire, introduction à la programmation."),
            ("li", "L2 : probabilités, analyse numérique, optimisation, programmation scientifique."),
            ("li", "L3 : statistiques, recherche opérationnelle, modélisation, projet tutoré."),
            ("h", "Poursuite d'études"),
            ("p", "Master de science des données, master de mathématiques, écoles d'ingénieurs sur titre."),
        ],
    },
    {
        "file": "formations/guide-enseignant-departement-info.txt",
        "title": "Guide de l'enseignant - Département informatique",
        "category": "formations",
        "visibility": "RESTRICTED",
        "department": "info",
        "description": "Saisie des notes, salles, encadrement des projets (enseignants du département).",
        "blocks": [
            ("p", "Document interne destiné aux enseignants du département informatique."),
            ("h", "Saisie des notes"),
            ("p", "Les notes de contrôle continu sont saisies sur la plateforme au plus tard 3 jours avant le "
                  "début de la session d'examens. Les notes d'examen sont saisies dans les 10 jours suivant "
                  "l'épreuve. Toute modification après délibération nécessite l'accord du responsable de filière."),
            ("h", "Réservation des salles"),
            ("p", "Les salles B10 à B16 et les laboratoires L1 à L4 se réservent auprès du secrétariat du "
                  "département, au moins une semaine à l'avance."),
            ("h", "Encadrement des projets"),
            ("p", "Chaque enseignant encadre au plus 6 projets de fin d'études par an. Les sujets sont déposés "
                  "avant le 15 novembre 2026 et validés par la commission pédagogique."),
        ],
    },
    # ------------------------------------------------------------------ vie étudiante
    {
        "file": "vie-etudiante/guide-de-la-bibliotheque.txt",
        "title": "Guide de la bibliothèque universitaire",
        "category": "vie-etudiante",
        "visibility": "PUBLIC",
        "department": None,
        "encoding": "windows-1252",
        "description": "Horaires, prêt, ressources numériques et salles de travail.",
        "blocks": [
            ("h", "Horaires"),
            ("p", "La bibliothèque centrale est ouverte du lundi au vendredi de 8 h à 20 h et le samedi de 9 h "
                  "à 13 h. Pendant les sessions d'examens, elle ferme à 22 h du lundi au vendredi."),
            ("h", "Prêt"),
            ("li", "Licence : 4 documents pour 15 jours."),
            ("li", "Master et cycle ingénieur : 6 documents pour 21 jours."),
            ("li", "Un prêt peut être prolongé une fois, en ligne, si le document n'est pas réservé."),
            ("li", "Retard : suspension du prêt d'un jour par jour de retard."),
            ("h", "Ressources numériques"),
            ("p", "Les bases de données et revues en ligne sont accessibles depuis le campus et, à distance, avec "
                  "le compte de la plateforme."),
            ("h", "Salles de travail en groupe"),
            ("p", "Huit salles de 6 places se réservent en ligne, pour 2 heures maximum par jour et par groupe."),
        ],
    },
    {
        "file": "vie-etudiante/bourses-et-aides-sociales.pdf",
        "title": "Bourses et aides sociales",
        "category": "vie-etudiante",
        "visibility": "PUBLIC",
        "department": None,
        "description": "Bourses au mérite, aides d'urgence et calendrier des demandes.",
        "blocks": [
            ("h", "Bourse au mérite"),
            ("p", "Attribuée aux étudiants ayant obtenu une moyenne annuelle supérieure ou égale à 14 sur 20 et "
                  "validé leur année en session normale. Montant : 6 000 dirhams par an, versés en deux fois."),
            ("h", "Aide sociale d'urgence"),
            ("p", "Aide ponctuelle pour un étudiant confronté à une difficulté financière imprévue. La demande est "
                  "étudiée par la commission sociale, qui se réunit chaque mois."),
            ("h", "Calendrier"),
            ("li", "Dépôt des demandes de bourse au mérite : du 1er au 31 octobre 2026."),
            ("li", "Publication des résultats : 30 novembre 2026."),
            ("li", "Aide d'urgence : demande possible toute l'année."),
            ("h", "Contact"),
            ("p", "Service de la vie étudiante, bâtiment C, bureau 4. Courriel : vie-etudiante@univ-exemple.example."),
        ],
    },
    {
        "file": "vie-etudiante/logement-etudiant.docx",
        "title": "Logement étudiant",
        "category": "vie-etudiante",
        "visibility": "PUBLIC",
        "department": None,
        "description": "Résidence universitaire : places, critères, loyers et dépôt des demandes.",
        "blocks": [
            ("h", "Résidence universitaire"),
            ("p", "La résidence du campus propose 420 chambres individuelles. Loyer mensuel : 450 dirhams, charges "
                  "comprises."),
            ("h", "Critères d'attribution"),
            ("li", "Éloignement du domicile familial."),
            ("li", "Situation sociale."),
            ("li", "Résultats universitaires pour les étudiants déjà inscrits."),
            ("h", "Dépôt des demandes"),
            ("p", "Les demandes se font en ligne du 1er juillet au 31 août 2027 pour l'année 2027-2028. Les "
                  "résultats sont publiés le 7 septembre."),
        ],
    },
    # ------------------------------------------------------------------ formulaires
    {
        "file": "formulaires/formulaire-demande-de-conge-academique.docx",
        "title": "Formulaire de demande de congé académique",
        "category": "formulaires",
        "visibility": "PUBLIC",
        "department": None,
        "description": "Interruption temporaire des études : formulaire à compléter et pièces justificatives.",
        "blocks": [
            ("p", "À déposer au service de scolarité au plus tard le 31 octobre 2026 pour le semestre 1, ou le "
                  "15 mars 2027 pour le semestre 2."),
            ("h", "Identité de l'étudiant"),
            ("p", "Nom : ______________________   Prénom : ______________________"),
            ("p", "Numéro d'étudiant : ______________   Filière : ______________________"),
            ("h", "Demande"),
            ("p", "Période demandée : [ ] semestre 1   [ ] semestre 2   [ ] année complète"),
            ("p", "Motif (santé, raisons familiales, professionnelles ou autres) : ______________________"),
            ("h", "Pièces justificatives"),
            ("li", "Certificat médical, attestation d'employeur ou tout document justifiant le motif."),
            ("li", "Copie de la carte d'étudiant."),
            ("p", "Le congé académique est accordé pour un an au maximum sur l'ensemble du cursus. La décision est "
                  "notifiée par la commission pédagogique dans un délai de 15 jours."),
            ("p", "Date et signature de l'étudiant : ______________________"),
        ],
    },
    {
        "file": "formulaires/formulaire-reclamation-de-note.pdf",
        "title": "Formulaire de réclamation de note",
        "category": "formulaires",
        "visibility": "PUBLIC",
        "department": None,
        "description": "Contestation d'une note dans les 5 jours ouvrables suivant la publication.",
        "blocks": [
            ("p", "À déposer dans un délai de 5 jours ouvrables après la publication des résultats (article 7 du "
                  "règlement des examens)."),
            ("h", "Étudiant"),
            ("p", "Nom et prénom : ______________________   Numéro d'étudiant : ______________"),
            ("h", "Épreuve concernée"),
            ("p", "Module : ______________________   Session : [ ] normale   [ ] rattrapage"),
            ("p", "Note obtenue : ______ / 20"),
            ("h", "Motif de la réclamation"),
            ("p", "[ ] erreur de report de note   [ ] demande de consultation de copie   [ ] autre"),
            ("p", "Précisions : ______________________________________________"),
            ("p", "La réclamation est transmise à l'enseignant responsable du module. La réponse est communiquée "
                  "dans un délai de 10 jours ouvrables."),
        ],
    },
]

# A PDF that contains only an image (like a bad scan): no extractable text. Uploads fine, but the
# Ingestion Worker (Phase 5) should report DocumentProcessingFailed for it.
SCANNED = {
    "file": "formulaires/attestation-scannee.pdf",
    "title": "Attestation scannée (sans texte)",
    "category": "formulaires",
    "visibility": "PUBLIC",
    "department": None,
    "description": "Exemple de document numérisé sans texte extractible : l'indexation doit échouer.",
}
