-- PostgreSQL. Après démarrage de la nouvelle API. Simulation par défaut.
BEGIN ISOLATION LEVEL REPEATABLE READ;
SET LOCAL lock_timeout = '3s';
SET LOCAL statement_timeout = '60s';

SELECT current_database(), current_user;
SELECT id, nom, sens, impact_benefice FROM categories_depenses ORDER BY nom;

-- Les opérations sans catégorie connue restent comptées selon leur sens.
SELECT d.categorie, d.sens, count(*) AS lignes, sum(d.montant) AS montant
FROM depenses d
WHERE d.validee AND d.annulee_le IS NULL
  AND (d.sens IS NULL OR NOT EXISTS (
      SELECT FROM categories_depenses c WHERE lower(c.nom) = lower(trim(d.categorie))))
GROUP BY d.categorie, d.sens;

-- Reprise de secours uniquement si l'initialisation n'a pas renseigné ces lignes.
UPDATE categories_depenses
SET impact_benefice = lower(nom) NOT IN ('apport caisse', 'remboursement'), updated_at = now()
WHERE impact_benefice IS NULL
RETURNING id, nom, impact_benefice;

-- Comparaison à données identiques, sans toucher aux écritures ni aux caisses.
WITH lignes AS (
    SELECT agence_id, date_trunc('month', date_heure)::date AS mois,
           commission AS ancien, CASE WHEN validee THEN commission ELSE 0 END AS nouveau
    FROM restitutions
    UNION ALL
    SELECT d.agence_id, date_trunc('month', d.date_depense)::date, -d.montant,
           CASE WHEN EXISTS (
               SELECT FROM categories_depenses c
               WHERE lower(c.nom) = lower(trim(d.categorie)) AND NOT c.impact_benefice
           ) THEN 0 WHEN d.sens = 'ENTREE' THEN d.montant ELSE -d.montant END
    FROM depenses d WHERE d.validee AND d.annulee_le IS NULL
)
SELECT agence_id, mois, sum(ancien) AS ancienne_formule, sum(nouveau) AS resultat_corrige,
       sum(nouveau - ancien) AS ecart
FROM lignes GROUP BY agence_id, mois ORDER BY mois DESC, agence_id;

ROLLBACK;
