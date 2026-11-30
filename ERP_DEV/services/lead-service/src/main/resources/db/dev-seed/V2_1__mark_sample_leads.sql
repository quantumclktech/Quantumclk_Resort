-- DEV ONLY (D-142, D-211): the V1.1 seed leads are sample data. Marked so they show a SAMPLE chip and
-- never count in KPIs outside dev. Loaded only when LEAD_FLYWAY_LOCATIONS includes classpath:db/dev-seed.
UPDATE lead SET is_sample = true WHERE public_reference LIKE 'GH-INQ-%';
