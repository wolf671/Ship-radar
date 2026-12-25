--liquibase formatted sql

--changeset shipradar:0012-1 context:demo
--comment: Demo ports. Coordinates from IMF PortWatch, see docs/DATA_SOURCES.md.
INSERT INTO port (locode, name, country, lat, lon, portwatch_id, is_demo_focus, source) VALUES
    ('INNSA', 'Nhava Sheva', 'IN', 18.91732, 72.93965, 'port776', true, 'IMF PortWatch'),
    ('INMUN', 'Mundra', 'IN', 22.76297, 69.62202, 'port777', true, 'IMF PortWatch'),
    ('INMAA', 'Chennai', 'IN', 13.10047, 80.29425, 'port235', true, 'IMF PortWatch'),
    ('LKCMB', 'Colombo', 'LK', 6.94998, 79.83979, 'port254', true, 'IMF PortWatch'),
    ('FIHEL', 'Helsinki', 'FI', 60.18586, 25.04679, 'port460', true, 'IMF PortWatch'),
    ('FIKTK', 'Kotka', 'FI', 60.46242, 26.92644, 'port597', true, 'IMF PortWatch'),
    ('FIHMN', 'Hamina', 'FI', 60.53317, 27.16310, 'port448', true, 'IMF PortWatch'),
    ('FITKU', 'Turku', 'FI', 60.44475, 22.18747, 'port368', true, 'IMF PortWatch'),
    ('FIRAU', 'Rauma', 'FI', 61.12113, 21.46093, 'port1092', true, 'IMF PortWatch'),
    ('SGSIN', 'Singapore', 'SG', 1.27199, 103.70748, 'port1201', true, 'IMF PortWatch'),
    ('AEJEA', 'Jebel Ali', 'AE', 24.99942, 55.07782, 'port744', true, 'IMF PortWatch'),
    ('OMSLL', 'Salalah', 'OM', 16.94229, 54.00832, 'port746', true, 'IMF PortWatch')
ON CONFLICT DO NOTHING;
--rollback DELETE FROM port WHERE locode IN ('INNSA', 'INMUN', 'INMAA', 'LKCMB', 'FIHEL', 'FIKTK', 'FIHMN', 'FITKU', 'FIRAU', 'SGSIN', 'AEJEA', 'OMSLL');

--changeset shipradar:0012-2 context:demo
--comment: Demo chokepoints. Centres from IMF PortWatch, radii are our own estimates.
INSERT INTO chokepoint (id, name, portwatch_id, lat, lon, radius_km, source) VALUES
    ('hormuz', 'Strait of Hormuz', 'chokepoint6', 26.29685, 56.85984, 60, 'IMF PortWatch, radius estimated'),
    ('bab_el_mandeb', 'Bab el-Mandeb', 'chokepoint4', 12.78860, 43.34954, 50, 'IMF PortWatch, radius estimated'),
    ('malacca', 'Strait of Malacca', 'chokepoint5', 1.51695, 102.66511, 100, 'IMF PortWatch, radius estimated'),
    ('suez', 'Suez Canal', 'chokepoint1', 30.59335, 32.43688, 90, 'IMF PortWatch, radius estimated'),
    ('gibraltar', 'Strait of Gibraltar', 'chokepoint8', 35.94227, -5.75490, 40, 'IMF PortWatch, radius estimated'),
    ('danish_straits', 'Danish Straits (Oresund)', 'chokepoint10', 55.50784, 12.85079, 60, 'IMF PortWatch, radius estimated')
ON CONFLICT DO NOTHING;
--rollback DELETE FROM chokepoint WHERE id IN ('hormuz', 'bab_el_mandeb', 'malacca', 'suez', 'gibraltar', 'danish_straits');

