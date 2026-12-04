-- Known suppliers, like a company's vendor list: the findMerchant tool looks them up.
-- 8 merchants that appear in the labelled dataset and 7 that do not, so the evals can measure
-- receipts with a catalogued merchant separately from the rest (a full catalogue would leak the answers).
CREATE TABLE merchants (
    tax_id   TEXT PRIMARY KEY, -- normalised: uppercase, no spaces or dashes
    name     TEXT NOT NULL,    -- the brand, as prompt v3 asks for it
    category TEXT NOT NULL     -- expense category (day 11 uses the same names)
);

INSERT INTO merchants (tax_id, name, category) VALUES
    -- In the dataset
    ('A28812618', 'IKEA', 'OFFICE_SUPPLIES'),
    ('A82018474', 'Movistar', 'OTHER'),
    ('A08109506', 'CINESA', 'OTHER'),
    ('B67282871', 'Glovo', 'MEALS'),
    ('B86509460', 'COSTCO WHOLESALE', 'OTHER'),
    ('B88400569', 'POPEYES', 'MEALS'),
    ('IE9827384L', 'Airbnb', 'ACCOMMODATION'),
    ('B44749869', 'Normal', 'OTHER'),
    -- Not in the dataset
    ('A46103834', 'Mercadona', 'OTHER'),
    ('A80298839', 'Repsol', 'FUEL'),
    ('A86868189', 'Renfe', 'TRANSPORT'),
    ('B65839649', 'Cabify', 'TRANSPORT'),
    ('A85850394', 'Iberia', 'TRANSPORT'),
    ('B65532764', 'Parclick', 'PARKING_TOLLS'),
    ('A78849676', 'Telepizza', 'MEALS');