--changeset shipradar:0012-3 context:demo
--comment: One made-up rectangle at sea per demo port. These are not official anchorages.
INSERT INTO anchorage (port_locode, name, geom, source)
SELECT locode, 'Approximate anchorage', ST_MakeEnvelope(west, south, east, north, 4326)::geography, 'Approximate rectangle for the demo'
FROM (VALUES
    ('INNSA', 72.70, 18.80, 72.80, 18.90),
    ('INMUN', 69.55, 22.60, 69.70, 22.68),
    ('INMAA', 80.33, 13.05, 80.42, 13.15),
    ('LKCMB', 79.70, 6.92, 79.80, 7.02),
    ('FIHEL', 24.90, 60.05, 25.05, 60.11),
    ('FIKTK', 26.90, 60.30, 27.05, 60.37),
    ('FIHMN', 27.10, 60.38, 27.22, 60.44),
    ('FITKU', 21.98, 60.28, 22.08, 60.34),
    ('FIRAU', 21.20, 61.10, 21.32, 61.16),
    ('SGSIN', 103.72, 1.20, 103.80, 1.24),
    ('AEJEA', 54.95, 25.08, 55.07, 25.16),
    ('OMSLL', 54.02, 16.86, 54.12, 16.92)
) AS box (locode, west, south, east, north)
ON CONFLICT DO NOTHING;
--rollback DELETE FROM anchorage WHERE source = 'Approximate rectangle for the demo';

--changeset shipradar:0012-4 context:demo
--comment: Simulated vessels. MMSI 999000001 to 999000012 are not real ships, so they have no IMO number.
INSERT INTO vessel (mmsi, name, call_sign, ship_type, length_m, width_m, draught_m, destination_raw, data_origin) VALUES
    (999000001, 'SIM ARABIAN STAR', 'SIM01', 70, 294, 32, 12.5, 'INNSA', 'SIMULATED'),
    (999000002, 'SIM KUTCH TRADER', 'SIM02', 70, 229, 32, 13.0, 'INMUN', 'SIMULATED'),
    (999000003, 'SIM BENGAL CARRIER', 'SIM03', 79, 190, 30, 10.8, 'INMAA', 'SIMULATED'),
    (999000004, 'SIM CEYLON EXPRESS', 'SIM04', 70, 334, 43, 14.2, 'LKCMB', 'SIMULATED'),
    (999000005, 'SIM NORDIC LIGHT', 'SIM05', 70, 158, 24, 8.4, 'FIHEL', 'SIMULATED'),
    (999000006, 'SIM BALTIC TIMBER', 'SIM06', 79, 138, 21, 7.6, 'FIKTK', 'SIMULATED'),
    (999000007, 'SIM GULF OF FINLAND', 'SIM07', 80, 183, 27, 10.1, 'FIHMN', 'SIMULATED'),
    (999000008, 'SIM ARCHIPELAGO', 'SIM08', 70, 121, 19, 6.3, 'FITKU', 'SIMULATED'),
    (999000009, 'SIM BOTHNIA PAPER', 'SIM09', 79, 142, 22, 7.1, 'FIRAU', 'SIMULATED'),
    (999000010, 'SIM STRAITS PIONEER', 'SIM10', 70, 366, 51, 15.0, 'SGSIN', 'SIMULATED'),
    (999000011, 'SIM HORMUZ SPIRIT', 'SIM11', 80, 274, 48, 16.1, 'AEJEA', 'SIMULATED'),
    (999000012, 'SIM DHOFAR WIND', 'SIM12', 70, 260, 32, 11.9, 'OMSLL', 'SIMULATED')
ON CONFLICT DO NOTHING;
--rollback DELETE FROM vessel WHERE mmsi BETWEEN 999000001 AND 999000012;

--changeset shipradar:0012-5 context:demo
--comment: Starting weights for the rule scorer. They add up to 1.
INSERT INTO app_config (key, value, description) VALUES
    ('risk.weights',
     '{"congestion": 0.25, "weather": 0.20, "chokepoint": 0.20, "speed_drop": 0.15, "news": 0.10, "disaster": 0.10}',
     'Weight of each component in the rule-based risk score')
ON CONFLICT DO NOTHING;
--rollback DELETE FROM app_config WHERE key = 'risk.weights';
